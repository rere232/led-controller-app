package fr.ledlibre.ui.scenes

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.ledlibre.LedLibreApp
import fr.ledlibre.R
import fr.ledlibre.data.Look
import fr.ledlibre.data.Scene
import fr.ledlibre.data.SceneIcon
import fr.ledlibre.data.SceneState
import fr.ledlibre.protocol.ColorInput
import fr.ledlibre.protocol.ColorMath
import fr.ledlibre.service.HwEffect
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.ColorDot
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.components.TabPage
import fr.ledlibre.ui.components.hwEffectName
import fr.ledlibre.ui.components.labelRes
import fr.ledlibre.ui.theme.LedTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class SceneEditorViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as LedLibreApp).container

    suspend fun load(id: Long): Scene? = container.scenes.get(id)

    fun currentState(): SceneState = container.controller.state.value.toSceneState()

    fun save(scene: Scene, done: () -> Unit) = viewModelScope.launch {
        container.scenes.save(scene)
        done()
    }

    fun delete(id: Long, done: () -> Unit) = viewModelScope.launch {
        container.scenes.delete(id)
        done()
    }
}

val SceneIcon.vector: ImageVector
    get() = when (this) {
        SceneIcon.STAR -> Icons.Default.Star
        SceneIcon.HOME -> Icons.Default.Home
        SceneIcon.FAVORITE -> Icons.Default.Favorite
        SceneIcon.PLAY -> Icons.Default.PlayArrow
        SceneIcon.PERSON -> Icons.Default.Person
        SceneIcon.FACE -> Icons.Default.Face
        SceneIcon.THUMB_UP -> Icons.Default.ThumbUp
        SceneIcon.NOTIFICATIONS -> Icons.Default.Notifications
    }

val SceneIcon.labelRes: Int
    @StringRes get() = when (this) {
        SceneIcon.STAR -> R.string.scene_icon_star
        SceneIcon.HOME -> R.string.scene_icon_home
        SceneIcon.FAVORITE -> R.string.scene_icon_favorite
        SceneIcon.PLAY -> R.string.scene_icon_play
        SceneIcon.PERSON -> R.string.scene_icon_person
        SceneIcon.FACE -> R.string.scene_icon_face
        SceneIcon.THUMB_UP -> R.string.scene_icon_thumb_up
        SceneIcon.NOTIFICATIONS -> R.string.scene_icon_notifications
    }

/** Couleur représentative d'une scène (pastille), null pour un effet. */
fun SceneState.previewColor(): Color? {
    if (!power) return Color.Black
    val look = look as? Look.Color ?: return null
    val c = ColorMath.hsvToRgb(look.hue, look.sat, bri.coerceAtLeast(0.15f))
    return Color(c.r, c.g, c.b)
}

/** Description courte : « #FF8000 · 70 % », « Fondu rouge · vitesse 5 », « Éteint ». */
@Composable
fun SceneState.summary(): String {
    if (!power) return stringResource(R.string.scene_off)
    return when (val l = look) {
        is Look.Color -> stringResource(
            R.string.scene_summary_color,
            ColorInput.formatHex(ColorMath.hsvToRgb(l.hue, l.sat, 1f)),
            (bri * 100).roundToInt(),
        )
        is Look.Hardware -> stringResource(R.string.scene_summary_effect, hwEffectName(HwEffect(l.family, l.id)), speed)
        is Look.App -> stringResource(R.string.scene_summary_effect, stringResource(l.effect.labelRes), speed)
    }
}

