package fr.ledlibre.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ledlibre.R
import fr.ledlibre.ble.LinkStatus
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.schedule.TargetRef
import androidx.compose.foundation.clickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * Page racine d'un onglet. L'en-tête montre la couleur actuelle et l'état de la connexion,
 * et ouvre Appareils et Réglages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabPage(
    title: String,
    vm: LedViewModel,
    onDevices: () -> Unit,
    onSettings: () -> Unit,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val colorLabel = stringResource(R.string.current_color)
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    val dot = Color.hsv(s.hue * 360f, s.sat, s.bri.coerceAtLeast(0.15f))
                    ColorDot(
                        dot,
                        size = 36,
                        modifier = Modifier.padding(start = 12.dp),
                        label = stringResource(R.string.current_color_named, colorLabel, colorDescription(dot)),
                    )
                },
                title = {
                    TargetSelector(title, vm, status)
                },
                actions = {
                    IconButton(onClick = onDevices) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = stringResource(R.string.title_devices))
                    }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.title_settings))
                    }
                },
            )
        },
    ) { padding -> PageColumn(padding, scroll, content) }
}

fun LinkStatus.labelRes(): Int = when (this) {
    LinkStatus.IDLE -> R.string.status_idle
    LinkStatus.SCANNING -> R.string.status_scanning
    LinkStatus.CONNECTING -> R.string.status_connecting
    LinkStatus.CONNECTED -> R.string.status_connected
}

/**
 * Titre de l'onglet + cible des commandes (ruban ou groupe) et son état.
 * Un tap ouvre la liste des cibles : elle s'applique à tous les onglets.
 */
@Composable
private fun TargetSelector(title: String, vm: LedViewModel, status: LinkStatus) {
    val s by vm.state.collectAsStateWithLifecycle()
    val known by vm.knownDevices.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val current by vm.currentAddress.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    fun deviceName(a: String?) = known.firstOrNull { it.address == a }?.displayName ?: a
    val targetLabel = when (val t = s.target) {
        TargetRef.Current -> deviceName(current)
        is TargetRef.Device -> deviceName(t.address)
        is TargetRef.Group -> groups.firstOrNull { it.id == t.id }?.name
    }
    val chooseLabel = stringResource(R.string.target_choose)
    Column(Modifier.clickable(onClickLabel = chooseLabel) { open = true }) {
        Text(title)
        Text(
            if (targetLabel != null) stringResource(R.string.target_status, targetLabel, stringResource(status.labelRes()))
            else stringResource(status.labelRes()),
            style = MaterialTheme.typography.bodySmall,
            color = if (status == LinkStatus.CONNECTED) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            known.forEach { d ->
                DropdownMenuItem(
                    text = { Text(d.displayName) },
                    onClick = { open = false; vm.setTarget(TargetRef.Device(d.address)) },
                )
            }
            if (groups.isNotEmpty()) HorizontalDivider()
            groups.forEach { g ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.target_group, g.name)) },
                    onClick = { open = false; vm.setTarget(TargetRef.Group(g.id)) },
                )
            }
            if (known.isEmpty() && groups.isEmpty()) {
                DropdownMenuItem(text = { Text(stringResource(R.string.devices_none)) }, onClick = { open = false }, enabled = false)
            }
        }
    }
}
