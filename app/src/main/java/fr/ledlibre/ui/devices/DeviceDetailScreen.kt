package fr.ledlibre.ui.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ledlibre.R
import fr.ledlibre.ble.LinkStatus
import fr.ledlibre.protocol.Calibration
import fr.ledlibre.protocol.ChannelOrder
import fr.ledlibre.protocol.Rgb
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.Label
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.theme.LedTheme
import kotlin.math.roundToInt

/**
 * Détail d'un ruban : identification et calibration. La calibration s'applique au ruban
 * connecté ; surnom, icône et horloge arrivent au lot 4.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceDetailScreen(address: String, vm: LedViewModel, onBack: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val current by vm.currentAddress.collectAsStateWithLifecycle()
    val active = status == LinkStatus.CONNECTED && current == address
    val cal = s.calibration
    val spacing = LedTheme.spacing

    SubPage(stringResource(R.string.title_device_detail), onBack) {
        Text(stringResource(R.string.device_address, address), style = MaterialTheme.typography.bodyLarge)
        if (!active) {
            Text(stringResource(R.string.calibration_needs_connection), color = MaterialTheme.colorScheme.error)
        }

        Section(stringResource(R.string.device_identify)) {
            Text(stringResource(R.string.device_identify_text), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = vm::blink, enabled = active) { Text(stringResource(R.string.device_blink)) }
        }

        Section(stringResource(R.string.calibration_title)) {
            Text(stringResource(R.string.calibration_text), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { vm.setRgb(Rgb(255, 255, 255)) }, enabled = active) {
                Text(stringResource(R.string.calibration_show_white))
            }
            @Composable
            fun factor(label: Int, value: Float, set: (Float) -> Calibration) {
                Label(stringResource(R.string.calibration_factor, stringResource(label), (value * 100).roundToInt()))
                Slider(
                    value = value,
                    onValueChange = { vm.setCalibration(set((it * 20).roundToInt() / 20f)) },
                    valueRange = Calibration.MIN_FACTOR..1f,
                    steps = 9,
                    enabled = active,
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
                    FilterChip(
                        selected = cal.order == o,
                        onClick = { vm.setCalibration(cal.copy(order = o)) },
                        label = { Text(o.name) },
                        enabled = active,
                    )
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = cal.gamma, role = Role.Switch, enabled = active) {
                        vm.setCalibration(cal.copy(gamma = it))
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.calibration_gamma), Modifier.weight(1f))
                Switch(checked = cal.gamma, onCheckedChange = null, enabled = active)
            }
            TextButton(onClick = { vm.setCalibration(Calibration()) }, enabled = active && !cal.isNeutral) {
                Text(stringResource(R.string.calibration_reset))
            }
        }
    }
}
