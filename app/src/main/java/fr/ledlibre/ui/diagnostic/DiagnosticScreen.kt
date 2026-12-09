package fr.ledlibre.ui.diagnostic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ledlibre.R
import fr.ledlibre.ble.GattProperty
import fr.ledlibre.ble.LinkStatus
import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.EffectFamily
import fr.ledlibre.protocol.Hex
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.Label
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.components.labelRes
import fr.ledlibre.ui.theme.LedTheme
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private const val RSSI_REFRESH_MS = 2_000L

/**
 * Outil de vérification sur le vrai ruban : journal des trames, RSSI, UUID découverts,
 * et envoi d'une trame hex libre (pour tester les commandes encore mal connues).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticScreen(vm: LedViewModel, onBack: () -> Unit) {
    val status by vm.status.collectAsStateWithLifecycle()
    val address by vm.currentAddress.collectAsStateWithLifecycle()
    val rssi by vm.rssi.collectAsStateWithLifecycle()
    val services by vm.services.collectAsStateWithLifecycle()
    val log by vm.sentLog.collectAsStateWithLifecycle()
    val connected = status == LinkStatus.CONNECTED
    val spacing = LedTheme.spacing
    val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)

    // RSSI rafraîchi tant que l'écran est ouvert et le ruban connecté.
    LaunchedEffect(connected) {
        while (connected) {
            vm.readRssi()
            delay(RSSI_REFRESH_MS)
        }
    }

    SubPage(stringResource(R.string.settings_diagnostic), onBack) {
        Section(stringResource(R.string.diagnostic_connection)) {
            Text(stringResource(status.labelRes()))
            address?.let { Text(stringResource(R.string.device_address, it)) }
            val r = rssi
            Text(if (r != null) stringResource(R.string.diagnostic_rssi, r) else stringResource(R.string.diagnostic_rssi_unknown))
        }

        Section(stringResource(R.string.diagnostic_send_title)) {
            var input by rememberSaveable { mutableStateOf("") }
            val parsed = remember(input) { Hex.parse(input) }
            val error = when (parsed) {
                Hex.Result.InvalidCharacter -> stringResource(R.string.hex_invalid_character)
                Hex.Result.OddLength -> stringResource(R.string.hex_odd_length)
                Hex.Result.TooLong -> pluralStringResource(R.plurals.hex_too_long, Hex.MAX_FRAME_BYTES, Hex.MAX_FRAME_BYTES)
                else -> null
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.diagnostic_hex_label)) },
                placeholder = { Text(Hex.format(BjProtocol.power(true)), style = mono) },
                textStyle = mono,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            // Raccourcis : les trames connues, pour vérifier que l'envoi fonctionne.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                AssistChip(onClick = { input = Hex.format(BjProtocol.power(true)) }, label = { Text(stringResource(R.string.power_on)) })
                AssistChip(onClick = { input = Hex.format(BjProtocol.power(false)) }, label = { Text(stringResource(R.string.power_off)) })
                // Secours : blanc à pleine luminosité (rallume un ruban resté « noir »).
                AssistChip(
                    onClick = { input = Hex.format(BjProtocol.color(0xFF, 0xFF, 0xFF)) },
                    label = { Text(stringResource(R.string.diagnostic_white_rescue)) },
                )
                AssistChip(
                    onClick = { input = Hex.format(BjProtocol.powerOnWithColor(255, 0, 0)) },
                    label = { Text(stringResource(R.string.diagnostic_on_with_color)) },
                )
                AssistChip(
                    onClick = { input = Hex.format(BjProtocol.effect(EffectFamily.B, 0, 5)) },
                    label = { Text(stringResource(R.string.diagnostic_effect_b)) },
                )
            }
            Button(
                onClick = { (parsed as? Hex.Result.Ok)?.let { vm.sendRaw(it.bytes) } },
                enabled = connected && parsed is Hex.Result.Ok,
            ) { Text(stringResource(R.string.diagnostic_send)) }
            if (!connected) {
                Text(
                    stringResource(R.string.diagnostic_needs_connection),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Section(stringResource(R.string.diagnostic_services)) {
            if (services.isEmpty()) {
                Text(stringResource(R.string.diagnostic_no_services), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val propLabels = GattProperty.entries.associateWith { propertyLabel(it) }
            services.forEach { s ->
                Column {
                    Text(s.uuid, style = mono)
                    s.characteristics.forEach { c ->
                        Text(
                            stringResource(
                                R.string.diagnostic_characteristic,
                                c.uuid,
                                c.properties.joinToString(" · ") { p -> propLabels.getValue(p) },
                            ),
                            style = mono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        CrashSection()

        Section(pluralStringResource(R.plurals.diagnostic_frame_count, log.size, log.size)) {
            val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
            // Heure au format de la langue de l'app : 24 h en français.
            val formatter = remember(locale) {
                DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale).withZone(ZoneId.systemDefault())
            }
            if (log.isNotEmpty()) {
                TextButton(onClick = vm::clearLog) { Text(stringResource(R.string.diagnostic_clear_log)) }
            }
            log.asReversed().forEach { f ->
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                    Text(formatter.format(Instant.ofEpochMilli(f.timeMillis)), style = mono, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        if (f.incoming) stringResource(R.string.diagnostic_frame_received, f.hex) else f.hex,
                        style = mono,
                        color = when {
                            f.incoming -> MaterialTheme.colorScheme.tertiary
                            f.written -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.error
                        }
                    )
                }
            }
            if (log.any { !it.written }) Label(stringResource(R.string.diagnostic_write_refused))
        }
    }
}

@Composable
private fun propertyLabel(p: GattProperty): String = stringResource(
    when (p) {
        GattProperty.READ -> R.string.gatt_read
        GattProperty.WRITE -> R.string.gatt_write
        GattProperty.WRITE_NO_RESPONSE -> R.string.gatt_write_no_response
        GattProperty.NOTIFY -> R.string.gatt_notify
        GattProperty.INDICATE -> R.string.gatt_indicate
    }
)
