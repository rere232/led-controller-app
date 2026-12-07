package fr.ledlibre.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.ledlibre.data.AppearanceSettings
import fr.ledlibre.data.ContrastLevel
import fr.ledlibre.data.PaletteChoice
import fr.ledlibre.data.ThemeMode
import fr.ledlibre.data.UiDensity

/** Espacements, réduits en densité « Compacte ». Les cibles tactiles restent à 48 dp. */
@Immutable
data class Spacing(val screen: Dp, val section: Dp, val item: Dp, val small: Dp)

private val Comfortable = Spacing(screen = 16.dp, section = 16.dp, item = 10.dp, small = 8.dp)
private val Compact = Spacing(screen = 12.dp, section = 10.dp, item = 6.dp, small = 4.dp)

val LocalSpacing = staticCompositionLocalOf { Comfortable }

/** « Réduire les animations » : transitions et aperçus animés désactivés. */
val LocalReduceMotion = staticCompositionLocalOf { false }

object LedTheme {
    val spacing: Spacing
        @Composable @ReadOnlyComposable get() = LocalSpacing.current
    val reduceMotion: Boolean
        @Composable @ReadOnlyComposable get() = LocalReduceMotion.current
}

val dynamicColorAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Vrai si le thème effectif est sombre (sert aussi aux icônes des barres système). */
@Composable
fun AppearanceSettings.isDark(): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.AMOLED -> true
}

/**
 * Thème de l'app. Tout changement de [appearance] s'applique immédiatement, sans recréer l'activité.
 * @param ledColor couleur actuelle du ruban (ARGB), utilisée si « Accent dynamique » est activé
 */
@Composable
fun LedTheme(appearance: AppearanceSettings, ledColor: Int?, content: @Composable () -> Unit) {
    val dark = appearance.isDark()
    val amoled = appearance.mode == ThemeMode.AMOLED
    val high = appearance.contrast == ContrastLevel.HIGH
    val ctx = LocalContext.current

    val palette = if (appearance.palette == PaletteChoice.MATERIAL_YOU && !dynamicColorAvailable) {
        PaletteChoice.NEON
    } else {
        appearance.palette
    }
    val source = if (appearance.dynamicAccent && ledColor != null) ledColor
    else PaletteSources.of(palette, appearance.customAccent)

    val scheme = remember(source, dark, amoled, high, ctx) {
        if (source != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            SchemeGenerator.generate(source ?: PaletteSources.NEON, dark, amoled, high).toColorScheme(dark)
        } else {
            // Material You : couleurs du système, ajustées pour AMOLED ou le contraste élevé.
            val dynamic = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            when {
                high -> SchemeGenerator.generate(dynamic.primary.toArgb(), dark, amoled, true).toColorScheme(dark)
                amoled -> dynamic.copy(
                    background = Color.Black, surface = Color.Black, surfaceDim = Color.Black,
                    surfaceContainerLowest = Color.Black,
                )
                else -> dynamic
            }
        }
    }

    val density = LocalDensity.current
    val spacing = if (appearance.density == UiDensity.COMPACT) Compact else Comfortable
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale * appearance.textScale),
        LocalSpacing provides spacing,
        LocalReduceMotion provides appearance.reduceMotion,
    ) {
        MaterialTheme(colorScheme = scheme, typography = LedTypography, shapes = LedShapes, content = content)
    }
}

private fun SchemeColors.toColorScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(primary), onPrimary = Color(onPrimary),
        primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
        inversePrimary = Color(inversePrimary),
        secondary = Color(secondary), onSecondary = Color(onSecondary),
        secondaryContainer = Color(secondaryContainer), onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(tertiary), onTertiary = Color(onTertiary),
        tertiaryContainer = Color(tertiaryContainer), onTertiaryContainer = Color(onTertiaryContainer),
        error = Color(error), onError = Color(onError),
        errorContainer = Color(errorContainer), onErrorContainer = Color(onErrorContainer),
        background = Color(background), onBackground = Color(onBackground),
        surface = Color(surface), onSurface = Color(onSurface),
        surfaceVariant = Color(surfaceVariant), onSurfaceVariant = Color(onSurfaceVariant),
        surfaceTint = Color(primary),
        outline = Color(outline), outlineVariant = Color(outlineVariant),
        inverseSurface = Color(inverseSurface), inverseOnSurface = Color(inverseOnSurface),
        surfaceDim = Color(surfaceDim), surfaceBright = Color(surfaceBright),
        surfaceContainerLowest = Color(surfaceContainerLowest), surfaceContainerLow = Color(surfaceContainerLow),
        surfaceContainer = Color(surfaceContainer), surfaceContainerHigh = Color(surfaceContainerHigh),
        surfaceContainerHighest = Color(surfaceContainerHighest),
    )
}
