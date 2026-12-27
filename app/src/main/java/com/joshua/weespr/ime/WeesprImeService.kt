package com.joshua.weespr.ime

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.joshua.weespr.WeesprApp
import com.joshua.weespr.core.TextProcessor
import com.joshua.weespr.data.SettingsStore
import com.joshua.weespr.engine.DictationEngine
import com.joshua.weespr.engine.EngineState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Far enough for one movement of the finger. */
private const val CURSOR_REACH = 200

/** The voice keyboard. Nothing dictated or typed is ever logged. */
class WeesprImeService : InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine: DictationEngine get() = (application as WeesprApp).engine
    private val store: SettingsStore by lazy { SettingsStore.get(this) }

    /** One recording started by this keyboard. Dropping it means its result is never typed. */
    private class Session {
        var transcribing by mutableStateOf(false)
        /** The text is going in piece by piece: nothing else may touch the field. */
        var inserting = false
        /** Symbol keys pressed while speaking. */
        var tapped by mutableStateOf(emptyList<String>())
        /** Pressed after speaking, before the text arrived: typed after it. */
        val afterwards = mutableListOf<String>()
    }

    private var session by mutableStateOf<Session?>(null)
    private var lastCommit by mutableStateOf<String?>(null)
    private var notice by mutableStateOf<String?>(null)
    private var password by mutableStateOf(false)
    private var micAllowed by mutableStateOf(true)
    private var modelInstalled by mutableStateOf(true)

    /** Which field input is going to, to notice a restart that is really another field. */
    private var field: Triple<String?, Int, Int>? = null

    override fun onCreate() {
        super.onCreate()
        savedState.performAttach()
        savedState.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        scope.launch {
            engine.state.collect { if (it is EngineState.Error && session?.transcribing == false) drop() }
        }
    }

    override fun onCreateInputView(): View {
        // Compose looks these up from the window's root, not from the view we return.
        window.window?.decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeViewModelStoreOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
        // Not named Content: inside apply that would call ComposeView.Content() and recurse forever.
        return ComposeView(this).apply { setContent { ImeContent() } }
    }

    @Composable
    private fun ImeContent() {
        val settings by store.flow.collectAsState()
        val engineState by engine.state.collectAsState()
        val level by engine.level.collectAsState()
        val colors = panelColors(settings.theme)
        SideEffect {
            window.window?.let {
                @Suppress("DEPRECATION")
                it.navigationBarColor = colors.panel.toArgb()
                WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightNavigationBars = !colors.dark
            }
        }
        KeyboardPanel(
            state = panelState(engineState, level),
            settings = settings,
            callbacks = callbacks,
        )
    }

    private fun panelState(engineState: EngineState, level: Float): KeyboardPanelState {
        val base = KeyboardPanelState(level = level, canUndo = lastCommit != null)
        val error = (engineState as? EngineState.Error)?.message
        return when {
            password -> base.copy(status = "Dictation is off in password fields", micEnabled = false)
            session?.transcribing == true -> base.copy(
                mode = PanelMode.BUSY,
                status = if (engineState is EngineState.LoadingModel) "Loading model" else "Transcribing",
                micEnabled = false,
            )
            session != null -> base.copy(mode = PanelMode.RECORDING, status = when {
                engineState !is EngineState.Recording -> "Starting microphone"
                session?.tapped.isNullOrEmpty() -> "Listening, tap to stop"
                else -> "Added " + session?.tapped.orEmpty().takeLast(6).joinToString("  ") { if (it == "\n") "\u21B5" else it }
            })
            !micAllowed -> base.copy(status = "Microphone not allowed. Tap the mic to set up")
            !modelInstalled -> base.copy(status = "Speech model missing. Tap the mic to set up")
            // Someone else (the settings test screen) holds the engine.
            engineState is EngineState.Recording || engineState is EngineState.Transcribing ->
                base.copy(mode = PanelMode.BUSY, status = "Microphone in use", micEnabled = false)
            error != null -> base.copy(status = error)
            // Recording works before the model is ready, so do not make it look like a wait.
            engineState is EngineState.LoadingModel -> base.copy(status = "Tap to talk. Model still loading")
            else -> base.copy(status = notice ?: "Tap to talk")
        }
    }

    private val callbacks = KeyboardCallbacks(
        onMic = { if (session == null) startDictation() else stopDictation() },
        onMicLongPress = { if (session?.transcribing == false) drop(cancel = true) },
        onUndo = ::undo,
        onSymbol = ::typeSymbol,
        onSwitchKeyboard = { if (!switchToPreviousInputMethod()) showPicker() },
        onPickKeyboard = ::showPicker,
        onSpace = ::space,
        onMoveCursor = ::moveCursor,
        onBackspace = ::backspace,
        onEnter = ::enter,
        onSettings = ::openSettings,
    )

    private fun checkReady() {
        micAllowed = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        modelInstalled = engine.isInstalled(store.flow.value.modelId)
    }

    private fun startDictation() {
        if (password || session != null) return
        checkReady()
        if (!micAllowed || !modelInstalled) {
            openSettings()
            return
        }
        val state = engine.state.value
        if (state is EngineState.Recording || state is EngineState.Transcribing) return
        notice = null
        val started = Session()
        session = started
        if (!engine.start { if (session === started) stopDictation() }) drop()
    }

    private fun stopDictation() {
        val current = session ?: return
        if (current.transcribing) return
        current.transcribing = true
        scope.launch {
            val transcript = engine.stop()
            // Dropped while decoding: the field changed, so this must not be typed.
            if (session !== current) return@launch
            if (transcript != null) {
                // Still busy meanwhile, so keys pressed now queue up behind the text.
                try {
                    commit(transcript.raw, current)
                } finally {
                    if (session === current) session = null
                }
                return@launch
            }
            session = null
            if (engine.state.value !is EngineState.Error) notice = "Nothing heard. Tap to talk"
        }
    }

    /** Forgets the current session; [cancel] also throws the audio away. */
    private fun drop(cancel: Boolean = false) {
        if (session == null) return
        session = null
        if (cancel) engine.cancel()
    }

    private suspend fun commit(raw: String, current: Session) {
        if (password || !isInputViewShown) return
        val connection = currentInputConnection ?: return
        val settings = store.flow.value
        val text = TextProcessor.process(raw, settings.text).text
        if (text.isEmpty()) {
            notice = "Nothing heard. Tap to talk"
            return
        }
        val before = connection.getTextBeforeCursor(64, 0) ?: ""
        val joined = TextJoin.join(before, text, settings.addSpaceBetween)
        val pieces = if (multiLine || !hasAction) PieceWriter.split(joined) else listOf(joined)
        lastCommit = null
        current.inserting = true
        val writer = PieceWriter(
            read = { currentInputConnection?.getTextBeforeCursor(200, 0)?.toString() },
            send = { piece ->
                currentInputConnection?.let { if (piece == "\n") lineBreak(it) else it.commitText(piece, 1) }
            },
            pause = { delay(it) },
            active = { session === current },
        )
        val finished = writer.write(pieces) { current.afterwards.isNotEmpty() || settings.returnAfterDictation }
        if (pieces.size > 1) {
            Log.i("Weespr", "pieces: ${pieces.size}, late: ${writer.late}, unseen: ${writer.unseen}, finished: $finished")
        }
        if (!finished || session !== current) return
        var typed = 0 // more may be pressed while these go in
        while (typed < current.afterwards.size) {
            val key = current.afterwards[typed++]
            currentInputConnection?.let { if (key == "\n") lineBreak(it) else insertSymbol(it, key) }
        }
        if (typed == 0) lastCommit = joined
        if (settings.returnAfterDictation) switchToPreviousInputMethod()
    }

    private fun undo() {
        val last = lastCommit ?: return
        val connection = currentInputConnection ?: return
        if (connection.getTextBeforeCursor(last.length, 0)?.toString() != last) {
            lastCommit = null // edited since
            return
        }
        connection.deleteSurroundingText(last.length, 0)
        lastCommit = null
    }

    /** While dictating, keys join the dictation instead of going in ahead of it. */
    private fun addToDictation(symbol: String): Boolean {
        val current = session ?: return false
        if (current.transcribing) current.afterwards += symbol
        else {
            current.tapped += symbol
            engine.addSymbol(symbol)
        }
        return true
    }

    private fun typeSymbol(symbol: String) {
        if (addToDictation(symbol)) return
        lastCommit = null
        insertSymbol(currentInputConnection ?: return, symbol)
    }

    private fun insertSymbol(connection: InputConnection, symbol: String) {
        connection.beginBatchEdit()
        val before = connection.getTextBeforeCursor(1, 0) ?: ""
        if (TextJoin.removesSpaceBefore(before, symbol)) connection.deleteSurroundingText(1, 0)
        connection.commitText(symbol, 1)
        connection.endBatchEdit()
    }

    private fun space() {
        val current = session
        when {
            current == null -> { lastCommit = null; currentInputConnection?.commitText(" ", 1) }
            current.transcribing -> current.afterwards += " "
            // Still speaking: words are spaced by themselves, and a space now would land ahead of them.
        }
    }

    private fun backspace() {
        session?.takeIf { it.transcribing && it.afterwards.isNotEmpty() }?.let {
            it.afterwards.removeAt(it.afterwards.lastIndex)
            return
        }
        session?.takeIf { !it.transcribing && it.tapped.isNotEmpty() }?.let {
            it.tapped = it.tapped.dropLast(1)
            engine.removeLastSymbol()
            return
        }
        if (session?.inserting == true) return
        lastCommit = null
        val connection = currentInputConnection ?: return
        if (!connection.getSelectedText(0).isNullOrEmpty()) connection.commitText("", 1)
        // The editor's own delete handles emoji and other multi-part characters.
        else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    private val multiLine: Boolean
        get() {
            val type = currentInputEditorInfo?.inputType ?: InputType.TYPE_NULL
            return type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
                type and (InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0
        }

    /** sendDefaultEditorAction() also "performs" an unspecified action, which does nothing. */
    private val hasAction: Boolean
        get() {
            val options = currentInputEditorInfo?.imeOptions ?: 0
            val action = options and EditorInfo.IME_MASK_ACTION
            return options and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 &&
                action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
        }

    private fun enter() {
        if (session != null) {
            // Where Enter means Send or Search, pressing it now would act before the words are in.
            val type = currentInputEditorInfo?.inputType ?: InputType.TYPE_NULL
            if (type != InputType.TYPE_NULL && (multiLine && store.flow.value.enterNewLine || !hasAction)) addToDictation("\n")
            return
        }
        lastCommit = null
        val connection = currentInputConnection ?: return
        when {
            hasAction && !(multiLine && store.flow.value.enterNewLine) -> connection.performEditorAction(
                (currentInputEditorInfo?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION,
            )
            // Terminals and games take keys, not text.
            currentInputEditorInfo?.inputType == InputType.TYPE_NULL -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            else -> lineBreak(connection)
        }
    }

    /**
     * The usual way first, as other keyboards do; then an Enter press if the field ignored it.
     * Reads back only to compare, and logs only which way worked.
     */
    private fun lineBreak(connection: InputConnection) {
        val before = connection.getTextBeforeCursor(200, 0)?.toString()
        connection.commitText("\n", 1)
        val after = connection.getTextBeforeCursor(200, 0)?.toString()
        // A full window of nothing but line breaks looks the same after one more.
        val ignored = before != null && after == before && !(before.length == 200 && before.all { it == '\n' })
        if (ignored) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        Log.i("Weespr", "line break: " + if (ignored) "Enter press" else "text")
    }

    /**
     * Sideways, the cursor is placed directly, as other keyboards do: exact, and it never leaves the
     * field. Only the app knows where its lines wrap, so up and down are arrow keys.
     */
    private fun moveCursor(steps: CursorSlide.Steps) {
        if (session?.inserting == true) return
        lastCommit = null
        val connection = currentInputConnection ?: return
        if (steps.down != 0) {
            val room = if (steps.down < 0) connection.getTextBeforeCursor(1, 0) else connection.getTextAfterCursor(1, 0)
            if (room.isNullOrEmpty()) return // an arrow key here would leave the field
            // So would one in a search or address bar. Notes apps may not declare several lines, but have no action.
            if (!multiLine && hasAction) return
            val key = if (steps.down < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN
            repeat(abs(steps.down)) { sendDownUpKeyEvents(key) }
            return
        }
        val field = connection.getExtractedText(ExtractedTextRequest(), 0)?.takeIf { it.selectionStart >= 0 && it.selectionEnd >= 0 }
        if (field == null) {
            // The field will not say where the cursor is, and its reports arrive too late to count from.
            val room = if (steps.right < 0) connection.getTextBeforeCursor(1, 0) else connection.getTextAfterCursor(1, 0)
            if (room.isNullOrEmpty()) return
            repeat(abs(steps.right)) {
                sendDownUpKeyEvents(if (steps.right < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
            }
            return
        }
        val from = minOf(field.selectionStart, field.selectionEnd)
        val to = maxOf(field.selectionStart, field.selectionEnd)
        val target = if (from != to) {
            if (steps.right < 0) from else to // as elsewhere, moving off a selection first goes to that end of it
        } else {
            val before = connection.getTextBeforeCursor(CURSOR_REACH, 0)?.toString() ?: return
            val after = connection.getTextAfterCursor(CURSOR_REACH, 0)?.toString() ?: return
            val moved = CursorSlide.offset(before + after, before.length, steps.right) - before.length
            if (moved == 0) return
            from + moved
        }
        connection.setSelection(field.startOffset + target, field.startOffset + target)
    }

    private fun showPicker() {
        getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }

    private fun openSettings() {
        startActivity(
            Intent().setClassName(this, "com.joshua.weespr.ui.SettingsActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun leaveField() {
        drop(cancel = true)
        lastCommit = null
        notice = null
        field = null
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        val next = attribute?.let { Triple(it.packageName, it.fieldId, it.inputType) }
        if (!restarting || next != field) leaveField()
        field = next
        password = isPassword(attribute?.inputType ?: InputType.TYPE_NULL)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        checkReady()
        if (password || !modelInstalled) return
        if (store.flow.value.startListeningOnOpen && !restarting && micAllowed) startDictation()
        else if (session == null) engine.warmUp()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        drop(cancel = true)
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        leaveField()
        super.onFinishInput()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        checkReady()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onWindowHidden() {
        drop(cancel = true)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onWindowHidden()
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onDestroy() {
        drop(cancel = true)
        // Android destroys this service when another keyboard is chosen.
        if (store.flow.value.unloadOnSwitch) engine.unload()
        scope.cancel()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        viewModelStore.clear()
        super.onDestroy()
    }

    private fun isPassword(inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }
}
