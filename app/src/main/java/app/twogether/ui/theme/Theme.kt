package app.twogether.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = Rose,
    onPrimary = Color.White,
    primaryContainer = Blush,
    onPrimaryContainer = RoseDeep,
    secondary = Terracotta,
    onSecondary = Color.White,
    secondaryContainer = PeachLight,
    onSecondaryContainer = PeachDeep,
    tertiary = Plum,
    onTertiary = Color.White,
    tertiaryContainer = PlumLight,
    onTertiaryContainer = RoseDeep,
    background = Cream,
    onBackground = Cocoa,
    surface = Cream,
    onSurface = Cocoa,
    surfaceVariant = Shell,
    onSurfaceVariant = CocoaMuted,
    outline = Color(0xFFA88A8F),
    outlineVariant = Color(0xFFE6CFD2),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF3EE),
    surfaceContainer = Color(0xFFFFEDE8),
    surfaceContainerHigh = Color(0xFFFCE6E2),
    surfaceContainerHighest = Color(0xFFF7E0DC),
)

private val DarkColors = darkColorScheme(
    primary = RoseNight,
    onPrimary = RoseDeep,
    primaryContainer = RoseNightContainer,
    onPrimaryContainer = Blush,
    secondary = PeachNight,
    onSecondary = PeachDeep,
    secondaryContainer = PeachNightContainer,
    onSecondaryContainer = PeachLight,
    tertiary = PlumNight,
    onTertiary = RoseDeep,
    tertiaryContainer = PlumNightContainer,
    onTertiaryContainer = PlumLight,
    background = NightBackground,
    onBackground = NightOnBackground,
    surface = NightBackground,
    onSurface = NightOnBackground,
    surfaceVariant = NightVariant,
    onSurfaceVariant = NightOnVariant,
    outline = Color(0xFFA08A8E),
    outlineVariant = NightVariant,
    surfaceContainerLowest = Color(0xFF170F11),
    surfaceContainerLow = Color(0xFF251C1E),
    surfaceContainer = Color(0xFF2A2022),
    surfaceContainerHigh = Color(0xFF352A2D),
    surfaceContainerHighest = Color(0xFF403538),
)

// Generous rounding everywhere: photo cards use "large" / "extraLarge".
private val TwogetherShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/**
 * Headings in a soft serif (Android's built-in Noto Serif) for a warm, letter-like
 * feel; everything else stays in the phone's clean sans-serif. Built-in fonts mean
 * nothing to download, and if a phone lacks one Android quietly uses its default.
 */
private val TwogetherTypography = Typography().run {
    fun TextStyle.serif() = copy(fontFamily = FontFamily.Serif)
    copy(
        displayLarge = displayLarge.serif(),
        displayMedium = displayMedium.serif(),
        displaySmall = displaySmall.serif(),
        headlineLarge = headlineLarge.serif(),
        headlineMedium = headlineMedium.serif(),
        headlineSmall = headlineSmall.serif(),
        titleLarge = titleLarge.serif(),
    )
}

/** The "Twogether" wordmark: Android's built-in script font (Dancing Script). */
val BrandFont: FontFamily = FontFamily.Cursive

/** True when the dark palette is showing. */
val ColorScheme.isDark: Boolean get() = background.luminance() < 0.5f

/**
 * Follows the phone's light/dark setting. Android 12+ "dynamic color" (colors
 * taken from the wallpaper) is deliberately not used, so the app always keeps
 * its own warm palette.
 */
@Composable
fun TwogetherTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = TwogetherShapes,
        typography = TwogetherTypography,
        content = content,
    )
}
