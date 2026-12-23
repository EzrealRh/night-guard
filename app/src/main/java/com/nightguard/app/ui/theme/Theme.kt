package com.nightguard.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object NgColors {
    val BgObsidian = Color(0xFF0A0B0E)
    val BgNightLock = Color(0xFF050608)
    val SurfaceCard = Color(0xFF13161C)
    val SurfaceElevated = Color(0xFF1B1F27)
    val SurfaceMuted = Color(0xFF101218)
    val BorderSubtle = Color(0xFF232834)
    val BorderStrong = Color(0xFF333A4A)

    val TextPrimary = Color(0xFFF2F4F8)
    val TextSecondary = Color(0xFF9AA3B2)
    val TextMuted = Color(0xFF667085)

    val Emerald = Color(0xFF34D399)
    val EmeraldBg = Color(0xFF102A21)
    val Amber = Color(0xFFF5B041)
    val AmberBg = Color(0xFF2B2110)
    val Coral = Color(0xFFF87171)
    val CoralBg = Color(0xFF2C1517)
    val SlateBlue = Color(0xFF60A5FA)
    val SlateBlueBg = Color(0xFF122138)
}

private val NightGuardScheme = darkColorScheme(
    primary = NgColors.Amber,
    onPrimary = Color(0xFF1A1205),
    secondary = NgColors.Emerald,
    onSecondary = Color(0xFF042217),
    background = NgColors.BgObsidian,
    onBackground = NgColors.TextPrimary,
    surface = NgColors.SurfaceCard,
    onSurface = NgColors.TextPrimary,
    surfaceVariant = NgColors.SurfaceElevated,
    onSurfaceVariant = NgColors.TextSecondary,
    error = NgColors.Coral,
    onError = Color(0xFF2C0909),
    outline = NgColors.BorderSubtle
)

@Composable
fun NightGuardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NightGuardScheme,
        content = content
    )
}
