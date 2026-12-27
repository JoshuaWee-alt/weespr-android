package com.joshua.weespr.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

internal class AppInfo(val version: String, val permissions: List<String>) {
    val internet = Manifest.permission.INTERNET in permissions
}

/** Read from the installed package, so the privacy screen reports what Android actually sees. */
internal fun appInfo(context: Context): AppInfo {
    val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    return AppInfo(info.versionName ?: "unknown", info.requestedPermissions?.toList().orEmpty())
}

@Composable
internal fun AboutScreen(ui: Ui) {
    val context = LocalContext.current
    val info = remember { appInfo(context) }
    var resetting by rememberSaveable { mutableStateOf(false) }

    Page(Screen.ABOUT.title, ui.back) {
        Group(title = "Privacy") {
            RowText(
                if (info.internet) "This build has internet access" else "No internet access",
                if (info.internet) "It asks for the internet permission, which Weespr should not need."
                else "Checked just now: Weespr does not ask for the internet permission, " +
                    "so Android blocks it from connecting.",
                RowModifier,
            )
            Separator()
            RowText("Audio is never saved", "It is held in memory only while it is turned into text.", RowModifier)
        }

        Group(title = "Permissions this app asks for") {
            // AndroidX adds a private permission under the app's own name; it grants no access to anything.
            info.permissions.filterNot { it.startsWith(context.packageName) }.forEach { permission ->
                val (name, why) = when (permission) {
                    Manifest.permission.RECORD_AUDIO -> "Microphone" to "To hear you"
                    Manifest.permission.VIBRATE -> "Vibration" to "For key haptics"
                    else -> permission.substringAfterLast('.') to permission
                }
                RowText(name, why, RowModifier)
            }
        }

        Group(title = "About") {
            RowText("Weespr Keyboard", "Version ${info.version}. Offline dictation keyboard, English only.", RowModifier)
        }

        Group(note = "Puts every setting, spoken word, filler and symbol key back to how it was. Models stay.") {
            ActionRow(Icons.Rounded.RestartAlt, "Reset all settings", danger = true) { resetting = true }
        }
    }

    if (resetting) ConfirmDialog(
        title = "Reset all settings?",
        text = "Your own spoken words, fillers and symbol keys will be lost.",
        confirm = "Reset",
        onConfirm = { ui.store.reset() },
        onDismiss = { resetting = false },
    )
}
