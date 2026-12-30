package ir.rakhsh.dl.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ir.rakhsh.dl.data.prefs.AccentColor

private val LightScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightError,
    onError = Color.White,
)

private val DarkScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = DarkOnError,
)

private val AmoledScheme = DarkScheme.copy(
    background = AmoledBackground,
    surface = AmoledSurface,
    surfaceVariant = AmoledSurfaceVariant,
)

/**
 * Accent palettes are only used when dynamic colour is off: wallpaper colours always win,
 * because that is what the platform promises when the toggle is on.
 */
private data class Accent(
    val light: Color,
    val lightContainer: Color,
    val onLightContainer: Color,
    val dark: Color,
    val darkContainer: Color,
    val onDarkContainer: Color,
)

private fun accentOf(accent: AccentColor): Accent = when (accent) {
    AccentColor.BRAND -> Accent(
        light = Teal,
        lightContainer = TealSoft,
        onLightContainer = Color(0xFF06302C),
        dark = DarkPrimary,
        darkContainer = Color(0xFF16304A),
        onDarkContainer = Color(0xFFFDF6EC),
    )

    AccentColor.OCEAN -> Accent(
        light = Color(0xFF2563EB),
        lightContainer = Color(0xFFDCEBFF),
        onLightContainer = Color(0xFF062B5E),
        dark = Color(0xFF8DBBFF),
        darkContainer = Color(0xFF17457F),
        onDarkContainer = Color(0xFFD7E7FF),
    )

    AccentColor.AMBER -> Accent(
        light = Color(0xFFB45309),
        lightContainer = Color(0xFFFFEBC7),
        onLightContainer = Color(0xFF3A1A00),
        dark = Color(0xFFFFC46B),
        darkContainer = Color(0xFF6B3B00),
        onDarkContainer = Color(0xFFFFEBC7),
    )

    AccentColor.FOREST -> Accent(
        light = Color(0xFF15803D),
        lightContainer = Color(0xFFD6F5DE),
        onLightContainer = Color(0xFF062F16),
        dark = Color(0xFF86E0A0),
        darkContainer = Color(0xFF14532D),
        onDarkContainer = Color(0xFFD6F5DE),
    )
}

private fun ColorScheme.withAccent(accent: Accent, dark: Boolean): ColorScheme = if (dark) {
    copy(
        primary = accent.dark,
        onPrimary = DarkOnAccent,
        primaryContainer = accent.darkContainer,
        onPrimaryContainer = accent.onDarkContainer,
    )
} else {
    copy(
        primary = accent.light,
        onPrimary = Color.White,
        primaryContainer = accent.lightContainer,
        onPrimaryContainer = accent.onLightContainer,
    )
}

/** One radius scale for the whole app, so cards, chips and sheets feel like one product. */
private val RakhshShapes = Shapes(
    extraSmall = RoundedCornerShape(9.dp),
    small = RoundedCornerShape(11.dp),
    medium = RoundedCornerShape(15.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun RakhshTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    amoled: Boolean = false,
    accent: AccentColor = AccentColor.BRAND,
    fontScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val palette = accentOf(accent)

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        darkTheme && amoled -> AmoledScheme.withAccent(palette, dark = true)
        darkTheme -> DarkScheme.withAccent(palette, dark = true)
        else -> LightScheme.withAccent(palette, dark = false)
    }

    val density = LocalDensity.current
    val scaled = Density(density.density, (density.fontScale * fontScale).coerceIn(0.7f, 1.6f))
    CompositionLocalProvider(LocalDensity provides scaled) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = RakhshTypography,
            shapes = RakhshShapes,
            content = content,
        )
    }
}
