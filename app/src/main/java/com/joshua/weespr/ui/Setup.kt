package com.joshua.weespr.ui

import androidx.compose.runtime.mutableLongStateOf
import android.os.SystemClock
import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** Goes up each time the app comes back to the front, so outside changes are read again. */
@Composable
internal fun rememberResumeCount(): Int {
    var count by remember { mutableIntStateOf(0) }
    val focused = LocalWindowInfo.current.isWindowFocused
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { count++ }
    LaunchedEffect(focused) { if (focused) count++ }
    return count
}

internal class MicPermission(val granted: Boolean, val blocked: Boolean, val request: () -> Unit)

/** Microphone permission. When Android will no longer ask, [MicPermission.request] opens app settings. */
@Composable
internal fun rememberMicPermission(): MicPermission {
    val context = LocalContext.current
    val resumes = rememberResumeCount()
    var answers by remember { mutableIntStateOf(0) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    val granted = remember(resumes, answers) {
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    var askedAt by rememberSaveable { mutableLongStateOf(0L) }
    var couldExplain by rememberSaveable { mutableStateOf(false) }
    fun canExplain() =
        context.activity()?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == true
    LaunchedEffect(granted) { if (granted) blocked = false }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        // Closing the first prompt also gives no rationale. Android has only stopped asking if it
        // answered at once without showing a prompt, or if this was the second refusal.
        val instant = SystemClock.elapsedRealtime() - askedAt < 400
        blocked = !ok && !canExplain() && (couldExplain || instant)
        answers++
    }
    return MicPermission(granted, blocked && !granted) {
        if (blocked) {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            )
        } else {
            askedAt = SystemClock.elapsedRealtime()
            couldExplain = canExplain()
            launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

private tailrec fun Context.activity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

internal fun isKeyboardEnabled(context: Context): Boolean =
    context.getSystemService(InputMethodManager::class.java)
        .enabledInputMethodList.any { it.packageName == context.packageName }
