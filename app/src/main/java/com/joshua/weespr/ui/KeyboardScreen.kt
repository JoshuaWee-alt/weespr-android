package com.joshua.weespr.ui

import com.joshua.weespr.ime.panelColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.joshua.weespr.data.AppSettings
import com.joshua.weespr.data.ThemeMode

private const val MIN_KEYS = 3
private const val MAX_KEYS = 8

@Composable
internal fun KeyboardScreen(ui: Ui) {
    val keys = ui.settings.symbolKeys
    val defaults = AppSettings().symbolKeys
    // Index being edited, keys.size for a new key, -1 when the dialog is closed.
    var editing by rememberSaveable { mutableStateOf(-1) }

    fun save(next: List<String>) = ui.store.update { it.copy(symbolKeys = next) }
    fun move(from: Int, to: Int) = save(keys.toMutableList().apply { add(to, removeAt(from)) })

    Page(Screen.KEYBOARD.title, ui.back) {
        Group(title = "Symbol keys", note = "Between $MIN_KEYS and $MAX_KEYS keys. Tap one to change it.") {
            // Drawn with the keyboard's own colours and corners.
            val colors = panelColors(ui.settings.theme)
            Row(
                RowModifier.background(colors.panel, KeyShape).padding(8.dp),
                Arrangement.spacedBy(4.dp),
            ) {
                keys.forEach { key ->
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp).background(colors.key, KeyShape)
                            .clearAndSetSemantics { contentDescription = "Preview, ${symbolName(key)} key" },
                        contentAlignment = Alignment.Center,
                    ) { Text(key, color = colors.ink, maxLines = 1, fontSize = keySp(if (key.length == 1) 20 else 14)) }
                }
            }
            keys.forEachIndexed { i, key ->
                Separator()
                Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f)
                            .clickable(onClickLabel = "Change", role = Role.Button) { editing = i }
                            .then(RowModifier),
                    ) {
                        Text(
                            key,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.clearAndSetSemantics { contentDescription = symbolName(key) },
                        )
                    }
                    IconButton(onClick = { move(i, i - 1) }, enabled = i > 0) {
                        Icon(Icons.Rounded.KeyboardArrowUp, "Move ${symbolName(key)} earlier")
                    }
                    IconButton(onClick = { move(i, i + 1) }, enabled = i < keys.lastIndex) {
                        Icon(Icons.Rounded.KeyboardArrowDown, "Move ${symbolName(key)} later")
                    }
                    IconButton(
                        onClick = { save(keys.filterIndexed { index, _ -> index != i }) },
                        enabled = keys.size > MIN_KEYS,
                    ) { Icon(Icons.Rounded.Close, "Remove ${symbolName(key)}") }
                }
            }
            Separator()
            ActionRow(Icons.Rounded.Add, "Add key", enabled = keys.size < MAX_KEYS) { editing = keys.size }
            ActionRow(Icons.Rounded.Restore, "Restore default keys", enabled = keys != defaults) { save(defaults) }
        }

        Group(title = "Layout", note = "While you talk, tap a symbol or Enter and it goes in at that point. Backspace takes it back.\n\nHold the space bar, then slide, to move the cursor.") {
            ChoiceRow(
                "Microphone side",
                "Right mirrors the top row, with settings and undo on the left",
                listOf(false to "Left", true to "Right"),
                ui.settings.micOnRight,
            ) { right -> ui.store.update { it.copy(micOnRight = right) } }
            Separator()
            ChoiceRow(
                "Enter key",
                "The app's action can be Send in chats. Single-line boxes always use it",
                listOf(true to "New line", false to "App's action"),
                ui.settings.enterNewLine,
            ) { on -> ui.store.update { it.copy(enterNewLine = on) } }
        }

        Group {
            SwitchRow("Haptics", "A short buzz when you press a key", ui.settings.haptics) { on ->
                ui.store.update { it.copy(haptics = on) }
            }
            Separator()
            ChoiceRow(
                "Theme",
                "For the keyboard and these settings",
                listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"),
                ui.settings.theme,
            ) { mode -> ui.store.update { it.copy(theme = mode) } }
        }
    }

    if (editing >= 0) {
        val index = editing
        var value by rememberSaveable { mutableStateOf(keys.getOrElse(index) { "" }) }
        val clean = value.trim()
        val duplicate = keys.indices.any { it != index && keys[it] == clean }
        val tooLong = clean.length > 3
        val error = when {
            duplicate -> "There is already a key for this"
            tooLong -> "Use 3 characters at most"
            else -> null
        }
        AlertDialog(
            onDismissRequest = { editing = -1 },
            title = { Text(if (index < keys.size) "Change key" else "Add key") },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Symbol") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = if (error != null) ({ Text(error) }) else null,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = clean.isNotEmpty() && error == null,
                    onClick = {
                        save(if (index < keys.size) keys.mapIndexed { i, k -> if (i == index) clean else k } else keys + clean)
                        editing = -1
                    },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = -1 }) { Text("Cancel") } },
        )
    }
}
