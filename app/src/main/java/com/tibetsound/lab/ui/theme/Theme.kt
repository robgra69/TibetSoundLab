package com.tibetsound.lab.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Palette "Bronzo & Notte": bronzo/oro su fondo ossidiana, con acqua e salvia come accenti. */
object TibetPalette {
    val Night = Color(0xFF0A0F14)
    val Obsidian = Color(0xFF0D1217)
    val Surface = Color(0xFF141B22)
    val SurfaceHigh = Color(0xFF1A232D)
    val SurfaceHighest = Color(0xFF212C38)
    val Gold = Color(0xFFE8C166)
    val GoldLight = Color(0xFFF3D58D)
    val GoldDeep = Color(0xFFB8893A)
    val Cyan = Color(0xFF5CE1E6)
    val Sage = Color(0xFF81C784)
    val Coral = Color(0xFFFF8A65)
    val TextHigh = Color(0xFFECEFF1)
    val TextMuted = Color(0xFFB0BEC5)
    val Hairline = Color(0xFF2A3642)

    /** Sfondo dell'app: leggero alone caldo in alto che sfuma nell'ossidiana. */
    val AppBackground: Brush = Brush.verticalGradient(
        0f to Color(0xFF16130C),
        0.28f to Obsidian,
        1f to Night
    )

    /** Bordo sottile "metallico" per le card. */
    val CardBorder: Brush = Brush.linearGradient(
        listOf(Color(0x66E8C166), Color(0x1AE8C166), Color(0x335CE1E6))
    )

    /** Riempimento delle card: da ossidiana a un blu profondo. */
    val CardFill: Brush = Brush.verticalGradient(
        listOf(Color(0xFF18212C), Color(0xFF121A23))
    )
}

private val TibetColorScheme = darkColorScheme(
    primary = TibetPalette.Gold,
    onPrimary = Color(0xFF1A1405),
    primaryContainer = Color(0xFF2B230D),
    onPrimaryContainer = TibetPalette.GoldLight,
    secondary = TibetPalette.Cyan,
    onSecondary = Color(0xFF042225),
    secondaryContainer = Color(0xFF0F2D33),
    onSecondaryContainer = Color(0xFFA7F0F3),
    tertiary = TibetPalette.Sage,
    onTertiary = Color(0xFF0B2410),
    tertiaryContainer = Color(0xFF16301A),
    onTertiaryContainer = Color(0xFFB9E6BC),
    error = Color(0xFFEF5350),
    onError = Color(0xFF2B0A09),
    errorContainer = Color(0xFF3B1513),
    onErrorContainer = Color(0xFFFFC9C5),
    background = TibetPalette.Obsidian,
    onBackground = TibetPalette.TextHigh,
    surface = TibetPalette.Obsidian,
    onSurface = TibetPalette.TextHigh,
    surfaceVariant = TibetPalette.Surface,
    onSurfaceVariant = TibetPalette.TextMuted,
    // Senza questi valori Material3 usa grigi violacei di default, in contrasto con la palette.
    surfaceContainerLowest = TibetPalette.Night,
    surfaceContainerLow = Color(0xFF121A23),
    surfaceContainer = TibetPalette.Surface,
    surfaceContainerHigh = TibetPalette.SurfaceHigh,
    surfaceContainerHighest = TibetPalette.SurfaceHighest,
    outline = Color(0xFF3A4A57),
    outlineVariant = TibetPalette.Hairline
)

private val TibetShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private val TechnicalDisplay = FontFamily.SansSerif
private val TechnicalBody = FontFamily.SansSerif
private val TechnicalMono = FontFamily.Monospace

private val TibetTypography = Typography(
    displaySmall = TextStyle(fontFamily = TechnicalDisplay, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontFamily = TechnicalDisplay, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontFamily = TechnicalDisplay, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontFamily = TechnicalDisplay, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 27.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = TechnicalDisplay, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp, letterSpacing = (-0.15).sp),
    titleMedium = TextStyle(fontFamily = TechnicalBody, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontFamily = TechnicalBody, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.15.sp),
    bodyLarge = TextStyle(fontFamily = TechnicalBody, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    bodyMedium = TextStyle(fontFamily = TechnicalBody, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp, letterSpacing = 0.15.sp),
    bodySmall = TextStyle(fontFamily = TechnicalBody, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = 0.2.sp),
    labelLarge = TextStyle(fontFamily = TechnicalBody, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.25.sp),
    labelMedium = TextStyle(fontFamily = TechnicalBody, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.35.sp),
    labelSmall = TextStyle(fontFamily = TechnicalBody, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.45.sp)
)

/** Stile numerico allineato per valori strumentali (Hz, cents, dB, rapporti). */
val TechnicalNumericStyle: TextStyle = TextStyle(
    fontFamily = TechnicalMono,
    fontWeight = FontWeight.SemiBold,
    fontFeatureSettings = "tnum"
)

@Composable
fun TibetSoundTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TibetColorScheme,
        shapes = TibetShapes,
        typography = TibetTypography,
        content = content
    )
}
