package fr.ledlibre.ui.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ledlibre.R
import fr.ledlibre.ui.components.LabeledSlider
import fr.ledlibre.ble.ConnectionPhase
import fr.ledlibre.data.SceneIcon
import fr.ledlibre.protocol.Calibration
import fr.ledlibre.protocol.ChannelOrder
import fr.ledlibre.protocol.Rgb
import fr.ledlibre.schedule.TargetRef
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.Label
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.components.driverLabel
import fr.ledlibre.ui.scenes.labelRes
import fr.ledlibre.ui.scenes.vector
import fr.ledlibre.ui.theme.LedTheme
import kotlin.math.roundToInt

/** Détail d'un ruban : surnom, icône, identification, horloge, calibration, oubli. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceDetailScreen(address: String, vm: LedViewModel, onBack: () -> Unit) {
    val connections by vm.connections.collectAsStateWithLifecycle()
    val known by vm.knownDevices.collectAsStateWithLifecycle()
    val calibrations by vm.calibrations.collectAsStateWithLifecycle()
    val device = known.firstOrNull { it.address == address }
    val active = connections[address]?.phase == ConnectionPhase.CONNECTED
    val cal = calibrations[address] ?: Calibration()
    val spacing = LedTheme.spacing
    var nickname by rememberSaveable { mutableStateOf("") }
    var icon by rememberSaveable { mutableStateOf(SceneIcon.STAR) }
    var confirmForget by remember { mutableStateOf(false) }
    LaunchedEffect(device?.address) {
        device?.let {
            nickname = it.nickname.orEmpty()
            icon = it.iconKey
        }
    }

    SubPage(device?.displayName ?: stringResource(R.string.title_device_detail), onBack) {
        Text(stringResource(R.string.device_address, address), style = MaterialTheme.typography.bodyLarge)
        Text(connectionText(connections[address]), color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        if (!active) {
            OutlinedButton(onClick = { vm.setTarget(TargetRef.Device(address)) }) { Text(stringResource(R.string.device_connect_this)) }
        }

        DriverSection(address, device?.name, device?.driver, vm)

        Section(stringResource(R.string.device_label)) {
            OutlinedTextField(
                value = nickname,
                onValueChange = { nickname = it.take(30) },
                label = { Text(stringResource(R.string.device_nickname)) },
                placeholder = { Text(device?.name ?: address) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                SceneIcon.entries.forEach { i ->
                    FilledIconToggleButton(checked = icon == i, onCheckedChange = { icon = i }) {
                        Icon(i.vector, contentDescription = stringResource(i.labelRes))
                    }
                }
            }
            Button(onClick = { vm.setLabel(address, nickname, icon) }) { Text(stringResource(R.string.action_save)) }
        }

        Section(stringResource(R.string.device_identify)) {
            Text(stringResource(R.string.device_identify_text), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                OutlinedButton(onClick = { vm.blink(address) }, enabled = active) { Text(stringResource(R.string.device_blink)) }
                OutlinedButton(onClick = { vm.syncClock(address) }, enabled = active) { Text(stringResource(R.string.device_sync_clock)) }
            }
            Text(
                stringResource(R.string.device_sync_clock_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Section(stringResource(R.string.calibration_title)) {
            Text(stringResource(R.string.calibration_text), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { vm.setTarget(TargetRef.Device(address)); vm.setRgb(Rgb(255, 255, 255)) }, enabled = active) {
                Text(stringResource(R.string.calibration_show_white))
            }
            @Composable
            fun factor(label: Int, value: Float, set: (Float) -> Calibration) {
                LabeledSlider(
                    label = stringResource(R.string.calibration_factor, stringResource(label), (value * 100).roundToInt()),
                    value = value,
                    onValueChange = { vm.setCalibration(address, set((it * 20).roundToInt() / 20f)) },
                    valueRange = Calibration.MIN_FACTOR..1f,
                    steps = 9,
                )
            }
            factor(R.string.color_red, cal.r) { cal.copy(r = it) }
            factor(R.string.color_green, cal.g) { cal.copy(g = it) }
            factor(R.string.color_blue, cal.b) { cal.copy(b = it) }

            Label(stringResource(R.string.calibration_order))
            Text(
                stringResource(R.string.calibration_order_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                ChannelOrder.entries.forEach { o ->
                    FilterChip(selected = cal.order == o, onClick = { vm.setCalibration(address, cal.copy(order = o)) }, label = { Text(o.name) })
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = cal.gamma, role = Role.Switch) { vm.setCalibration(address, cal.copy(gamma = it)) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.calibration_gamma), Modifier.weight(1f))
                Switch(checked = cal.gamma, onCheckedChange = null)
            }
            TextButton(onClick = { vm.setCalibration(address, Calibration()) }, enabled = !cal.isNeutral) {
                Text(stringResource(R.string.calibration_reset))
            }
        }

        OutlinedButton(onClick = { confirmForget = true }) { Text(stringResource(R.string.device_forget)) }
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text(stringResource(R.string.device_forget_title)) },
            text = { Text(stringResource(R.string.device_forget_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmForget = false
                    vm.forget(address)
                    onBack()
                }) { Text(stringResource(R.string.device_forget)) }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** Type de contrôleur : automatique (pilote détecté) ou choisi à la main, et ce qu'il sait faire. */
@Composable
private fun DriverSection(address: String, name: String?, manualId: String?, vm: LedViewModel) {
    Section(stringResource(R.string.driver_title)) {
        val detected = fr.ledlibre.protocol.drivers.Drivers.detect(name) ?: fr.ledlibre.protocol.drivers.Drivers.default
        val manual = manualId?.let { fr.ledlibre.protocol.drivers.Drivers.byId(it) }
        val options = listOf<Pair<String?, String>>(null to stringResource(R.string.driver_auto, driverLabel(detected))) +
            fr.ledlibre.protocol.drivers.Drivers.all.map { it.id to driverLabel(it) }
        fr.ledlibre.ui.settings.RadioGroup(options, manual?.id) { vm.setDriver(address, it) }
        val caps = (manual ?: detected).capabilities
        Text(
            stringResource(
                R.string.driver_capabilities,
                stringResource(
                    when (caps.effectFamilies.size) {
                        0 -> R.string.driver_effects_none
                        1 -> R.string.driver_effects_a
                        else -> R.string.driver_effects_ab
                    }
                ),
                stringResource(if (caps.controllerSchedules) R.string.driver_schedules_yes else R.string.driver_schedules_no),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if ((manual ?: detected).maturity == fr.ledlibre.protocol.drivers.DriverMaturity.UNTESTED) {
            Text(
                stringResource(R.string.driver_untested),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            stringResource(R.string.driver_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
