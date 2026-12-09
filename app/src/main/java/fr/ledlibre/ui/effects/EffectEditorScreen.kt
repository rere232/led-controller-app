package fr.ledlibre.ui.effects

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.ledlibre.LedLibreApp
import fr.ledlibre.R
import fr.ledlibre.ui.components.LabeledSlider
import fr.ledlibre.effects.Curve
import fr.ledlibre.effects.EffectStep
import fr.ledlibre.effects.StepEffect
import fr.ledlibre.protocol.ColorInput
import fr.ledlibre.protocol.ColorMath
import fr.ledlibre.protocol.Rgb
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.ColorDot
import fr.ledlibre.ui.components.ColorWheel
import fr.ledlibre.ui.components.EffectPreview
import fr.ledlibre.ui.components.GradientSlider
import fr.ledlibre.ui.components.Label
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.components.toColor
import fr.ledlibre.ui.settings.rememberNotificationPermissionRequest
import fr.ledlibre.ui.theme.LedTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.text.NumberFormat
import kotlin.math.abs

class EffectEditorViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as LedLibreApp).container.effects

    suspend fun load(id: Long): StepEffect? = repo.get(id)?.effect

    fun save(id: Long, effect: StepEffect, done: () -> Unit) = viewModelScope.launch {
        repo.save(id, effect)
        done()
    }

    fun delete(id: Long, done: () -> Unit) = viewModelScope.launch {
        repo.delete(id)
        done()
    }
}

/** Durées proposées par les curseurs : de l'instantané à une heure (pour un lever de soleil maison). */
private val DURATIONS = listOf(
    0L, 100, 200, 300, 500, 750, 1_000, 1_500, 2_000, 3_000, 5_000, 10_000, 20_000, 30_000,
    60_000, 120_000, 300_000, 600_000, 1_200_000, 1_800_000, 3_600_000,
)

private fun nearestIndex(ms: Long) = DURATIONS.indices.minBy { abs(DURATIONS[it] - ms) }

private val json = Json { ignoreUnknownKeys = true }
private val EffectSaver = Saver<StepEffect, String>(
    save = { json.encodeToString(StepEffect.serializer(), it) },
    restore = { json.decodeFromString(StepEffect.serializer(), it) },
)

private val NEW_EFFECT = StepEffect(
    name = "",
    steps = listOf(
        EffectStep(Rgb(255, 0, 0), transitionMs = 1_000, holdMs = 500),
        EffectStep(Rgb(0, 0, 255), transitionMs = 1_000, holdMs = 500),
    ),
)

/** « 0,5 s », « 2 min » : durée lisible, au format de la langue. */
@Composable
private fun durationText(ms: Long): String {
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0]
    return if (ms < 60_000) {
        val nf = NumberFormat.getNumberInstance(locale ?: java.util.Locale.getDefault()).apply { maximumFractionDigits = 1 }
        stringResource(R.string.duration_seconds, nf.format(ms / 1000.0))
    } else {
        stringResource(R.string.duration_minutes, (ms / 60_000).toInt())
    }
}

