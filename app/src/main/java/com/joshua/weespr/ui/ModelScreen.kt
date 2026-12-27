package com.joshua.weespr.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.joshua.weespr.engine.Models

@Composable
internal fun ModelScreen(ui: Ui) {
    val context = LocalContext.current
    val resumes = rememberResumeCount()
    var checks by remember { mutableIntStateOf(0) }
    var checked by remember { mutableStateOf(emptySet<String>()) }

    Page(Screen.MODEL.title, ui.back) {
        Column(Modifier.selectableGroup(), Arrangement.spacedBy(12.dp)) {
            Models.all.forEach { model ->
                val installed = remember(resumes, checks) { ui.engine.isInstalled(model.id) }
                val selected = ui.settings.modelId == model.id
                Surface(
                    shape = CardShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.selectable(selected = selected, role = Role.RadioButton) {
                                ui.store.update { it.copy(modelId = model.id) }
                            }.then(RowModifier),
                            Arrangement.spacedBy(16.dp),
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Column(Modifier.weight(1f)) {
                                Text(model.name, style = MaterialTheme.typography.titleMedium)
                                Note(model.detail)
                                Note("${model.sizeMb} MB")
                                Text(
                                    when {
                                        installed -> "Installed"
                                        selected -> "Not installed. Dictation needs it."
                                        else -> "Not installed"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (installed) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        if (!installed) {
                            val path = ui.engine.modelDir(model.id).absolutePath
                            Separator()
                            Column(RowModifier) {
                                Note("Copy the model files by USB from your computer into this folder:")
                                SelectionContainer {
                                    Text(
                                        path,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.padding(top = 8.dp),
                                    )
                                }
                            }
                            ActionRow(Icons.Rounded.ContentCopy, "Copy folder path") {
                                copyText(context, "Model folder", path)
                            }
                            ActionRow(Icons.Rounded.Refresh, "Check again") {
                                checks++
                                checked = checked + model.id
                            }
                            if (model.id in checked) Note(
                                "Still not found. Put the files directly inside that folder.",
                                RowModifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    }
                }
            }
        }

        Group(title = "Memory") {
            SwitchRow(
                "Unload when I switch keyboards",
                "Frees about 1 GB straight away. It loads again when you come back",
                ui.settings.unloadOnSwitch,
            ) { on -> ui.store.update { it.copy(unloadOnSwitch = on) } }
            Separator()
            ChoiceRow(
                "Unload after",
                "Frees memory when idle. The next dictation then takes longer to start.",
                listOf(1 to "1 min", 5 to "5 min", 15 to "15 min", 0 to "Never"),
                ui.settings.unloadAfterMinutes,
            ) { minutes -> ui.store.update { it.copy(unloadAfterMinutes = minutes) } }
        }
    }
}
