package fr.ledlibre.ui.color

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ledlibre.R
import fr.ledlibre.ui.components.LabeledSlider
import fr.ledlibre.data.Favorite
import fr.ledlibre.protocol.ColorInput
import fr.ledlibre.protocol.Rgb
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.ColorDot
import fr.ledlibre.ui.components.ColorWheel
import fr.ledlibre.ui.components.GradientSlider
import fr.ledlibre.ui.components.Label
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.theme.LedTheme
import kotlin.math.roundToInt

private val ROW_HEIGHT = 56.dp

/** Couleur avancée : Roue · RVB · Hex · Blanc, puis gestion des favoris. */
@Composable
fun AdvancedColorScreen(vm: LedViewModel, onBack: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val rgb = s.rgb()
    val hex = ColorInput.formatHex(rgb)

    SubPage(stringResource(R.string.title_advanced_color), onBack) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LedTheme.spacing.item)) {
            ColorDot(Color(rgb.r, rgb.g, rgb.b), size = 48)
            Text(hex, style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace))
        }
        TabRow(selectedTabIndex = tab) {
            listOf(R.string.color_tab_wheel, R.string.color_tab_rgb, R.string.color_tab_hex, R.string.color_tab_white)
                .forEachIndexed { i, res -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(res)) }) }
        }
        when (tab) {
            0 -> WheelTab(vm, s.hue, s.sat, s.bri, hex)
            1 -> RgbTab(vm, rgb)
            2 -> HexTab(vm, hex)
            else -> WhiteTab(vm)
        }
        FavoritesEditor(vm, s.favorites)
    }
}

@Composable
private fun WheelTab(vm: LedViewModel, hue: Float, sat: Float, bri: Float, hex: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        ColorWheel(hue, sat, vm::setHueSat, label = stringResource(R.string.color_wheel), stateLabel = hex)
    }
    val briLabel = stringResource(R.string.label_brightness)
    Label(briLabel)
    GradientSlider(bri, vm::updateBri, listOf(Color.Black, Color.hsv(hue * 360f % 360f, sat, 1f)), briLabel)
}

@Composable
private fun RgbTab(vm: LedViewModel, rgb: Rgb) {
    @Composable
    fun channel(@androidx.annotation.StringRes label: Int, value: Int, set: (Int) -> Rgb) {
        LabeledSlider(
            label = stringResource(R.string.color_channel_value, stringResource(label), value),
            value = value.toFloat(),
            onValueChange = { vm.setRgb(set(it.roundToInt())) },
            valueRange = 0f..255f,
        )
    }
    channel(R.string.color_red, rgb.r) { rgb.copy(r = it) }
    channel(R.string.color_green, rgb.g) { rgb.copy(g = it) }
    channel(R.string.color_blue, rgb.b) { rgb.copy(b = it) }
}

@Composable
private fun HexTab(vm: LedViewModel, current: String) {
    var text by rememberSaveable { mutableStateOf(current) }
    val parsed = remember(text) { ColorInput.parseHex(text) }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(7) },
        label = { Text(stringResource(R.string.color_hex_label)) },
        isError = parsed == null,
        supportingText = { if (parsed == null) Text(stringResource(R.string.color_hex_invalid)) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            keyboardType = KeyboardType.Ascii,
            autoCorrectEnabled = false,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = { parsed?.let(vm::setRgb) }, enabled = parsed != null) { Text(stringResource(R.string.color_apply)) }
}

@Composable
private fun WhiteTab(vm: LedViewModel) {
    var kelvin by rememberSaveable { mutableIntStateOf(4000) }
    Label(stringResource(R.string.color_kelvin_value, kelvin))
    val warm = ColorInput.kelvinToRgb(ColorInput.MIN_KELVIN)
    val cold = ColorInput.kelvinToRgb(ColorInput.MAX_KELVIN)
    Box(
        Modifier
            .fillMaxWidth()
            .height(12.dp)
            .background(Brush.horizontalGradient(listOf(Color(warm.r, warm.g, warm.b), Color(cold.r, cold.g, cold.b))), MaterialTheme.shapes.small)
    )
    val kelvinLabel = stringResource(R.string.color_kelvin_value, kelvin)
    Slider(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = kelvinLabel },
        value = kelvin.toFloat(),
        onValueChange = {
            kelvin = (it / 100).roundToInt() * 100
            vm.setKelvin(kelvin)
        },
        valueRange = ColorInput.MIN_KELVIN.toFloat()..ColorInput.MAX_KELVIN.toFloat(),
    )
    Row(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.color_kelvin_warm), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.color_kelvin_cold), style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * Favoris : appui long sur la poignée puis glisser pour réordonner. TalkBack propose
 * « Monter » et « Descendre » à la place du glisser.
 */
