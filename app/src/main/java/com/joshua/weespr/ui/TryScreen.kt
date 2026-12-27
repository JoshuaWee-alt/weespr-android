package com.joshua.weespr.ui

import com.joshua.weespr.ime.panelColors
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joshua.weespr.core.TextProcessor
import com.joshua.weespr.engine.DictationEngine
import com.joshua.weespr.engine.EngineState
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The screen's own dictation, so it never stops or cancels one that the keyboard started. */
private class Session(private val engine: DictationEngine) {
    var recording by mutableStateOf(false)
        private set
    var working by mutableStateOf(false)
        private set
    private var job: Job? = null

    fun start(onAutoStop: () -> Unit) {
        recording = engine.start(onAutoStop)
    }

    fun stop(launch: (suspend () -> Unit) -> Job, done: (ArrayList<String>?) -> Unit) {
        if (!recording) return
        recording = false
        working = true
        job = launch {
            val t = engine.stop()
            working = false
            done(t?.let { arrayListOf(it.raw, "${it.audioMs}", "${it.decodeMs}", "${it.loadMs}", "${it.memoryMb}") })
        }
    }

    fun failed() {
        recording = false
    }

    fun cancel() {
        if (recording || working) {
            job?.cancel()
            engine.cancel()
        }
        recording = false
        working = false
    }

}

@Composable
internal fun TryScreen(ui: Ui) {
    val context = LocalContext.current
    val engine = ui.engine
    val state by engine.state.collectAsStateWithLifecycle()
    val mic = rememberMicPermission()
    val resumes = rememberResumeCount()
    val installed = remember(resumes, ui.settings.modelId) { engine.isInstalled(ui.settings.modelId) }
    val scope = rememberCoroutineScope()
    val session = remember { Session(engine) }
    // raw, audio ms, wait ms, load ms, memory MB
    var last by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    var silent by rememberSaveable { mutableStateOf(false) }
    var sample by rememberSaveable { mutableStateOf("") }

    fun stop() = session.stop({ block -> scope.launch { block() } }) {
        last = it
        silent = it == null
    }
    val latestStop by rememberUpdatedState(::stop)

    LaunchedEffect(state) { if (state is EngineState.Error) session.failed() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { session.cancel() }
    DisposableEffect(Unit) { onDispose { session.cancel() } }
    val view = LocalView.current
    DisposableEffect(session.recording) {
        view.keepScreenOn = session.recording
        onDispose { view.keepScreenOn = false }
    }

    val elsewhere = !session.recording && !session.working &&
        (state is EngineState.Recording || state is EngineState.Transcribing)

    Page(Screen.TRY.title, ui.back) {
        if (!mic.granted) Group {
            Column(RowModifier, Arrangement.spacedBy(8.dp)) {
                Text("Weespr needs the microphone to hear you.")
                Button(onClick = mic.request) { Text(if (mic.blocked) "Open app settings" else "Allow microphone") }
            }
        }
        if (!installed) Group {
            Column(RowModifier, Arrangement.spacedBy(8.dp)) {
                Text("The chosen speech model is not installed yet.")
                Button(onClick = { ui.open(Screen.MODEL) }) { Text("Set up the model") }
            }
        }

        val starting = session.recording && state !is EngineState.Recording
        val live = session.recording && !starting
        val time = elapsed(live)
        val colors = panelColors(ui.settings.theme)
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(136.dp), contentAlignment = Alignment.Center) {
                val level = engine.level.collectAsStateWithLifecycle()
                MicButton(
                    phase = when {
                        starting -> MicPhase.STARTING
                        live -> MicPhase.RECORDING
                        session.working -> MicPhase.BUSY
                        !mic.granted || !installed || elsewhere -> MicPhase.DISABLED
                        else -> MicPhase.IDLE
                    },
                    level = { level.value },
                    colors = colors,
                    size = 104.dp,
                    onClick = {
                        if (session.recording) stop() else {
                            last = null
                            silent = false
                            session.start { latestStop() }
                        }
                    },
                )
            }
            // Space is kept when idle, so the text below does not move as recording starts.
            Box(Modifier.height(30.dp)) {
                if (live) Waveform({ engine.level.value }, colors.rec)
            }
            val error = (state as? EngineState.Error)?.message
            Text(
                when {
                    starting -> "Starting microphone"
                    live -> "Listening. Tap to stop."
                    session.working && state is EngineState.LoadingModel -> "Loading the model"
                    session.working -> "Transcribing"
                    elsewhere -> "The microphone is in use by the keyboard."
                    !mic.granted -> "Allow the microphone to speak."
                    !installed -> "Set up the speech model to speak."
                    error != null -> error
                    state is EngineState.LoadingModel -> "Loading the model"
                    silent -> "No speech heard. Tap to try again."
                    else -> "Tap to talk"
                },
                style = MaterialTheme.typography.titleMedium,
                color = if (error != null && !session.recording) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            // Always laid out, for the same reason.
            Note(if (live) time else " ", if (live) Modifier else Modifier.clearAndSetSemantics {})
            TextButton(
                onClick = { session.cancel() },
                enabled = session.recording,
                modifier = Modifier.heightIn(min = 48.dp).alpha(if (session.recording) 1f else 0f)
                    .then(if (session.recording) Modifier else Modifier.clearAndSetSemantics {}),
            ) { Text("Cancel") }
        }

        val shown = last
        if (shown == null) {
            Group(title = "Result") { Note("What you say appears here.", RowModifier) }
        } else {
            val (raw, audio, wait, load, memory) = shown
            val result = remember(raw, ui.settings.text) { TextProcessor.process(raw, ui.settings.text) }
            Group(title = "Result") {
                TextBlock("Typed text", result.text, context)
                Separator()
                TextBlock("Model heard", raw, context)
            }
            Group(title = "Details") {
                Stat("Fillers removed", "${result.fillersRemoved}")
                Stat("Audio length", duration(audio.toLong()))
                Stat("Wait after stopping", duration(wait.toLong()))
                Stat("Model load", if (load.toLong() == 0L) "Already loaded" else duration(load.toLong()))
                Stat("Memory used", "$memory MB")
            }
        }

        Group(title = "Try the rules without speaking", note = "Type as the model would hear it.") {
            OutlinedTextField(
                value = sample,
                onValueChange = { sample = it },
                label = { Text("Sample") },
                placeholder = { Text("um are you free question mark") },
                modifier = RowModifier,
            )
            if (sample.isNotEmpty()) {
                val result = remember(sample, ui.settings.text) { TextProcessor.process(sample, ui.settings.text) }
                TextBlock("Becomes", result.text, context)
                Note("${count(result.fillersRemoved, "filler")} removed", RowModifier)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Row(RowModifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(16.dp)) {
        Text(label, Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun duration(ms: Long) = String.format(Locale.UK, "%.1f s", ms / 1000.0)
