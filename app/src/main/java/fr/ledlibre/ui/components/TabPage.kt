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
                    ColorDot(
                        Color.hsv(s.hue * 360f, s.sat, s.bri.coerceAtLeast(0.15f)),
                        size = 36,
                        modifier = Modifier.padding(start = 12.dp).semantics { contentDescription = colorLabel },
                    )
                },
                title = {
                    Column {
                        Text(title)
                        Text(
                            stringResource(status.labelRes()),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (status == LinkStatus.CONNECTED) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
