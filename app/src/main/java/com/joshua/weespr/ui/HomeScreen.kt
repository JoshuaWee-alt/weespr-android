package com.joshua.weespr.ui

import com.joshua.weespr.ime.panelColors
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import android.view.inputmethod.InputMethodManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.joshua.weespr.data.AppSettings
import com.joshua.weespr.data.ThemeMode
import com.joshua.weespr.engine.Models

@Composable
internal fun HomeScreen(ui: Ui) {
    val context = LocalContext.current
    val s = ui.settings
    val resumes = rememberResumeCount()
    val mic = rememberMicPermission()
    val keyboard = remember(resumes) { isKeyboardEnabled(context) }
    val installed = remember(resumes, s.modelId) { ui.engine.isInstalled(s.modelId) }
    val about = remember { appInfo(context) }

    Page(Screen.HOME.title, back = null) {
        val done = listOf(mic.granted, keyboard, installed).count { it }
        val accent = panelColors(s.theme).accent
        if (done == 3) {
            Group(note = "In any app, tap a text box and switch to Weespr Keyboard.") {
                Hero("Ready to dictate", "Tap to try it here", accent) { ui.open(Screen.TRY) }
                Separator()
                ActionRow(Icons.Rounded.Keyboard, "Choose keyboard") {
                    context.getSystemService(InputMethodManager::class.java).showInputMethodPicker()
                }
            }
        } else {
            // Only the next step gets the filled button.
            Group(title = "Set up, $done of 3 done") {
                SetupStep(
                    "Microphone",
                    if (mic.blocked) "Allow it under Permissions in app settings" else "Needed to hear you",
                    mic.granted,
                    next = !mic.granted,
                    if (mic.blocked) "Open settings" else "Allow",
                    mic.request,
                )
                Separator()
                SetupStep(
                    "Keyboard",
                    "Turn on Weespr Keyboard in Android settings. Android shows a warning for every keyboard.",
                    keyboard,
                    next = mic.granted && !keyboard,
                    "Turn on",
                ) { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
                Separator()
                SetupStep(
                    "Speech model",
                    "Copied to the phone by USB",
                    installed,
                    next = mic.granted && keyboard && !installed,
                    "Set up",
                ) { ui.open(Screen.MODEL) }
            }
            Group {
                Hero(
                    "Try it",
                    if (mic.granted && installed) "Speak and see what gets typed"
                    else "Speaking needs the microphone and model. The text rules work now.",
                    accent,
                ) { ui.open(Screen.TRY) }
            }
        }

        Group(title = "Text") {
            NavRow(Icons.Rounded.FormatQuote, Screen.PUNCTUATION.title, punctuationSummary(s)) {
                ui.open(Screen.PUNCTUATION)
            }
            Separator()
            NavRow(
                Icons.Rounded.CleaningServices,
                Screen.FILLERS.title,
                if (s.text.removeFillers) "Removing ${count(s.text.fillers.size, "word")}" else "Kept as spoken",
            ) { ui.open(Screen.FILLERS) }
        }

        Group(title = "Voice keyboard") {
            NavRow(Icons.Rounded.RecordVoiceOver, Screen.DICTATION.title, dictationSummary(s)) {
                ui.open(Screen.DICTATION)
            }
            Separator()
            val theme = when (s.theme) {
                ThemeMode.SYSTEM -> "system theme"
                ThemeMode.LIGHT -> "light theme"
                ThemeMode.DARK -> "dark theme"
            }
            NavRow(
                Icons.Rounded.Keyboard,
                Screen.KEYBOARD.title,
                "${s.symbolKeys.size} symbol keys, haptics ${if (s.haptics) "on" else "off"}, $theme",
            ) { ui.open(Screen.KEYBOARD) }
            Separator()
            val model = Models.all.firstOrNull { it.id == s.modelId }?.name ?: s.modelId
            NavRow(
                Icons.Rounded.Memory,
                Screen.MODEL.title,
                if (installed) model else "$model, not installed",
            ) { ui.open(Screen.MODEL) }
        }

        Group {
            NavRow(
                Icons.Rounded.Shield,
                Screen.ABOUT.title,
                "${if (about.internet) "Has internet access" else "No internet access"}, version ${about.version}",
            ) { ui.open(Screen.ABOUT) }
        }
    }
}

@Composable
private fun Hero(title: String, detail: String, accent: Color, onClick: () -> Unit) {
    Row(
        Modifier.clickable(role = Role.Button, onClick = onClick).then(RowModifier).padding(vertical = 8.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        MicBadge(accent)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Note(detail)
        }
    }
}

/** The button sits under the text, so large fonts never squeeze either. */
@Composable
private fun SetupStep(
    title: String,
    detail: String,
    done: Boolean,
    next: Boolean,
    action: String,
    onClick: () -> Unit,
) {
    Row(RowModifier, Arrangement.spacedBy(16.dp)) {
        Icon(
            if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = if (done) "Done" else "Not done",
            tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        )
        Column(Modifier.weight(1f)) {
            RowText(title, if (done) "Done" else detail)
            if (!done) {
                val button = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)
                    .semantics { contentDescription = "$action: $title" }
                if (next) Button(onClick, button) { Text(action) }
                else OutlinedButton(onClick, button) { Text(action) }
            }
        }
    }
}

internal fun count(n: Int, word: String) = "$n $word${if (n == 1) "" else "s"}"

private fun punctuationSummary(s: AppSettings) = listOf(
    if (s.text.strictPunctuation) "Only what you say" else "Automatic",
    if (s.text.spokenPunctuation) "spoken words on" else "spoken words off",
    if (s.text.numbersAsFigures) "figures" else "numbers as words",
).joinToString(", ")

private fun dictationSummary(s: AppSettings) = listOfNotNull(
    if (s.autoStopSilenceMs == 0) "Stop by hand" else "Stops after ${seconds(s.autoStopSilenceMs)} of silence",
    "starts on open".takeIf { s.startListeningOnOpen },
    "returns to last keyboard".takeIf { s.returnAfterDictation },
).joinToString(", ")

internal fun seconds(ms: Int): String =
    if (ms % 1000 == 0) "${ms / 1000} s" else "${ms / 1000.0} s"
