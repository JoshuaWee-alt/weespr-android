package com.joshua.weespr.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joshua.weespr.WeesprApp
import com.joshua.weespr.data.AppSettings
import com.joshua.weespr.data.SettingsStore
import com.joshua.weespr.data.ThemeMode
import com.joshua.weespr.engine.DictationEngine

internal enum class Screen(val title: String) {
    HOME("Weespr Keyboard"),
    PUNCTUATION("Punctuation"),
    FILLERS("Filler words"),
    DICTATION("Dictation"),
    KEYBOARD("Keyboard"),
    MODEL("Speech model"),
    TRY("Try it"),
    ABOUT("Privacy and about");

    companion object {
        fun from(name: String?): Screen? = entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

/** What every screen needs. */
internal class Ui(
    val settings: AppSettings,
    val store: SettingsStore,
    val engine: DictationEngine,
    val open: (Screen) -> Unit,
    val back: () -> Unit,
)

class SettingsActivity : ComponentActivity() {
    /** The screen asked for by an Intent, until the UI has opened it. */
    private var requested by mutableStateOf<Screen?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requested = Screen.from(intent.getStringExtra(EXTRA_SCREEN))
        enableEdgeToEdge()
        setContent { Root() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requested = Screen.from(intent.getStringExtra(EXTRA_SCREEN))
    }

    @Composable
    private fun Root() {
        val context = LocalContext.current
        val store = SettingsStore.get(context)
        val settings by store.flow.collectAsStateWithLifecycle()
        val dark = when (settings.theme) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        LaunchedEffect(dark) {
            val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        }

        var stack by rememberSaveable(
            stateSaver = listSaver<List<Screen>, String>(
                save = { list -> list.map { it.name } },
                restore = { names -> names.mapNotNull(Screen.Companion::from).ifEmpty { listOf(Screen.HOME) } },
            ),
        ) { mutableStateOf(listOf(Screen.HOME)) }

        LaunchedEffect(requested) {
            requested?.let {
                stack = if (it == Screen.HOME) listOf(it) else listOf(Screen.HOME, it)
                requested = null
            }
        }

        val current = stack.last()
        val holder = rememberSaveableStateHolder()
        val ui = Ui(
            settings = settings,
            store = store,
            engine = (application as WeesprApp).engine,
            open = { if (stack.last() != it) stack = stack + it },
            back = {
                if (stack.size > 1) {
                    holder.removeState(stack.last().name)
                    stack = stack.dropLast(1)
                }
            },
        )
        BackHandler(enabled = stack.size > 1) { ui.back() }

        WeesprTheme(dark) {
            holder.SaveableStateProvider(current.name) {
                when (current) {
                    Screen.HOME -> HomeScreen(ui)
                    Screen.PUNCTUATION -> PunctuationScreen(ui)
                    Screen.FILLERS -> FillersScreen(ui)
                    Screen.DICTATION -> DictationScreen(ui)
                    Screen.KEYBOARD -> KeyboardScreen(ui)
                    Screen.MODEL -> ModelScreen(ui)
                    Screen.TRY -> TryScreen(ui)
                    Screen.ABOUT -> AboutScreen(ui)
                }
            }
        }
    }

    private companion object {
        const val EXTRA_SCREEN = "screen"
    }
}