/** Carte de scène : tap = appliquer, appui long = modifier. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SceneCard(scene: Scene, onApply: () -> Unit, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    val editLabel = stringResource(R.string.scene_edit)
    val applyLabel = stringResource(R.string.scene_apply)
    Card(
        modifier.combinedClickable(onClickLabel = applyLabel, onClick = onApply, onLongClickLabel = editLabel, onLongClick = onEdit),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(LedTheme.spacing.item), verticalArrangement = Arrangement.spacedBy(LedTheme.spacing.small)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(scene.icon.vector, contentDescription = null)
                Text(
                    scene.name,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f).padding(horizontal = LedTheme.spacing.small),
                    maxLines = 1,
                )
                scene.state.previewColor()?.let { ColorDot(it, size = 20) }
            }
            Text(scene.state.summary(), style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScenesScreen(
    vm: LedViewModel,
    onDevices: () -> Unit,
    onSettings: () -> Unit,
    onCreate: () -> Unit,
    onEdit: (Long) -> Unit,
) {
    val scenes by vm.scenes.collectAsStateWithLifecycle()
    TabPage(stringResource(R.string.tab_scenes), vm, onDevices, onSettings) {
        Button(onClick = onCreate) { Text(stringResource(R.string.scene_create_from_current)) }
        if (scenes.isEmpty()) {
            Text(stringResource(R.string.scenes_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(
                stringResource(R.string.scenes_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(LedTheme.spacing.item),
            verticalArrangement = Arrangement.spacedBy(LedTheme.spacing.item),
        ) {
            scenes.forEach { s ->
                SceneCard(s, onApply = { vm.applyScene(s) }, onEdit = { onEdit(s.id) }, modifier = Modifier.width(160.dp))
            }
        }
    }
}

/** Éditeur de scène. [id] = 0 : nouvelle scène, créée depuis l'état actuel du ruban. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SceneEditorScreen(id: Long, vm: LedViewModel, onBack: () -> Unit, editor: SceneEditorViewModel = viewModel()) {
    var name by rememberSaveable { mutableStateOf("") }
    var icon by rememberSaveable { mutableStateOf(SceneIcon.STAR) }
    var pinned by rememberSaveable { mutableStateOf(false) }
    var state by rememberSaveable(stateSaver = SceneStateSaver) { mutableStateOf(editor.currentState()) }
    var loaded by rememberSaveable { mutableStateOf(id == 0L) }

    LaunchedEffect(id) {
        if (!loaded) {
            editor.load(id)?.let {
                name = it.name
                icon = it.icon
                pinned = it.pinned
                state = it.state
            }
            loaded = true
        }
    }

    val title = stringResource(if (id == 0L) R.string.scene_new else R.string.title_scene_editor)
    SubPage(title, onBack) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(40) },
            label = { Text(stringResource(R.string.scene_name)) },
            singleLine = true,
            isError = name.isBlank(),
            modifier = Modifier.fillMaxWidth(),
        )

        Section(stringResource(R.string.scene_state)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                state.previewColor()?.let { ColorDot(it, size = 32) }
                Text(state.summary(), Modifier.padding(start = LedTheme.spacing.item))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(LedTheme.spacing.small)) {
                OutlinedButton(onClick = { state = editor.currentState() }) { Text(stringResource(R.string.scene_recapture)) }
                TextButton(onClick = { vm.applyScene(Scene(name = name, state = state)) }) {
                    Text(stringResource(R.string.scene_try))
                }
            }
        }

        Section(stringResource(R.string.scene_icon)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(LedTheme.spacing.small)) {
                SceneIcon.entries.forEach { i ->
                    FilledIconToggleButton(checked = icon == i, onCheckedChange = { icon = i }) {
                        Icon(i.vector, contentDescription = stringResource(i.labelRes))
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = pinned, role = Role.Switch, onValueChange = { pinned = it }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.scene_pin), Modifier.weight(1f))
            Switch(checked = pinned, onCheckedChange = null)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(LedTheme.spacing.item)) {
            Button(
                onClick = { editor.save(Scene(id = id, name = name.trim(), icon = icon, pinned = pinned, state = state), onBack) },
                enabled = name.isNotBlank() && loaded,
            ) { Text(stringResource(R.string.action_save)) }
            if (id != 0L) {
                OutlinedButton(onClick = { editor.delete(id, onBack) }) { Text(stringResource(R.string.action_delete)) }
            }
        }
    }
}

/** Garde l'état édité d'une scène à la rotation (en JSON). */
private val sceneJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

val SceneStateSaver = androidx.compose.runtime.saveable.Saver<SceneState, String>(
    save = { sceneJson.encodeToString(SceneState.serializer(), it) },
    restore = { sceneJson.decodeFromString(SceneState.serializer(), it) },
)
