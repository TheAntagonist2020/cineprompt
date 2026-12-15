package com.lunarafilm.cineprompt.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme

/**
 * LG OLED-calibrated Cinema Editorial palette:
 * - True #000000 black background (OLED pixels completely OFF — infinite contrast, burn-in conscious).
 * - Warm cinema amber (#D9A45B, matching web `hsl(38, 55%, 60%)`) for primary actions & D-pad focus rings.
 * - Warm ivory (#F0ECE4) primary copy and restrained stone-gray secondary labels.
 */
object CineColors {
    val OledBlack = Color(0xFF000000)
    val SurfaceDark = Color(0xFF0C0C0F)
    val SurfaceElevated = Color(0xFF151519)
    val BorderSubtle = Color(0xFF242429)
    val Amber = Color(0xFFD9A45B)
    val AmberBright = Color(0xFFF0C27B)
    val AmberDim = Color(0xFF6B522D)
    val Ivory = Color(0xFFF0ECE4)
    val Muted = Color(0xFFA29B90)
    val SubtleText = Color(0xFF706B63)
    val UrgentRed = Color(0xFFD65A4F)
    val UrgentBg = Color(0xFF2A110F)
    val SuccessGreen = Color(0xFF73B586)
    val SuccessBg = Color(0xFF102418)
    val PlexGold = Color(0xFFE5A00D)
}

private val CineColorScheme = darkColorScheme(
    primary = CineColors.Amber,
    onPrimary = Color(0xFF0A0A0C),
    primaryContainer = Color(0xFF332614),
    onPrimaryContainer = CineColors.AmberBright,
    secondary = Color(0xFF232227),
    onSecondary = CineColors.Ivory,
    background = CineColors.OledBlack,
    onBackground = CineColors.Ivory,
    surface = CineColors.SurfaceDark,
    onSurface = CineColors.Ivory,
    surfaceVariant = CineColors.SurfaceElevated,
    onSurfaceVariant = CineColors.Muted,
    border = CineColors.BorderSubtle,
    error = CineColors.UrgentRed,
    onError = Color.White,
)

private val CineTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 46.sp,
        lineHeight = 50.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 34.sp,
        lineHeight = 38.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        fontSize = 26.sp,
        lineHeight = 30.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 21.sp,
        lineHeight = 25.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontStyle = FontStyle.Italic,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        letterSpacing = 1.4.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 1.6.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        letterSpacing = 1.4.sp,
    ),
)

@Composable
fun CinepromptTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CineColorScheme,
        typography = CineTypography,
        content = content,
    )
}
