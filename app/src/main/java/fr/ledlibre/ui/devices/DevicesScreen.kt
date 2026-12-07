package fr.ledlibre.ui.devices

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ledlibre.R
import fr.ledlibre.ble.LinkStatus
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.ComingSoon
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.components.labelRes
import fr.ledlibre.ui.components.messageText
import fr.ledlibre.ui.theme.LedTheme

/** Appareils : scan et connexion (repris de la v1). Les groupes arrivent au lot 4. */
@Composable
fun DevicesScreen(vm: LedViewModel, onBack: () -> Unit, onDetail: (String) -> Unit) {
    val status by vm.status.collectAsStateWithLifecycle()
    val devices by vm.devices.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val address by vm.currentAddress.collectAsStateWithLifecycle()
    val spacing = LedTheme.spacing

    SubPage(stringResource(R.string.title_devices), onBack) {
        Section(stringResource(status.labelRes())) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.item), verticalAlignment = Alignment.CenterVertically) {
                when (status) {
                    LinkStatus.CONNECTED -> OutlinedButton(onClick = vm::disconnect) {
                        Text(stringResource(R.string.action_disconnect))
                    }
                    LinkStatus.SCANNING -> OutlinedButton(onClick = vm::stopScan) {
                        Text(stringResource(R.string.action_stop_scan))
                    }
                    LinkStatus.CONNECTING -> CircularProgressIndicator(Modifier.size(28.dp))
                    LinkStatus.IDLE -> Button(onClick = vm::startScan) { Text(stringResource(R.string.action_scan)) }
                }
                val a = address
                if (status == LinkStatus.CONNECTED && a != null) {
                    TextButton(onClick = { onDetail(a) }) { Text(stringResource(R.string.action_details)) }
                }
            }
            message?.let {
                Text(messageText(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }

        if (status != LinkStatus.CONNECTED && devices.isNotEmpty()) {
            Card {
                devices.forEach { d ->
                    ListItem(
                        headlineContent = { Text(d.name ?: stringResource(R.string.device_unnamed)) },
                        supportingContent = { Text(stringResource(R.string.device_details, d.address, d.rssi)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { vm.connect(d.address) },
                    )
                }
            }
        }
    }
}

/** Détail d'un ruban : surnom, calibration, horloge… arrivent aux lots 2 et 4. */
@Composable
fun DeviceDetailScreen(address: String, onBack: () -> Unit) {
    SubPage(stringResource(R.string.title_device_detail), onBack) {
        Text(stringResource(R.string.device_address, address), style = MaterialTheme.typography.bodyLarge)
        ComingSoon()
    }
}
