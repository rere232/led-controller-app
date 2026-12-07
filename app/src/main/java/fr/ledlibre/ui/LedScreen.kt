package fr.ledlibre.ui

import fr.ledlibre.R
import fr.ledlibre.ui.theme.SliderThumb
import fr.ledlibre.ui.theme.SliderThumbOutline
import fr.ledlibre.effects.AppEffect

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import fr.ledlibre.ble.LinkMessage
import fr.ledlibre.ble.LinkStatus


import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun LedScreen(vm: LedViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val devices by vm.devices.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val preview = Color.hsv(s.hue * 360f, s.sat, s.bri.coerceAtLeast(0.15f))
    val connected = status == LinkStatus.CONNECTED

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // ----- En-tête / connexion -----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(preview))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                Text(
                    when (status) {
                        LinkStatus.IDLE -> stringResource(R.string.status_idle)
                        LinkStatus.SCANNING -> stringResource(R.string.status_scanning)
                        LinkStatus.CONNECTING -> stringResource(R.string.status_connecting)
                        LinkStatus.CONNECTED -> stringResource(R.string.status_connected)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
        }

        message?.let { Text(messageText(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

        if (!connected && devices.isNotEmpty()) {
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

        // ----- Alimentation -----
        Section(stringResource(R.string.section_power)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { vm.power(true) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.power_on)) }
                FilledTonalButton(onClick = { vm.power(false) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.power_off)) }
            }
        }

        // ----- Couleur -----
        Section(stringResource(R.string.section_color)) {
            Label(stringResource(R.string.label_hue))
            GradientSlider(
                value = s.hue,
                onChange = vm::updateHue,
                colors = (0..6).map { Color.hsv(it * 60f, 1f, 1f) },
            )
            Label(stringResource(R.string.label_saturation))
            GradientSlider(
                value = s.sat,
                onChange = vm::updateSat,
                colors = listOf(Color.White, Color.hsv(s.hue * 360f, 1f, 1f)),
            )
            Label(stringResource(R.string.label_brightness))
            GradientSlider(
                value = s.bri,
                onChange = vm::updateBri,
                colors = listOf(Color.Black, Color.hsv(s.hue * 360f, s.sat, 1f)),
            )
            Label(stringResource(R.string.label_favorites))
            val addLabel = stringResource(R.string.favorite_add)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                s.favorites.forEachIndexed { i, f ->
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.hsv(f.hue * 360f, f.sat, 1f))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .combinedClickable(
                                onClick = { vm.applyFavorite(f) },
                                onLongClick = { vm.removeFavorite(i) },
                            )
                    )
                }
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable(onClickLabel = addLabel) { vm.addFavorite() }
                        .semantics { contentDescription = addLabel },
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(R.string.favorite_add_symbol), style = MaterialTheme.typography.titleLarge) }
            }
        }

        // ----- Effets -----
        Section(stringResource(R.string.section_effects)) {
            Label(stringResource(R.string.label_speed, s.speed))
            Slider(
                value = s.speed.toFloat(),
                onValueChange = { vm.updateSpeed(it.roundToInt()) },
                valueRange = 1f..10f,
                steps = 8,
            )

            Label(stringResource(R.string.label_app_effects))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppEffect.entries.forEach { e ->
                    FilterChip(
                        selected = s.appEffect == e,
                        onClick = { if (s.appEffect == e) vm.stopAppEffect() else vm.startAppEffect(e) },
                        label = { Text(stringResource(e.labelRes)) },
                    )
                }
            }

            Label(stringResource(R.string.label_hw_effects))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                stringArrayResource(R.array.hw_effects).forEachIndexed { id, name ->
                    FilterChip(
                        selected = s.hwEffect == id,
                        onClick = { vm.setHardwareEffect(id) },
                        label = { Text(name) },
                    )
                }
            }
        }

        Text(
            stringResource(R.string.footer, stringResource(R.string.protocol_url)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Slider avec fond en dégradé (0..1). */
@Composable
private fun GradientSlider(value: Float, onChange: (Float) -> Unit, colors: List<Color>) {
    val cb by rememberUpdatedState(onChange)
    Box(
        Modifier
            .fillMaxWidth()
            .height(34.dp)
            .pointerInput(Unit) {
                val r = size.height / 2f
                fun toValue(x: Float) = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
                detectTapGestures { cb(toValue(it.x)) }
            }
            .pointerInput(Unit) {
                val r = size.height / 2f
                fun toValue(x: Float) = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    cb(toValue(change.position.x))
                }
            }
            .drawBehind {
                val r = size.height / 2f
                drawRoundRect(Brush.horizontalGradient(colors), cornerRadius = CornerRadius(r, r))
                val center = Offset(r + value * (size.width - 2 * r), r)
                drawCircle(SliderThumb, radius = r * 0.78f, center = center)
                drawCircle(SliderThumbOutline, radius = r * 0.78f, center = center, style = Stroke(2.dp.toPx()))
            }
    )
}

private val AppEffect.labelRes: Int
    @StringRes get() = when (this) {
        AppEffect.RAINBOW -> R.string.app_effect_rainbow
        AppEffect.FAVORITES -> R.string.app_effect_favorites
        AppEffect.CANDLE -> R.string.app_effect_candle
        AppEffect.BREATHE -> R.string.app_effect_breathe
    }

@Composable
private fun messageText(m: LinkMessage): String = when (m) {
    LinkMessage.BluetoothOff -> stringResource(R.string.msg_bluetooth_off)
    is LinkMessage.ScanFailed -> stringResource(R.string.msg_scan_failed, m.code)
    LinkMessage.NoDeviceFound -> stringResource(R.string.msg_no_device_found)
    LinkMessage.Disconnected -> stringResource(R.string.msg_disconnected)
    is LinkMessage.ConnectionLost -> stringResource(R.string.msg_connection_lost, m.code)
    LinkMessage.NotABjLed -> stringResource(R.string.msg_not_bj_led)
}
