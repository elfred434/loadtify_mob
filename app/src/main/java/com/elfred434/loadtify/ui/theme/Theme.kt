package com.elfred434.loadtify.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.model.AppThemeMode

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

// Downtify PR #727 Neutral Grey Palette (`frontend/src/stores/theme.js`)
private val GreyBg = Color(0xFF181A1F)
private val GreySurface = Color(0xFF22252C)
private val GreySurfaceHigh = Color(0xFF2C3039)
private val GreyBorder = Color(0xFF3A3F4B)

// Pure AMOLED Black Palette
private val AmoledBg = Color(0xFF000000)
private val AmoledSurface = Color(0xFF0A0C10)
private val AmoledSurfaceHigh = Color(0xFF141820)

private fun buildColorScheme(mode: AppThemeMode) = when (mode) {
    AppThemeMode.DARK -> darkColorScheme(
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
    AppThemeMode.GREY -> darkColorScheme(
        primary = DowntifyAccent,
        onPrimary = Color(0xFF041309),
        primaryContainer = Color(0xFF1D422B),
        onPrimaryContainer = Color(0xFFB9F6CA),
        secondary = Color(0xFF7CE8EC),
        onSecondary = Color(0xFF031B1C),
        background = GreyBg,
        onBackground = DowntifyTextPrimary,
        surface = GreySurface,
        onSurface = DowntifyTextPrimary,
        surfaceVariant = GreySurfaceHigh,
        onSurfaceVariant = Color(0xFFB0B7C6),
        outline = GreyBorder,
        error = DowntifyDanger,
        onError = Color.White
    )
    AppThemeMode.AMOLED -> darkColorScheme(
        primary = DowntifyAccent,
        onPrimary = Color(0xFF041309),
        primaryContainer = Color(0xFF0F301C),
        onPrimaryContainer = Color(0xFFB9F6CA),
        secondary = Color(0xFF5CE1E6),
        onSecondary = Color(0xFF031B1C),
        background = AmoledBg,
        onBackground = DowntifyTextPrimary,
        surface = AmoledSurface,
        onSurface = DowntifyTextPrimary,
        surfaceVariant = AmoledSurfaceHigh,
        onSurfaceVariant = DowntifyTextSecondary,
        outline = Color(0xFF1E2430),
        error = DowntifyDanger,
        onError = Color.White
    )
}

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
fun LoadtifyTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = buildColorScheme(themeMode),
        typography = LoadtifyTypography,
        content = content
    )
}
