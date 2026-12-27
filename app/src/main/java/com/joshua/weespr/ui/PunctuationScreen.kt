package com.joshua.weespr.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.joshua.weespr.core.DefaultRules
import com.joshua.weespr.core.SpokenRule
import com.joshua.weespr.core.TextOptions

internal fun Ui.updateText(change: (TextOptions) -> TextOptions) = store.update { it.copy(text = change(it.text)) }

@Composable
internal fun PunctuationScreen(ui: Ui) {
    val t = ui.settings.text
    // Phrase of the rule being edited, "" for a new one, null when the dialog is closed.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var restoring by rememberSaveable { mutableStateOf(false) }

    Page(Screen.PUNCTUATION.title, ui.back) {
        Group {
            SwitchRow(
                "Only punctuation I say",
                "Off keeps the punctuation the model adds by itself",
                t.strictPunctuation,
            ) { on -> ui.updateText { it.copy(strictPunctuation = on) } }
            Separator()
            SwitchRow("Spoken punctuation", "Say \"full stop\" to type \".\"", t.spokenPunctuation) { on ->
                ui.updateText { it.copy(spokenPunctuation = on) }
            }
            Separator()
            SwitchRow("Numbers as figures", "\"Five percent\" becomes 5%", t.numbersAsFigures) { on ->
                ui.updateText { it.copy(numbersAsFigures = on) }
            }
            Separator()
            SwitchRow("Capitalise first word", "Start each dictation with a capital", t.capitaliseFirst) { on ->
                ui.updateText { it.copy(capitaliseFirst = on) }
            }
        }

        Group(
            title = "Spoken words",
            note = "These words always become the symbol. Switch one off to keep the word.",
        ) {
            if (!t.spokenPunctuation) {
                Note("Spoken punctuation is off, so these words are not used.", RowModifier)
                Separator()
            }
            if (t.rules.isEmpty()) {
                Note("No spoken words. Add some or restore the defaults.", RowModifier)
                Separator()
            }
            t.rules.forEach { rule ->
                RuleRow(
                    rule,
                    onEdit = { editing = rule.phrase },
                    onToggle = { on ->
                        ui.updateText { o ->
                            o.copy(rules = o.rules.map { if (it.phrase == rule.phrase) it.copy(enabled = on) else it })
                        }
                    },
                )
                Separator()
            }
            ActionRow(Icons.Rounded.Add, "Add spoken words") { editing = "" }
            ActionRow(Icons.Rounded.Restore, "Restore default words", enabled = t.rules != DefaultRules.rules) {
                restoring = true
            }
        }
    }

    editing?.let { phrase ->
        val rule = t.rules.firstOrNull { it.phrase == phrase }
        RuleDialog(
            rule = rule,
            others = t.rules.filter { it !== rule },
            onSave = { saved ->
                ui.updateText { o ->
                    o.copy(
                        rules = if (rule == null) o.rules + saved
                        else o.rules.map { if (it.phrase == rule.phrase) saved else it },
                    )
                }
                editing = null
            },
            onDelete = {
                ui.updateText { o -> o.copy(rules = o.rules.filterNot { it.phrase == phrase }) }
                editing = null
            },
            onDismiss = { editing = null },
        )
    }

    if (restoring) ConfirmDialog(
        title = "Restore default words?",
        text = "Words you added or changed will be replaced by the default list.",
        confirm = "Restore",
        onConfirm = { ui.updateText { it.copy(rules = DefaultRules.rules) } },
        onDismiss = { restoring = false },
    )
}

private fun outputLabel(output: String) = when (output) {
    "\n" -> "New line"
    "\n\n" -> "New paragraph"
    else -> output.replace("\n", "\u21B5")
}

/** What TalkBack says for a symbol it might otherwise skip. */
internal fun symbolName(symbol: String) = when (symbol) {
    "." -> "full stop"
    "," -> "comma"
    "?" -> "question mark"
    "!" -> "exclamation mark"
    "/" -> "slash"
    ":" -> "colon"
    ";" -> "semicolon"
    "-" -> "hyphen"
    "(" -> "open bracket"
    ")" -> "close bracket"
    "%" -> "per cent"
    "$" -> "dollar"
    else -> outputLabel(symbol)
}

@Composable
private fun RuleRow(rule: SpokenRule, onEdit: () -> Unit, onToggle: (Boolean) -> Unit) {
    Row(Modifier.padding(end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f)
                .clickable(onClickLabel = "Edit", role = Role.Button, onClick = onEdit)
                .heightIn(min = 56.dp)
                .padding(start = 20.dp, top = 8.dp, bottom = 8.dp, end = 12.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            RowText(rule.phrase, null, Modifier.weight(1f))
            val label = outputLabel(rule.output)
            Box(
                Modifier.widthIn(min = 44.dp, max = 132.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, KeyShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .clearAndSetSemantics { contentDescription = "types ${symbolName(rule.output)}" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = if (label.length <= 2) MaterialTheme.typography.titleLarge
                    else MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Switch(
            checked = rule.enabled,
            onCheckedChange = onToggle,
            modifier = Modifier.semantics { contentDescription = "Use ${rule.phrase}" },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleDialog(
    rule: SpokenRule?,
    others: List<SpokenRule>,
    onSave: (SpokenRule) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val newLines = listOf("\n", "\n\n")
    var phrase by rememberSaveable { mutableStateOf(rule?.phrase ?: "") }
    // "" means the rule types the text in the box.
    var lineBreak by rememberSaveable { mutableStateOf(rule?.output?.takeIf { it in newLines } ?: "") }
    var text by rememberSaveable { mutableStateOf(rule?.output?.takeIf { it !in newLines } ?: "") }
    var tried by rememberSaveable { mutableStateOf(false) }

    val clean = phrase.trim().lowercase().replace(Regex("\\s+"), " ")
    val phraseError = when {
        clean.isEmpty() -> "Enter the words you will say"
        others.any { it.phrase.equals(clean, ignoreCase = true) } -> "These words are already in the list"
        else -> null
    }
    val outputError = if (lineBreak.isEmpty() && text.isBlank()) "Enter what should be typed" else null
    // Duplicates show while typing; blanks only once Save has been pressed.
    val showPhraseError = phraseError != null && (tried || clean.isNotEmpty())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (rule == null) "Add spoken words" else "Edit spoken words") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = phrase,
                    onValueChange = { phrase = it },
                    label = { Text("When I say") },
                    singleLine = true,
                    isError = showPhraseError,
                    supportingText = if (showPhraseError) ({ Text(phraseError.orEmpty()) }) else null,
                )
                Text("Type", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice("Text", lineBreak == "") { lineBreak = "" }
                    Choice("New line", lineBreak == "\n") { lineBreak = "\n" }
                    Choice("New paragraph", lineBreak == "\n\n") { lineBreak = "\n\n" }
                }
                if (lineBreak.isEmpty()) OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Text or symbol") },
                    singleLine = true,
                    isError = tried && outputError != null,
                    supportingText = if (tried && outputError != null) ({ Text(outputError) }) else null,
                )
                if (rule != null) TextButton(onClick = onDelete) {
                    Text("Delete these words", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                tried = true
                if (phraseError == null && outputError == null) {
                    onSave(SpokenRule(clean, lineBreak.ifEmpty { text }, rule?.enabled ?: true))
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
