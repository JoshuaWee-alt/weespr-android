package com.joshua.weespr.ui

import android.provider.Settings
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Text pairs are at least 4.5:1. In dark mode primary is pale so that it also reads as text.
private val Light = lightColorScheme(
    primary = Color(0xFF2F62D9), onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE5FD), onPrimaryContainer = Color(0xFF10265E),
    secondary = Color(0xFF2F62D9), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDBE5FD), onSecondaryContainer = Color(0xFF10265E),
    background = Color(0xFFF1F2F4), onBackground = Color(0xFF1B1C1F),
    surface = Color(0xFFF1F2F4), onSurface = Color(0xFF1B1C1F),
    surfaceVariant = Color(0xFFE3E5E9), onSurfaceVariant = Color(0xFF565961),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE3E5E9),
    outline = Color(0xFF6F737C), outlineVariant = Color(0xFFDFE1E6),
    error = Color(0xFFB3261E), onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9AB8FF), onPrimary = Color(0xFF0A1F52),
    primaryContainer = Color(0xFF263A68), onPrimaryContainer = Color(0xFFDCE6FF),
    secondary = Color(0xFF9AB8FF), onSecondary = Color(0xFF0A1F52),
    secondaryContainer = Color(0xFF263A68), onSecondaryContainer = Color(0xFFDCE6FF),
    background = Color(0xFF141416), onBackground = Color(0xFFF0F0F0),
    surface = Color(0xFF141416), onSurface = Color(0xFFF0F0F0),
    surfaceVariant = Color(0xFF3A3A3F), onSurfaceVariant = Color(0xFFB0B3BB),
    surfaceContainerLowest = Color(0xFF232325), surfaceContainerLow = Color(0xFF232325),
    surfaceContainer = Color(0xFF232325), surfaceContainerHigh = Color(0xFF2A2A2D),
    surfaceContainerHighest = Color(0xFF3A3A3F),
    outline = Color(0xFF8B8E96), outlineVariant = Color(0xFF38383D),
    error = Color(0xFFFF8A80), onError = Color(0xFF410002),
)

/** Keys, chips, text fields and keycaps share one corner; cards use a larger one. */
internal val KeyShape = RoundedCornerShape(12.dp)
internal val CardShape = RoundedCornerShape(24.dp)

private val WeesprShapes = Shapes(extraSmall = KeyShape, small = KeyShape, large = CardShape)

private val WeesprType = Typography().let {
    it.copy(
        headlineMedium = it.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = it.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = it.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = it.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp, letterSpacing = 0.sp),
        bodyMedium = it.bodyMedium.copy(letterSpacing = 0.sp),
    )
}

@Composable
internal fun WeesprTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        shapes = WeesprShapes,
        typography = WeesprType,
        content = content,
    )
}

/** True when the system "Remove animations" setting is on. Read again whenever [key] changes. */
@Composable
internal fun rememberAnimationsOff(key: Any?): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(key) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/** A text size that follows the font setting only up to 130%, for keycaps of a fixed width. */
@Composable
internal fun keySp(size: Int): TextUnit {
    val scale = LocalDensity.current.fontScale
    return (size * minOf(scale, 1.3f) / scale).sp
}