@Composable
private fun FavoritesEditor(vm: LedViewModel, favorites: List<Favorite>) {
    var naming by remember { mutableStateOf<Int?>(null) } // -1 = nouveau favori
    var dragged by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { ROW_HEIGHT.toPx() }

    Section(stringResource(R.string.favorites_title)) {
        OutlinedButton(onClick = { naming = -1 }) { Text(stringResource(R.string.favorite_add)) }
        if (favorites.isNotEmpty()) Label(stringResource(R.string.favorites_reorder_hint))
        Column {
            favorites.forEachIndexed { i, f ->
                val name = f.name ?: stringResource(R.string.favorite_unnamed, i + 1)
                val moveUp = stringResource(R.string.action_move_up)
                val moveDown = stringResource(R.string.action_move_down)
                Card(
                    Modifier
                        .fillMaxWidth()
                        .height(ROW_HEIGHT)
                        .padding(vertical = 2.dp)
                        .zIndex(if (dragged == i) 1f else 0f)
                        .graphicsLayer { translationY = if (dragged == i) dragOffset else 0f }
                        .then(if (dragged == i) Modifier.shadow(6.dp) else Modifier)
                        .semantics {
                            customActions = buildList {
                                if (i > 0) add(CustomAccessibilityAction(moveUp) { vm.moveFavorite(i, i - 1); true })
                                if (i < favorites.lastIndex) add(CustomAccessibilityAction(moveDown) { vm.moveFavorite(i, i + 1); true })
                            }
                        },
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Menu,
                            contentDescription = stringResource(R.string.favorite_drag_handle),
                            modifier = Modifier
                                .size(40.dp)
                                .padding(8.dp)
                                .pointerInput(i, favorites.size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { dragged = i; dragOffset = 0f },
                                        onDrag = { change, amount -> change.consume(); dragOffset += amount.y },
                                        onDragEnd = {
                                            val target = (i + (dragOffset / rowPx).roundToInt()).coerceIn(0, favorites.lastIndex)
                                            vm.moveFavorite(i, target)
                                            dragged = null
                                            dragOffset = 0f
                                        },
                                        onDragCancel = { dragged = null; dragOffset = 0f },
                                    )
                                },
                        )
                        Box(
                            Modifier
                                .size(48.dp)
                                .clickable(onClickLabel = stringResource(R.string.favorite)) { vm.applyFavorite(f) },
                            contentAlignment = Alignment.Center,
                        ) { ColorDot(Color.hsv(f.hue * 360f % 360f, f.sat, 1f), size = 32, label = f.name) }
                        Text(name, Modifier.weight(1f).padding(horizontal = 12.dp).clickable { vm.applyFavorite(f) })
                        IconButton(onClick = { naming = i }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.favorite_rename))
                        }
                        IconButton(onClick = { vm.removeFavorite(i) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.favorite_delete))
                        }
                    }
                }
            }
        }
    }

    naming?.let { index ->
        NameDialog(
            title = stringResource(if (index == -1) R.string.favorite_add else R.string.favorite_rename),
            initial = favorites.getOrNull(index)?.name.orEmpty(),
            onDismiss = { naming = null },
            onConfirm = { name ->
                if (index == -1) vm.addFavorite(name) else vm.renameFavorite(index, name)
                naming = null
            },
        )
    }
}

/** Saisie d'un nom (vide = sans nom). */
@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(40) },
                label = { Text(stringResource(R.string.label_name_optional)) },
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
