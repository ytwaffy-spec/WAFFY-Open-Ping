package com.openping.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val ObsidianBg = Color(0xFF0A0E0D)
val CardSurface = Color(0xFF111816)
val CardSurfaceElevated = Color(0xFF16211E)
val CardBorder = Color(0xFF1E302B)
val NeonGreen = Color(0xFF00FF87)
val NeonGreenDim = Color(0xFF00C769)
val CyanMint = Color(0xFF00D4AA)
val WarningAmber = Color(0xFFFFB800)
val CriticalRed = Color(0xFFFF4D4D)
val TextPrimary = Color(0xFFF2F7F5)
val TextMuted = Color(0xFF7E948C)

private val OpenPingColors = darkColorScheme(
    primary = NeonGreen,
    onPrimary = Color(0xFF04140C),
    secondary = CyanMint,
    background = ObsidianBg,
    surface = CardSurface,
    surfaceVariant = CardSurfaceElevated,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextMuted,
    error = CriticalRed,
    outline = CardBorder
)

private val OpenPingTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp, color = TextPrimary),
    headlineMedium = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
    bodyMedium = TextStyle(fontSize = 13.sp, color = TextPrimary),
    bodySmall = TextStyle(fontSize = 12.sp, color = TextMuted),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
)

@Composable
fun OpenPingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OpenPingColors,
        typography = OpenPingTypography,
        content = content
    )
}
