package com.joshua.weespr.ime

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextOverflow
import com.joshua.weespr.ui.KeyShape
import com.joshua.weespr.ui.MicButton
import com.joshua.weespr.ui.MicPhase
import com.joshua.weespr.ui.Waveform
import com.joshua.weespr.ui.WeesprTheme
import com.joshua.weespr.ui.elapsed
import com.joshua.weespr.ui.keySp
import com.joshua.weespr.ui.symbolName
import com.joshua.weespr.data.AppSettings
import com.joshua.weespr.data.ThemeMode
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class PanelMode { IDLE, RECORDING, BUSY }

data class KeyboardPanelState(
    val mode: PanelMode = PanelMode.IDLE,
    val status: String = "Tap to talk",
    /** 0..1 microphone level. */
    val level: Float = 0f,
    val micEnabled: Boolean = true,
    val canUndo: Boolean = false,
)

data class KeyboardCallbacks(
    val onMic: () -> Unit = {},
    val onMicLongPress: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onSymbol: (String) -> Unit = {},
    val onSwitchKeyboard: () -> Unit = {},
    val onPickKeyboard: () -> Unit = {},
    val onSpace: () -> Unit = {},
    val onMoveCursor: (CursorSlide.Steps) -> Unit = {},
    val onBackspace: () -> Unit = {},
    val onEnter: () -> Unit = {},
    val onSettings: () -> Unit = {},
)

/** Colours of layout C in _notes/mockups.html. */
data class PanelColors(
    val dark: Boolean,
    val panel: Color,
    val key: Color,
    val key2: Color,
    val ink: Color,
    val mute: Color,
    val accent: Color,
    val rec: Color,
)

private val LightColors = PanelColors(
    false, Color(0xFFE3E5E9), Color(0xFFFFFFFF), Color(0xFFCDD1D8),
    Color(0xFF1B1C1F), Color(0xFF5D6068), Color(0xFF2F62D9), Color(0xFFC8372D),
)
private val DarkColors = PanelColors(
    true, Color(0xFF232325), Color(0xFF3A3A3F), Color(0xFF2E2E31),
    Color(0xFFF0F0F0), Color(0xFFA2A5AD), Color(0xFF3D6FE0), Color(0xFFC8372D),
)

@Composable
fun panelColors(theme: ThemeMode): PanelColors = when (theme) {
    ThemeMode.LIGHT -> LightColors
    ThemeMode.DARK -> DarkColors
    ThemeMode.SYSTEM -> if (isSystemInDarkTheme()) DarkColors else LightColors
}

/** The service's status while the microphone is opening: recording, but not yet live. */
private const val STARTING = "Starting microphone"

@Composable
fun KeyboardPanel(
    state: KeyboardPanelState,
    settings: AppSettings,
    callbacks: KeyboardCallbacks,
    modifier: Modifier = Modifier,
) {
    val c = panelColors(settings.theme)
    val view = LocalView.current
    val haptics by rememberUpdatedState(settings.haptics)
    val tap = { if (haptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); Unit }
    val long = { if (haptics) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); Unit }

    WeesprTheme(c.dark) {
        Column(
            modifier.fillMaxWidth().background(c.panel).navigationBarsPadding()
                .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(
                    start = if (settings.micOnRight) 4.dp else 8.dp,
                    end = if (settings.micOnRight) 8.dp else 4.dp,
                    top = 8.dp, bottom = 8.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val recording = state.mode == PanelMode.RECORDING
                val starting = recording && state.status == STARTING
                val right = settings.micOnRight
                val mic = @Composable {
                    MicButton(
                        phase = when {
                            starting -> MicPhase.STARTING
                            recording -> MicPhase.RECORDING
                            state.mode == PanelMode.BUSY -> MicPhase.BUSY
                            !state.micEnabled -> MicPhase.DISABLED
                            else -> MicPhase.IDLE
                        },
                        level = { state.level },
                        colors = c,
                        size = 72.dp,
                        onClick = { tap(); callbacks.onMic() },
                        onLongClick = if (recording) ({ long(); callbacks.onMicLongPress() }) else null,
                    )
                }
                val info = @Composable {
                    Info(state, live = recording && !starting, c, right, Modifier.weight(1f).padding(horizontal = 4.dp))
                }
                val gear = @Composable {
                    Key(
                        label = "Weespr settings",
                        color = Color.Transparent,
                        onClick = { tap(); callbacks.onSettings() },
                        modifier = Modifier.size(48.dp),
                        round = true,
                    ) { Glyph(Icons.Outlined.Settings, c.mute) }
                }
                val undo = @Composable {
                    Key(
                        label = "Undo last dictation",
                        color = if (state.canUndo) c.key2 else c.key2.copy(alpha = 0.4f),
                        onClick = { tap(); callbacks.onUndo() },
                        modifier = Modifier.size(48.dp),
                        enabled = state.canUndo,
                    ) { Glyph(Icons.AutoMirrored.Outlined.Undo, if (state.canUndo) c.ink else c.mute.copy(alpha = 0.6f)) }
                }
                if (right) {
                    undo(); gear(); info(); mic()
                } else {
                    mic(); info(); gear(); undo()
                }
            }

            val symbols = settings.symbolKeys
            // Up to eight keys share the width; more than that scroll so each stays 48dp.
            val fits = symbols.size <= 8
            Row(
                Modifier.fillMaxWidth().then(if (fits) Modifier else Modifier.horizontalScroll(rememberScrollState())),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                symbols.forEach { symbol ->
                    Key(
                        label = symbolName(symbol).replaceFirstChar { it.uppercase() },
                        color = c.key,
                        onClick = { tap(); callbacks.onSymbol(symbol) },
                        modifier = (if (fits) Modifier.weight(1f) else Modifier.width(48.dp)).heightIn(min = 48.dp),
                    ) { Text(symbol, color = c.ink, fontSize = keySp(if (symbol.length == 1) 20 else 14), maxLines = 1) }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val fn = Modifier.weight(1f).height(48.dp)
                Key(
                    label = "Switch keyboard",
                    color = c.key2,
                    onClick = { tap(); callbacks.onSwitchKeyboard() },
                    modifier = fn,
                    onLongClick = { long(); callbacks.onPickKeyboard() },
                    longLabel = "Choose keyboard",
                ) { Glyph(Icons.Outlined.Keyboard, c.ink) }
                SpaceKey(
                    c,
                    onSpace = { tap(); callbacks.onSpace() },
                    onHold = long,
                    onMove = callbacks.onMoveCursor,
                    modifier = Modifier.weight(3f).height(48.dp),
                )
                RepeatKey("Backspace", c.key2, c.ink, { tap(); callbacks.onBackspace() }, fn) {
                    Glyph(Icons.AutoMirrored.Outlined.Backspace, c.ink)
                }
                Key(label = "Enter", color = c.key2, onClick = { tap(); callbacks.onEnter() }, modifier = fn) {
                    Glyph(Icons.AutoMirrored.Outlined.KeyboardReturn, c.ink)
                }
            }
        }
    }
}