/** Éditeur d'effet maison. [id] = 0 : nouvel effet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EffectEditorScreen(id: Long, vm: LedViewModel, onBack: () -> Unit, editor: EffectEditorViewModel = viewModel()) {
    var draft by rememberSaveable(stateSaver = EffectSaver) { mutableStateOf(NEW_EFFECT) }
    var loaded by rememberSaveable { mutableStateOf(id == 0L) }
    var editingColor by remember { mutableStateOf<Int?>(null) }
    val s by vm.state.collectAsStateWithLifecycle()
    val askNotifications = rememberNotificationPermissionRequest()
    val spacing = LedTheme.spacing

    LaunchedEffect(id) {
        if (!loaded) {
            editor.load(id)?.let { draft = it }
            loaded = true
        }
    }

    fun setStep(i: Int, f: (EffectStep) -> EffectStep) {
        draft = draft.copy(steps = draft.steps.toMutableList().also { it[i] = f(it[i]) })
    }

    SubPage(stringResource(if (id == 0L) R.string.effect_new else R.string.title_effect_editor), onBack) {
        OutlinedTextField(
            value = draft.name,
            onValueChange = { draft = draft.copy(name = it.take(40)) },
            label = { Text(stringResource(R.string.scene_name)) },
            singleLine = true,
            isError = draft.name.isBlank(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth().toggleable(value = draft.loop, role = Role.Switch) { draft = draft.copy(loop = it) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.effect_loop), Modifier.weight(1f))
            Switch(checked = draft.loop, onCheckedChange = null)
        }

        Section(stringResource(R.string.effect_preview)) {
            EffectPreview(draft, Modifier.fillMaxWidth().height(56.dp), MaterialTheme.shapes.medium)
            Text(
                stringResource(R.string.effect_total_duration, durationText(draft.durationMs)),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                val testing = s.customEffect != null && s.customEffect?.id == id
                OutlinedButton(onClick = {
                    if (testing) {
                        vm.stopAppEffect()
                    } else {
                        askNotifications()
                        vm.startCustomEffect(id, draft.copy(name = draft.name.ifBlank { "…" }))
                    }
                }) { Text(stringResource(if (testing) R.string.action_stop_effect else R.string.effect_try_on_strip)) }
            }
        }

        draft.steps.forEachIndexed { i, step ->
            Section(stringResource(R.string.effect_step, i + 1)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(
                        step.color.toColor(),
                        size = 40,
                        modifier = Modifier.clickable(onClickLabel = stringResource(R.string.effect_step_color)) { editingColor = i },
                    )
                    Text(ColorInput.formatHex(step.color), Modifier.weight(1f).padding(start = spacing.item))
                    IconButton(onClick = {
                        draft = draft.copy(steps = draft.steps.toMutableList().also { l -> l.add(i - 1, l.removeAt(i)) })
                    }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.action_move_up)) }
                    IconButton(onClick = {
                        draft = draft.copy(steps = draft.steps.toMutableList().also { l -> l.add(i + 1, l.removeAt(i)) })
                    }, enabled = i < draft.steps.lastIndex) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.action_move_down)) }
                    IconButton(onClick = {
                        draft = draft.copy(steps = draft.steps.filterIndexed { j, _ -> j != i })
                    }, enabled = draft.steps.size > 1) { Icon(Icons.Default.Delete, stringResource(R.string.effect_step_delete)) }
                }
                LabeledSlider(
                    label = stringResource(R.string.effect_transition, durationText(step.transitionMs)),
                    value = nearestIndex(step.transitionMs).toFloat(),
                    onValueChange = { v -> setStep(i) { it.copy(transitionMs = DURATIONS[v.toInt()]) } },
                    valueRange = 0f..DURATIONS.lastIndex.toFloat(),
                    steps = DURATIONS.size - 2,
                )
                LabeledSlider(
                    label = stringResource(R.string.effect_hold, durationText(step.holdMs)),
                    value = nearestIndex(step.holdMs).toFloat(),
                    onValueChange = { v -> setStep(i) { it.copy(holdMs = DURATIONS[v.toInt()]) } },
                    valueRange = 0f..DURATIONS.lastIndex.toFloat(),
                    steps = DURATIONS.size - 2,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                    listOf(
                        Curve.LINEAR to R.string.curve_linear,
                        Curve.EASE to R.string.curve_ease,
                        Curve.STEP to R.string.curve_step,
                    ).forEach { (c, label) ->
                        FilterChip(selected = step.curve == c, onClick = { setStep(i) { it.copy(curve = c) } }, label = { Text(stringResource(label)) })
                    }
                }
            }
        }
        OutlinedButton(
            onClick = { draft = draft.copy(steps = draft.steps + (draft.steps.lastOrNull() ?: EffectStep(Rgb(255, 255, 255)))) },
            enabled = draft.steps.size < fr.ledlibre.data.EffectCodec.MAX_STEPS,
        ) { Text(stringResource(R.string.effect_add_step)) }

        Row(horizontalArrangement = Arrangement.spacedBy(spacing.item)) {
            Button(
                onClick = { editor.save(id, draft.copy(name = draft.name.trim()), onBack) },
                enabled = loaded && draft.name.isNotBlank() && draft.steps.isNotEmpty(),
            ) { Text(stringResource(R.string.action_save)) }
            if (id != 0L) {
                OutlinedButton(onClick = { editor.delete(id, onBack) }) { Text(stringResource(R.string.action_delete)) }
            }
        }
    }

    editingColor?.let { i ->
        StepColorDialog(
            initial = draft.steps[i].color,
            onDismiss = { editingColor = null },
            onConfirm = { c ->
                setStep(i) { it.copy(color = c) }
                editingColor = null
            },
        )
    }
}

/** Couleur d'une étape : roue + luminosité (une étape peut être éteinte). */
@Composable
private fun StepColorDialog(initial: Rgb, onDismiss: () -> Unit, onConfirm: (Rgb) -> Unit) {
    val start = remember(initial) { ColorInput.rgbToHsv(initial) }
    var hue by remember { mutableStateOf(start.h) }
    var sat by remember { mutableStateOf(start.s) }
    var bri by remember { mutableStateOf(start.v) }
    val rgb = ColorMath.hsvToRgb(hue, sat, bri)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.effect_step_color)) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ColorWheel(hue, sat, { h, s -> hue = h; sat = s }, stringResource(R.string.color_wheel), ColorInput.formatHex(rgb))
                val briLabel = stringResource(R.string.label_brightness)
                Label(briLabel)
                GradientSlider(bri, { bri = it }, listOf(Color.Black, Color.hsv(hue * 360f % 360f, sat, 1f)), briLabel)
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(rgb) }) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
