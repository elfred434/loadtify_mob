package com.elfred434.loadtify.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val EmeraldPrimary = Color(0xFF1AD05C)
val EmeraldDim = Color(0xFF129642)
val ObsidianBg = Color(0xFF090D0B)
val SurfaceDark = Color(0xFF121915)
val SurfaceElevated = Color(0xFF1A241E)
val SurfaceHighlight = Color(0xFF233029)
val TextPrimary = Color(0xFFF3F7F5)
val TextSecondary = Color(0xFF9BAEA4)
val DangerRed = Color(0xFFFF5C5C)

private val LoadtifyDarkColors = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color(0xFF041F0E),
    primaryContainer = Color(0xFF103820),
    onPrimaryContainer = Color(0xFFA7F5C1),
    secondary = Color(0xFF6FE39B),
    onSecondary = Color(0xFF062914),
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    error = DangerRed,
    onError = Color.White
)

private val LoadtifyTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun LoadtifyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LoadtifyDarkColors,
        typography = LoadtifyTypography,
        content = content
    )
}