@Composable
private fun Glyph(icon: ImageVector, tint: Color, size: Dp = 22.dp) =
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Key(
    label: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    longLabel: String? = null,
    round: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.clip(if (round) CircleShape else KeyShape).background(color)
            .semantics { contentDescription = label }
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                onLongClickLabel = longLabel,
                onLongClick = onLongClick,
                hapticFeedbackEnabled = false,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Acts on press, then repeats while held. */
@Composable
private fun RepeatKey(
    label: String,
    color: Color,
    pressTint: Color,
    onPress: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val action by rememberUpdatedState(onPress)
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier.clip(KeyShape).background(color)
            .background(if (pressed) pressTint.copy(alpha = 0.16f) else Color.Transparent)
            .semantics {
                contentDescription = label
                role = Role.Button
                onClick { action(); true }
            }
            .pointerInput(Unit) {
                coroutineScope {
                    val scope = this
                    detectTapGestures(onPress = {
                        pressed = true
                        action()
                        val repeat = scope.launch {
                            delay(400)
                            while (true) {
                                action()
                                delay(50)
                            }
                        }
                        try {
                            tryAwaitRelease()
                        } finally {
                            repeat.cancel()
                            pressed = false
                        }
                    })
                }
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Tap for a space. Hold, then slide, to move the cursor. */
@Composable
private fun SpaceKey(
    c: PanelColors,
    onSpace: () -> Unit,
    onHold: () -> Unit,
    onMove: (CursorSlide.Steps) -> Unit,
    modifier: Modifier,
) {
    val space by rememberUpdatedState(onSpace)
    val hold by rememberUpdatedState(onHold)
    val move by rememberUpdatedState(onMove)
    var pressed by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    Box(
        modifier.clip(KeyShape).background(c.key)
            .background(if (pressed) c.ink.copy(alpha = 0.16f) else Color.Transparent)
            .semantics(mergeDescendants = true) {
                contentDescription = "Space"
                role = Role.Button
                onClick { space(); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    pressed = true
                    try {
                        var at = down.position
                        // True once lifted; null if still held when the time is up.
                        val lifted = withTimeoutOrNull(300L) {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                    ?: return@withTimeoutOrNull false
                                at = change.position
                                if (!change.pressed) return@withTimeoutOrNull !change.isConsumed
                            }
                            @Suppress("UNREACHABLE_CODE") false
                        }
                        if (lifted != null) {
                            if (lifted) space()
                            return@awaitEachGesture
                        }
                        moving = true
                        hold()
                        val slide = CursorSlide(9.dp.toPx(), 30.dp.toPx(), at.x, at.y)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            slide.moveTo(change.position.x, change.position.y)?.let { move(it) }
                        }
                    } finally {
                        pressed = false
                        moving = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) { Text(if (moving) "Slide to move" else "Space", color = c.ink, fontSize = keySp(14), maxLines = 1) }
}

/** Waveform while live, then what is happening. Keeps the height of the mic so the keyboard does not jump. */
@Composable
private fun Info(state: KeyboardPanelState, live: Boolean, c: PanelColors, right: Boolean, modifier: Modifier) {
    val time = elapsed(live)
    Column(
        modifier.heightIn(min = 72.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (right) Alignment.End else Alignment.Start,
    ) {
        if (live) Waveform({ state.level }, c.rec)
        // The timer is separate so TalkBack announces changes of state, not every second.
        Text(
            state.status,
            color = if (live) c.ink else c.mute,
            fontSize = keySp(14),
            lineHeight = keySp(19),
            maxLines = 5,
            textAlign = if (right) TextAlign.End else TextAlign.Start,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (live) Text("$time  Hold to cancel", color = c.mute, fontSize = 12.sp, lineHeight = 17.sp)
    }
}
