package com.elfred434.loadtify.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val DowntifyBg = Color(0xFF090B0F)
val DowntifySurface = Color(0xFF12161E)
val DowntifySurfaceHigh = Color(0xFF1A202C)
val DowntifyBorder = Color(0xFF252D3D)
val DowntifyAccent = Color(0xFF1ED760)
val DowntifyAccentDim = Color(0xFF149E46)
val DowntifyTextPrimary = Color(0xFFF5F7FA)
val DowntifyTextSecondary = Color(0xFF9BA4B5)
val DowntifyDanger = Color(0xFFFF5A65)
val DowntifyWarning = Color(0xFFFFB84D)

private val LoadtifyColorScheme = darkColorScheme(
    primary = DowntifyAccent,
    onPrimary = Color(0xFF041309),
    primaryContainer = Color(0xFF123821),
    onPrimaryContainer = Color(0xFFB9F6CA),
    secondary = Color(0xFF5CE1E6),
    onSecondary = Color(0xFF031B1C),
    background = DowntifyBg,
    onBackground = DowntifyTextPrimary,
    surface = DowntifySurface,
    onSurface = DowntifyTextPrimary,
    surfaceVariant = DowntifySurfaceHigh,
    onSurfaceVariant = DowntifyTextSecondary,
    outline = DowntifyBorder,
    error = DowntifyDanger,
    onError = Color.White
)

private val LoadtifyTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun LoadtifyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LoadtifyColorScheme,
        typography = LoadtifyTypography,
        content = content
    )
}
