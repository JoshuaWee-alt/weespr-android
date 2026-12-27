package com.joshua.weespr.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.joshua.weespr.core.DefaultRules
import com.joshua.weespr.core.TextProcessor

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FillersScreen(ui: Ui) {
    val t = ui.settings.text
    val context = LocalContext.current
    var word by rememberSaveable { mutableStateOf("") }
    var sample by rememberSaveable {
        mutableStateOf("Um, so the, er, report is, uh, nearly done. Hmm, I will send it on Friday.")
    }
    var restoring by rememberSaveable { mutableStateOf(false) }

    val clean = word.trim().lowercase().replace(Regex("\\s+"), " ")
    val duplicate = t.fillers.any { it.equals(clean, ignoreCase = true) }
    fun add() {
        if (clean.isEmpty() || duplicate) return
        ui.updateText { it.copy(fillers = it.fillers + clean) }
        word = ""
    }

    Page(Screen.FILLERS.title, ui.back) {
        Group {
            SwitchRow("Remove filler words", "Leave out every word in the list below", t.removeFillers) { on ->
                ui.updateText { it.copy(removeFillers = on) }
            }
        }

        Group(
            title = "Words to remove",
            note = "Tap a word to remove it from this list." +
                if (t.removeFillers) "" else " Filler removal is off, so none are removed from your text.",
        ) {
            Column(RowModifier) {
                if (t.fillers.isEmpty()) Note("No words in the list. Add one or restore the defaults.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    t.fillers.forEach { filler ->
                        InputChip(
                            selected = false,
                            onClick = { ui.updateText { it.copy(fillers = it.fillers - filler) } },
                            label = { Text(filler) },
                            trailingIcon = { Icon(Icons.Rounded.Close, null, Modifier.size(InputChipDefaults.IconSize)) },
                            modifier = Modifier.heightIn(min = 40.dp)
                                .semantics { contentDescription = "Remove $filler" },
                        )
                    }
                }
            }
            Row(RowModifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                OutlinedTextField(
                    value = word,
                    onValueChange = { word = it },
                    label = { Text("Add a word") },
                    singleLine = true,
                    isError = duplicate,
                    supportingText = if (duplicate) ({ Text("Already in the list") }) else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = ::add, enabled = clean.isNotEmpty() && !duplicate) { Text("Add") }
            }
            ActionRow(Icons.Rounded.Restore, "Restore default words", enabled = t.fillers != DefaultRules.fillers) {
                restoring = true
            }
        }

        val result = remember(sample, t) { TextProcessor.process(sample, t) }
        Group(title = "Example", note = "The result also follows your punctuation settings.") {
            OutlinedTextField(
                value = sample,
                onValueChange = { sample = it },
                label = { Text("Before") },
                modifier = RowModifier,
            )
            TextBlock("After", result.text, context, copy = false)
            Note("${count(result.fillersRemoved, "filler")} removed", RowModifier)
        }
    }

    if (restoring) ConfirmDialog(
        title = "Restore default fillers?",
        text = "Words you added will be removed from the list.",
        confirm = "Restore",
        onConfirm = { ui.updateText { it.copy(fillers = DefaultRules.fillers) } },
        onDismiss = { restoring = false },
    )
}
