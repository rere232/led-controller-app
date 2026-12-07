package fr.ledlibre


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
    val status by vm.ble.status.collectAsStateWithLifecycle()
    val devices by vm.ble.devices.collectAsStateWithLifecycle()
    val message by vm.ble.message.collectAsStateWithLifecycle()
    val preview = Color.hsv(vm.hue * 360f, vm.sat, vm.bri.coerceAtLeast(0.15f))
    val connected = status == LedBle.Status.CONNECTED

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
                Text("LED Libre", style = MaterialTheme.typography.titleLarge)
                Text(
                    when (status) {
                        LedBle.Status.IDLE -> "Non connecté"
                        LedBle.Status.SCANNING -> "Recherche…"
                        LedBle.Status.CONNECTING -> "Connexion…"
                        LedBle.Status.CONNECTED -> "Connecté"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (connected) Color(0xFF7CFF6B) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when (status) {
                LedBle.Status.CONNECTED -> OutlinedButton(onClick = vm::disconnect) { Text("Déconnecter") }
                LedBle.Status.SCANNING -> OutlinedButton(onClick = vm.ble::stopScan) { Text("Stop") }
                LedBle.Status.CONNECTING -> CircularProgressIndicator(Modifier.size(28.dp))
                LedBle.Status.IDLE -> Button(onClick = vm.ble::startScan) { Text("Scanner") }
            }
        }

        message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

        if (!connected && devices.isNotEmpty()) {
            Card {
                devices.forEach { d ->
                    ListItem(
                        headlineContent = { Text(d.name ?: "Sans nom") },
                        supportingContent = { Text("${d.address}  ·  ${d.rssi} dBm") },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { vm.connect(d.address) },
                    )
                }
            }
        }

        // ----- Alimentation -----
        Section("Alimentation") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { vm.power(true) }, modifier = Modifier.weight(1f)) { Text("ON") }
                FilledTonalButton(onClick = { vm.power(false) }, modifier = Modifier.weight(1f)) { Text("OFF") }
            }
        }

        // ----- Couleur -----
        Section("Couleur") {
            Label("Teinte")
            GradientSlider(
                value = vm.hue,
                onChange = vm::updateHue,
                colors = (0..6).map { Color.hsv(it * 60f, 1f, 1f) },
            )
            Label("Saturation")
            GradientSlider(
                value = vm.sat,
                onChange = vm::updateSat,
                colors = listOf(Color.White, Color.hsv(vm.hue * 360f, 1f, 1f)),
            )
            Label("Luminosité")
            GradientSlider(
                value = vm.bri,
                onChange = vm::updateBri,
                colors = listOf(Color.Black, Color.hsv(vm.hue * 360f, vm.sat, 1f)),
            )
            Label("Favoris (appui long pour supprimer)")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                vm.favorites.forEachIndexed { i, f ->
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.hsv(f.first * 360f, f.second, 1f))
                            .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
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
                        .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                        .clickable { vm.addFavorite() },
                    contentAlignment = Alignment.Center,
                ) { Text("+", style = MaterialTheme.typography.titleLarge) }
            }
        }

        // ----- Effets -----
        Section("Effets") {
            Label("Vitesse : ${vm.speed}/10")
            Slider(
                value = vm.speed.toFloat(),
                onValueChange = { vm.updateSpeed(it.roundToInt()) },
                valueRange = 1f..10f,
                steps = 8,
            )

            Label("Effets de l'app (garder l'app ouverte, luminosité réglable)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppEffect.entries.forEach { e ->
                    FilterChip(
                        selected = vm.appEffect == e,
                        onClick = { if (vm.appEffect == e) vm.stopAppEffect() else vm.startAppEffect(e) },
                        label = { Text(e.label) },
                    )
                }
            }

            Label("Effets du contrôleur (tournent même app fermée)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                stringArrayResource(R.array.hw_effects).forEachIndexed { id, name ->
                    FilterChip(
                        selected = vm.hwEffect == id,
                        onClick = { vm.setHardwareEffect(id) },
                        label = { Text(name) },
                    )
                }
            }
        }

        Text(
            "Aucun accès internet · protocole : github.com/8none1/bj_led",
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
                drawCircle(Color.White, radius = r * 0.78f, center = center)
                drawCircle(Color.Black.copy(alpha = 0.45f), radius = r * 0.78f, center = center, style = Stroke(2.dp.toPx()))
            }
    )
}
