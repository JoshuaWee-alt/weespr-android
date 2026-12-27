package com.joshua.weespr.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlin.math.roundToInt

@Composable
internal fun DictationScreen(ui: Ui) {
    val s = ui.settings
    Page(Screen.DICTATION.title, ui.back) {
        Group(title = "On the keyboard") {
            SwitchRow("Start listening on open", "No need to tap the mic first", s.startListeningOnOpen) { on ->
                ui.store.update { it.copy(startListeningOnOpen = on) }
            }
            Separator()
            SwitchRow(
                "Return to previous keyboard",
                "Switch back after each dictation",
                s.returnAfterDictation,
            ) { on -> ui.store.update { it.copy(returnAfterDictation = on) } }
            Separator()
            SwitchRow("Space between dictations", "Keeps one from running into the next", s.addSpaceBetween) { on ->
                ui.store.update { it.copy(addSpaceBetween = on) }
            }
        }

        Group(title = "Stopping") {
            ChoiceRow(
                "Stop after silence",
                "Off means you tap to stop",
                listOf(0 to "Off", 1500 to "1.5 s", 2000 to "2 s", 3000 to "3 s", 5000 to "5 s"),
                s.autoStopSilenceMs,
            ) { ms -> ui.store.update { it.copy(autoStopSilenceMs = ms) } }
        }

        Group(title = "Speed and accuracy") {
            SwitchRow(
                "Decode at pauses",
                "Works while you speak, so the final wait is shorter",
                s.decodeAtPauses,
            ) { on -> ui.store.update { it.copy(decodeAtPauses = on) } }
            Separator()
            var padding by remember(s.paddingMs) { mutableFloatStateOf(s.paddingMs.toFloat()) }
            val label = "${padding.roundToInt()} ms"
            Column(RowModifier) {
                RowText(
                    "Silence added at the end: $label",
                    "Helps catch your last word. Less is slightly quicker",
                )
                Slider(
                    value = padding,
                    onValueChange = { padding = (it / 100).roundToInt() * 100f },
                    onValueChangeFinished = { ui.store.update { it.copy(paddingMs = padding.roundToInt()) } },
                    valueRange = 0f..1000f,
                    steps = 9,
                    modifier = Modifier.semantics {
                        contentDescription = "Extra listening after speech"
                        stateDescription = label
                    },
                )
            }
        }
    }
}
