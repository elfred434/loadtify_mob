package com.elfred434.loadtify.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Nocturne — Authentic Downtify 3.0 Design Tokens (`frontend/src/styles/tokens.css`).
 */
val NocturneBg = Color(0xFF0B0C0E)          // --c-bg
val NocturneSide = Color(0xFF0F1012)        // --c-side
val NocturneSurface = Color(0xFF141518)     // --c-surface
val NocturneSurface2 = Color(0xFF1A1B1F)    // --c-surface-2
val NocturneRaised = Color(0xFF25262B)      // --c-raised
val NocturneLine = Color(0xFF1C1D21)        // --c-line
val NocturneLine2 = Color(0xFF1F2025)       // --c-line-2
val NocturneLine3 = Color(0xFF26272C)       // --c-line-3

val NocturneText = Color(0xFFECEDEF)        // --c-text
val NocturneText2 = Color(0xFFD3D5DA)       // --c-text-2
val NocturneText3 = Color(0xFFB5B8BF)       // --c-text-3
val NocturneMuted = Color(0xFF8B8F98)       // --c-muted
val NocturneFaint = Color(0xFF5D616A)       // --c-faint

val NocturneAccent = Color(0xFF1AD05C)      // --c-accent
val NocturneAccentHi = Color(0xFF48DD87)    // --c-accent-hi
val NocturneButtonGreen = Color(0xFF198C44) // Rich Downtify primary CTA fill
val NocturneOnAccent = Color(0xFF04140A)    // --c-on-accent
val NocturneGlass = Color(0xEB16171B)       // --c-glass (floating miniplayer)
val NocturneInvert = Color(0xFFECEDEF)      // --c-invert (Now Playing white play circle)
val NocturneOnInvert = Color(0xFF0B0C0E)    // --c-on-invert

// Source brand tokens from Downtify tokens.css + Genius signature yellow
val BrandSpotify = Color(0xFF1ED760)
val BrandYouTube = Color(0xFFFF4E45)
val BrandDeezer = Color(0xFFA238FF)
val BrandSoundCloud = Color(0xFFFF7B33)
val BrandGenius = Color(0xFFFFFF64)

val DangerRed = Color(0xFFF26D6D)           // --c-danger
val NocturneDanger = DangerRed
val WarnAmber = Color(0xFFE8B04B)           // --c-warn

// Backwards-compatible aliases
val EmeraldPrimary = NocturneAccent
val ObsidianBg = NocturneBg
val SurfaceDark = NocturneSurface
val SurfaceElevated = NocturneSurface2
val SurfaceHighlight = NocturneRaised
val TextPrimary = NocturneText
val TextSecondary = NocturneMuted

private val NocturneColorScheme = darkColorScheme(
    primary = NocturneAccent,
    onPrimary = NocturneOnAccent,
    primaryContainer = Color(0xFF132E1E),
    onPrimaryContainer = NocturneAccentHi,
    secondary = NocturneAccentHi,
    onSecondary = NocturneOnAccent,
    background = NocturneBg,
    onBackground = NocturneText,
    surface = NocturneSurface,
    onSurface = NocturneText,
    surfaceVariant = NocturneSurface2,
    onSurfaceVariant = NocturneMuted,
    outline = NocturneLine3,
    outlineVariant = NocturneLine2,
    error = DangerRed,
    onError = Color.White
)

private val NocturneTypography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp
    )
)

@Composable
fun LoadtifyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NocturneColorScheme,
        typography = NocturneTypography,
        content = content
    )
}
