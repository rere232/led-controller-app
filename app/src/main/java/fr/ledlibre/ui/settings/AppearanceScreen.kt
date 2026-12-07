package fr.ledlibre.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.ledlibre.R
import fr.ledlibre.data.AppearanceSettings
import fr.ledlibre.data.ContrastLevel
import fr.ledlibre.data.PaletteChoice
import fr.ledlibre.data.ThemeMode
import fr.ledlibre.data.UiDensity
import fr.ledlibre.ui.components.ColorDot
import fr.ledlibre.ui.components.GradientSlider
import fr.ledlibre.ui.components.Label
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.theme.LedTheme
import fr.ledlibre.ui.theme.dynamicColorAvailable
import kotlin.math.roundToInt

/** Réglages > Apparence. Chaque changement s'applique tout de suite, sans redémarrage. */
@Composable
fun AppearanceScreen(onBack: () -> Unit, vm: AppearanceViewModel = viewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()

    SubPage(stringResource(R.string.settings_appearance), onBack) {
        Section(stringResource(R.string.appearance_mode)) {
            RadioGroup(
                listOf(
                    ThemeMode.SYSTEM to stringResource(R.string.mode_system),
                    ThemeMode.LIGHT to stringResource(R.string.mode_light),
                    ThemeMode.DARK to stringResource(R.string.mode_dark),
                    ThemeMode.AMOLED to stringResource(R.string.mode_amoled),
                ),
                s.mode,
            ) { m -> vm.update { it.copy(mode = m) } }
        }

        Section(stringResource(R.string.appearance_palette)) {
            val palettes = buildList {
                if (dynamicColorAvailable) add(PaletteChoice.MATERIAL_YOU to stringResource(R.string.palette_material_you))
                add(PaletteChoice.NEON to stringResource(R.string.palette_neon))
                add(PaletteChoice.OCEAN to stringResource(R.string.palette_ocean))
                add(PaletteChoice.FOREST to stringResource(R.string.palette_forest))
                add(PaletteChoice.SUNSET to stringResource(R.string.palette_sunset))
                add(PaletteChoice.MONOCHROME to stringResource(R.string.palette_monochrome))
                add(PaletteChoice.CUSTOM to stringResource(R.string.palette_custom))
            }
            // Material You indisponible (Android 11 et moins) : Néon est la palette par défaut.
            val selected = if (s.palette == PaletteChoice.MATERIAL_YOU && !dynamicColorAvailable) PaletteChoice.NEON
            else s.palette
            RadioGroup(palettes, selected) { p -> vm.update { it.copy(palette = p) } }
            if (s.palette == PaletteChoice.CUSTOM) CustomAccentPicker(s.customAccent) { c ->
                vm.update { it.copy(customAccent = c) }
            }
            SwitchRow(stringResource(R.string.appearance_dynamic_accent), s.dynamicAccent) { v ->
                vm.update { it.copy(dynamicAccent = v) }
            }
        }

        Section(stringResource(R.string.appearance_contrast)) {
            RadioGroup(
                listOf(
                    ContrastLevel.STANDARD to stringResource(R.string.contrast_standard),
                    ContrastLevel.HIGH to stringResource(R.string.contrast_high),
                ),
                s.contrast,
            ) { c -> vm.update { it.copy(contrast = c) } }
        }

        Section(stringResource(R.string.appearance_text)) {
            Label(stringResource(R.string.appearance_text_size, (s.textScale * 100).roundToInt()))
            Slider(
                value = s.textScale,
                onValueChange = { v -> vm.update { it.copy(textScale = (v * 20).roundToInt() / 20f) } },
                valueRange = AppearanceSettings.MIN_TEXT_SCALE..AppearanceSettings.MAX_TEXT_SCALE,
                steps = 8,
            )
            Label(stringResource(R.string.appearance_density))
            RadioGroup(
                listOf(
                    UiDensity.COMFORTABLE to stringResource(R.string.density_comfortable),
                    UiDensity.COMPACT to stringResource(R.string.density_compact),
                ),
                s.density,
            ) { d -> vm.update { it.copy(density = d) } }
            SwitchRow(stringResource(R.string.appearance_reduce_motion), s.reduceMotion) { v ->
                vm.update { it.copy(reduceMotion = v) }
            }
        }
    }
}

/**
 * Accent perso : mêmes curseurs teinte/saturation que l'écran principal.
 * La roue chromatique du lot 2 les remplacera.
 */
@Composable
private fun CustomAccentPicker(argb: Int, onChange: (Int) -> Unit) {
    val hsv = remember(argb) { FloatArray(3).also { android.graphics.Color.colorToHSV(argb, it) } }
    val hue = hsv[0] / 360f
    val sat = hsv[1]
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(LedTheme.spacing.item), verticalAlignment = Alignment.CenterVertically) {
            ColorDot(Color(argb), size = 36)
            Text(stringResource(R.string.palette_custom), Modifier.padding(start = LedTheme.spacing.item))
        }
    }
    val hueLabel = stringResource(R.string.label_hue)
    Label(hueLabel)
    GradientSlider(
        value = hue,
        onChange = { h -> onChange(Color.hsv(h * 359.99f, sat, 1f).toArgb()) },
        colors = (0..6).map { Color.hsv(it * 60f, 1f, 1f) },
        label = hueLabel,
    )
    val satLabel = stringResource(R.string.label_saturation)
    Label(satLabel)
    GradientSlider(
        value = sat,
        onChange = { v -> onChange(Color.hsv(hue * 359.99f, v, 1f).toArgb()) },
        colors = listOf(Color.White, Color.hsv(hue * 360f, 1f, 1f)),
        label = satLabel,
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
