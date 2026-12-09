package fr.ledlibre.ui.devices

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ledlibre.R
import fr.ledlibre.ble.ConnectionPhase
import fr.ledlibre.ble.ConnectionState
import fr.ledlibre.ble.LinkStatus
import fr.ledlibre.data.LedGroup
import fr.ledlibre.schedule.TargetRef
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.components.messageText
import fr.ledlibre.ui.theme.LedTheme
import kotlinx.coroutines.delay

/** Statut lisible d'une connexion : « Connecté », « Reconnexion dans 5 s »… */
@Composable
fun connectionText(state: ConnectionState?): String {
    if (state == null) return stringResource(R.string.status_idle)
    return when (state.phase) {
        ConnectionPhase.CONNECTED -> stringResource(R.string.status_connected)
        ConnectionPhase.CONNECTING -> stringResource(R.string.status_connecting)
        ConnectionPhase.RECONNECTING -> {
            val at = state.retryAt
            var now by remember { mutableStateOf(System.currentTimeMillis()) }
            androidx.compose.runtime.LaunchedEffect(at) {
                while (at != null && now < at) {
                    delay(1_000)
                    now = System.currentTimeMillis()
                }
            }
            val seconds = at?.let { ((it - now) / 1000).coerceAtLeast(0) }
            if (seconds != null && seconds > 0) stringResource(R.string.status_reconnecting_in, seconds.toInt())
            else stringResource(R.string.status_reconnecting)
        }
    }
}

/** Appareils et groupes : rubans mémorisés (statut de chacun), scan, groupes. */
@Composable
fun DevicesScreen(vm: LedViewModel, onBack: () -> Unit, onDetail: (String) -> Unit) {
    val status by vm.status.collectAsStateWithLifecycle()
    val found by vm.devices.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val known by vm.knownDevices.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val connections by vm.connections.collectAsStateWithLifecycle()
    val s by vm.state.collectAsStateWithLifecycle()
    val current by vm.currentAddress.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<LedGroup?>(null) }
    val spacing = LedTheme.spacing

    SubPage(stringResource(R.string.title_devices), onBack) {
        fr.ledlibre.ui.components.BluetoothOffCard(onTurnedOn = vm::autoConnect)
        message?.let {
            Text(messageText(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }

        Section(stringResource(R.string.devices_known)) {
            if (known.isEmpty()) Text(stringResource(R.string.devices_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column {
                known.forEach { d ->
                    val selected = s.target == TargetRef.Device(d.address) ||
                        (s.target == TargetRef.Current && current == d.address)
                    ListItem(
                        leadingContent = { RadioButton(selected = selected, onClick = null) },
                        headlineContent = { Text(d.displayName) },
                        supportingContent = { Text(connectionText(connections[d.address])) },
                        trailingContent = {
                            IconButton(onClick = { onDetail(d.address) }) {
                                Icon(Icons.Default.Info, contentDescription = stringResource(R.string.action_details))
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable(role = Role.RadioButton) { vm.setTarget(TargetRef.Device(d.address)) },
                    )
                }
            }
        }

        Section(stringResource(R.string.devices_groups)) {
            Text(
                stringResource(R.string.devices_groups_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column {
                groups.forEach { g ->
                    val connected = g.members.count { connections[it]?.phase == ConnectionPhase.CONNECTED }
                    ListItem(
                        leadingContent = { RadioButton(selected = s.target == TargetRef.Group(g.id), onClick = null) },
                        headlineContent = { Text(g.name) },
                        supportingContent = {
                            Text(androidx.compose.ui.res.pluralStringResource(R.plurals.group_connected_count, connected, connected, g.members.size))
                        },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { editing = g }) {
                                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.group_edit))
                                }
                                IconButton(onClick = { vm.deleteGroup(g.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.group_delete))
                                }
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable(role = Role.RadioButton) { vm.setTarget(TargetRef.Group(g.id)) },
                    )
                }
            }
            OutlinedButton(onClick = { editing = LedGroup(name = "", members = emptySet()) }, enabled = known.size >= 2) {
                Text(stringResource(R.string.group_create))
            }
        }

        Section(stringResource(R.string.devices_scan)) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.item), verticalAlignment = Alignment.CenterVertically) {
                if (status == LinkStatus.SCANNING) {
                    OutlinedButton(onClick = vm::stopScan) { Text(stringResource(R.string.action_stop_scan)) }
                    CircularProgressIndicator(Modifier.size(24.dp))
                } else {
                    Button(onClick = vm::startScan) { Text(stringResource(R.string.action_scan)) }
                }
            }
            val knownAddresses = known.map { it.address }.toSet()
            Card {
                found.forEach { d ->
                    ListItem(
                        headlineContent = { Text(d.name ?: stringResource(R.string.device_unnamed)) },
                        supportingContent = {
                            Text(
                                if (d.address in knownAddresses) stringResource(R.string.device_details_known, d.address, d.rssi)
                                else stringResource(R.string.device_details, d.address, d.rssi)
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { vm.connect(d.address) },
                    )
                }
            }
        }
    }

    editing?.let { g ->
        GroupDialog(
            group = g,
            devices = known.map { it.address to it.displayName },
            onDismiss = { editing = null },
            onSave = {
                vm.saveGroup(it)
                editing = null
            },
        )
    }
}

@Composable
private fun GroupDialog(
    group: LedGroup,
    devices: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSave: (LedGroup) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(group.name) }
    var members by remember { mutableStateOf(group.members) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (group.id == 0L) R.string.group_create else R.string.group_edit)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(30) },
                    label = { Text(stringResource(R.string.scene_name)) },
                    singleLine = true,
                )
                devices.forEach { (address, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(value = address in members, role = Role.Checkbox) {
                                members = if (it) members + address else members - address
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = address in members, onCheckedChange = null)
                        Text(label)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(group.copy(name = name.trim(), members = members)) }, enabled = name.isNotBlank() && members.isNotEmpty()) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
