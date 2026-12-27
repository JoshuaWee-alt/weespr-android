package com.joshua.weespr.ui

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.joshua.weespr.ime.PanelColors
import kotlinx.coroutines.delay

internal enum class MicPhase { IDLE, STARTING, RECORDING, BUSY, DISABLED }

/**
 * The one microphone button, used by the keyboard and the Try screen. Blue mic: ready. Ring: starting or
 * transcribing. Red stop with a halo that follows the voice: recording. Grey: unavailable.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MicButton(
    phase: MicPhase,
    level: () -> Float,
    colors: PanelColors,
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val recording = phase == MicPhase.RECORDING
    val stops = recording || phase == MicPhase.STARTING
    val enabled = phase != MicPhase.BUSY && phase != MicPhase.DISABLED
    val still = rememberAnimationsOff(phase)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, tween(90), label = "press")
    val voice by animateFloatAsState(
        if (recording && !still) level().coerceIn(0f, 1f) else 0f,
        tween(120),
        label = "voice",
    )

    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (recording) Box(
            Modifier.fillMaxSize().drawBehind {
                drawCircle(colors.rec.copy(alpha = 0.3f), this.size.minDimension / 2 + 4.dp.toPx() + 8.dp.toPx() * voice)
            },
        )
        if (phase == MicPhase.STARTING || phase == MicPhase.BUSY) CircularProgressIndicator(
            Modifier.requiredSize(size + 10.dp),
            color = colors.accent,
            strokeWidth = 3.dp,
            trackColor = Color.Transparent,
        )
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(CircleShape)
                .background(
                    when {
                        recording -> colors.rec
                        enabled -> colors.accent
                        else -> colors.key2
                    },
                )
                .semantics { contentDescription = if (stops) "Stop dictation" else "Dictate" }
                .combinedClickable(
                    interactionSource = interaction,
                    indication = ripple(color = Color.White),
                    enabled = enabled,
                    role = Role.Button,
                    onLongClickLabel = if (onLongClick != null) "Cancel dictation" else null,
                    onLongClick = onLongClick,
                    hapticFeedbackEnabled = false,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (stops) Icons.Rounded.Stop else Icons.Rounded.Mic,
                contentDescription = null,
                tint = if (enabled) Color.White else colors.mute,
                modifier = Modifier.size(size * 0.46f),
            )
        }
    }
}

/** The accent disc with a mic, for places that lead to dictation but are not the button itself. */
@Composable
internal fun MicBadge(color: Color, size: Dp = 56.dp) {
    Box(Modifier.size(size).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Mic, null, Modifier.size(size / 2), tint = Color.White)
    }
}

private const val BARS = 22

/** Recent voice level. With animations removed it is a still meter that changes height only. */
@Composable
internal fun Waveform(level: () -> Float, color: Color = LocalContentColor.current, modifier: Modifier = Modifier) {
    val history = remember { mutableStateListOf<Float>().apply { repeat(BARS) { add(0f) } } }
    val current by rememberUpdatedState(level)
    val still = rememberAnimationsOff(Unit)
    LaunchedEffect(still) {
        while (true) {
            val value = current().coerceIn(0f, 1f)
            if (still) {
                for (i in history.indices) history[i] = value
                delay(300)
            } else {
                history.removeAt(0)
                history.add(value)
                delay(60)
            }
        }
    }
    // Decorative for TalkBack: the status text says what is happening.
    Canvas(modifier.width((BARS * 6 - 3).dp).height(30.dp)) {
        val bar = 3.dp.toPx()
        history.forEachIndexed { i, value ->
            val height = (4 + 24 * value).dp.toPx()
            drawRoundRect(
                color,
                topLeft = Offset(i * bar * 2, (this.size.height - height) / 2),
                size = Size(bar, height),
                cornerRadius = CornerRadius(bar / 2),
            )
        }
    }
}

/** "0:07" since [live] last became true. */
@Composable
internal fun elapsed(live: Boolean): String {
    var seconds by remember { mutableLongStateOf(0L) }
    LaunchedEffect(live) {
        seconds = 0
        val start = SystemClock.elapsedRealtime()
        while (live) {
            seconds = (SystemClock.elapsedRealtime() - start) / 1000
            delay(200)
        }
    }
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
