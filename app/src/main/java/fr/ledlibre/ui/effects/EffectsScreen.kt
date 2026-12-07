package fr.ledlibre.ui.effects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ledlibre.R
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.ComingSoon
import fr.ledlibre.ui.components.Label
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.TabPage
import fr.ledlibre.ui.components.hwEffectNames
import fr.ledlibre.ui.components.labelRes
import fr.ledlibre.protocol.EffectFamily
import fr.ledlibre.service.HwEffect
import fr.ledlibre.ui.theme.LedTheme
import kotlin.math.roundToInt

/** Onglet Effets : sous-onglets Contrôleur, Maison et Musique. */
@Composable
fun EffectsScreen(vm: LedViewModel, onDevices: () -> Unit, onSettings: () -> Unit, onCreateEffect: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(R.string.effects_tab_controller, R.string.effects_tab_app, R.string.effects_tab_music)
    TabPage(stringResource(R.string.tab_effects), vm, onDevices, onSettings) {
        TabRow(selectedTabIndex = tab) {
            tabs.forEachIndexed { i, res ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(res)) })
            }
        }
        when (tab) {
            0 -> ControllerEffects(vm)
            1 -> AppEffects(vm, onCreateEffect)
            else -> ComingSoon()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControllerEffects(vm: LedViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val spacing = LedTheme.spacing
    Section(stringResource(R.string.label_hw_effects)) {
        Label(stringResource(R.string.label_speed, s.speed))
        Slider(
            value = s.speed.toFloat(),
            onValueChange = { vm.updateSpeed(it.roundToInt()) },
            valueRange = 1f..10f,
            steps = 8,
        )
        Text(
            stringResource(R.string.hw_brightness_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        EffectFamily.entries.forEach { family ->
            Label(stringResource(if (family == EffectFamily.A) R.string.hw_family_a else R.string.hw_family_b))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                hwEffectNames(family).forEachIndexed { id, name ->
                    FilterChip(
                        selected = s.hwEffect == HwEffect(family, id),
                        onClick = { vm.setHardwareEffect(family, id) },
                        label = { Text(name) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppEffects(vm: LedViewModel, onCreateEffect: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val spacing = LedTheme.spacing
    Section(stringResource(R.string.label_app_effects)) {
        Label(stringResource(R.string.label_speed, s.speed))
        Slider(
            value = s.speed.toFloat(),
            onValueChange = { vm.updateSpeed(it.roundToInt()) },
            valueRange = 1f..10f,
            steps = 8,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
            AppEffect.entries.forEach { e ->
                FilterChip(
                    selected = s.appEffect == e,
                    onClick = { if (s.appEffect == e) vm.stopAppEffect() else vm.startAppEffect(e) },
                    label = { Text(stringResource(e.labelRes)) },
                )
            }
        }
        OutlinedButton(onClick = onCreateEffect) { Text(stringResource(R.string.action_create_effect)) }
    }
}
