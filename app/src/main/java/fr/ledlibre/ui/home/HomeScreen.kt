package fr.ledlibre.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ledlibre.R
import fr.ledlibre.ble.LinkStatus
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.BluetoothOffCard
import fr.ledlibre.ui.components.ColorDot
import fr.ledlibre.ui.components.GradientSlider
import fr.ledlibre.ui.components.Label
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.TabPage
import fr.ledlibre.ui.scenes.SceneCard
import androidx.compose.foundation.layout.width
import fr.ledlibre.ui.components.hwEffectName
import fr.ledlibre.ui.components.labelRes
import fr.ledlibre.ui.components.messageText
import fr.ledlibre.ui.theme.LedTheme

private const val HOME_FAVORITES = 8
private const val HOME_SCENES = 4

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    vm: LedViewModel,
    onDevices: () -> Unit,
    onSettings: () -> Unit,
    onAdvancedColor: () -> Unit,
    onScenes: () -> Unit,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val scenes by vm.scenes.collectAsStateWithLifecycle()
    val spacing = LedTheme.spacing

    TabPage(stringResource(R.string.tab_home), vm, onDevices, onSettings) {
        BluetoothOffCard(onTurnedOn = vm::autoConnect)
        if (status != LinkStatus.CONNECTED) {
            Section(stringResource(R.string.home_not_connected)) {
                message?.let { Text(messageText(it), color = MaterialTheme.colorScheme.error) }
                Button(onClick = onDevices) { Text(stringResource(R.string.action_find_strip)) }
            }
        }

        Section(stringResource(R.string.section_power)) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.item)) {
                Button(onClick = { vm.power(true) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.power_on))
                }
                FilledTonalButton(onClick = { vm.power(false) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.power_off))
                }
            }
        }

        // Scènes épinglées (4 au plus).
        val pinned = scenes.filter { it.pinned }.take(HOME_SCENES)
        if (pinned.isNotEmpty()) {
            Section(stringResource(R.string.home_pinned_scenes)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.item),
                    verticalArrangement = Arrangement.spacedBy(spacing.item),
                ) {
                    pinned.forEach { sc ->
                        SceneCard(sc, onApply = { vm.applyScene(sc) }, onEdit = onScenes, modifier = Modifier.width(150.dp))
                    }
                }
            }
        }

        SleepTimer(vm)

        // Effet en cours, avec bouton Stop.
        val effectName = s.music?.let { stringResource(R.string.effects_tab_music) }
            ?: s.customEffect?.name
            ?: s.appEffect?.let { stringResource(it.labelRes) }
            ?: s.hwEffect?.let { hwEffectName(it) }
        if (effectName != null) {
            Section(stringResource(R.string.running_effect, effectName)) {
                OutlinedButton(onClick = vm::stopAnyEffect) { Text(stringResource(R.string.action_stop_effect)) }
            }
        }

        Section(stringResource(R.string.section_color)) {
            val hueLabel = stringResource(R.string.label_hue)
            Label(hueLabel)
            GradientSlider(
                value = s.hue,
                onChange = vm::updateHue,
                colors = (0..6).map { Color.hsv(it * 60f, 1f, 1f) },
                label = hueLabel,
            )
            val satLabel = stringResource(R.string.label_saturation)
            Label(satLabel)
            GradientSlider(
                value = s.sat,
                onChange = vm::updateSat,
                colors = listOf(Color.White, Color.hsv(s.hue * 360f, 1f, 1f)),
                label = satLabel,
            )
            val briLabel = stringResource(R.string.label_brightness)
            Label(briLabel)
            GradientSlider(
                value = s.bri,
                onChange = vm::updateBri,
                colors = listOf(Color.Black, Color.hsv(s.hue * 360f, s.sat, 1f)),
                label = briLabel,
            )

            Label(stringResource(R.string.label_favorites))
            val addLabel = stringResource(R.string.favorite_add)
            val favoriteLabel = stringResource(R.string.favorite)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.item),
                verticalArrangement = Arrangement.spacedBy(spacing.item),
            ) {
                // 8 favoris sur l'accueil ; la liste complète se gère dans Couleur avancée.
                s.favorites.take(HOME_FAVORITES).forEachIndexed { i, f ->
                    ColorDot(
                        Color.hsv(f.hue * 360f, f.sat, 1f),
                        size = 48,
                        label = f.name,
                        modifier = Modifier
                            .clip(CircleShape)
                            .combinedClickable(
                                onClickLabel = favoriteLabel,
                                onClick = { vm.applyFavorite(f) },
                                onLongClick = { vm.removeFavorite(i) },
                            ),
                    )
                }
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable(onClickLabel = addLabel) { vm.addFavorite() }
                        .semantics { contentDescription = addLabel },
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.favorite_add_symbol), style = MaterialTheme.typography.titleLarge) }
            }
            TextButton(onClick = onAdvancedColor, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.title_advanced_color))
            }
        }
    }
}

/** Minuteur de sommeil : extinction progressive en 5 à 60 min. */
@Composable
private fun SleepTimer(vm: LedViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    var minutes by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(30) }
    Section(stringResource(R.string.sleep_timer)) {
        val ends = s.sleepEndsAt
        if (ends != null) {
            var now by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
            androidx.compose.runtime.LaunchedEffect(ends) {
                while (now < ends) {
                    kotlinx.coroutines.delay(1_000)
                    now = System.currentTimeMillis()
                }
            }
            val left = ((ends - now) / 60_000 + 1).toInt().coerceAtLeast(1)
            Text(androidx.compose.ui.res.pluralStringResource(R.plurals.sleep_timer_left, left, left))
            OutlinedButton(onClick = vm::cancelSleepTimer) { Text(stringResource(R.string.sleep_timer_cancel)) }
        } else {
            fr.ledlibre.ui.components.LabeledSlider(
                label = stringResource(R.string.duration_minutes, minutes),
                value = minutes.toFloat(),
                onValueChange = { minutes = (it / 5).roundToInt() * 5 },
                valueRange = 5f..60f,
                steps = 10,
            )
            OutlinedButton(onClick = { vm.startSleepTimer(minutes) }) { Text(stringResource(R.string.sleep_timer_start)) }
        }
    }
}
