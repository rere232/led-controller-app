package fr.ledlibre.ui.effects

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.ledlibre.LedLibreApp
import fr.ledlibre.R
import fr.ledlibre.ui.components.LabeledSlider
import fr.ledlibre.data.EffectCodec
import fr.ledlibre.data.SavedEffect
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.effects.BuiltInSteps
import fr.ledlibre.effects.HardwarePreview
import fr.ledlibre.protocol.EffectFamily
import fr.ledlibre.service.HwEffect
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.ComingSoon
import fr.ledlibre.ui.components.EffectPreview
import fr.ledlibre.ui.components.Label
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.TabPage
import fr.ledlibre.ui.components.hwEffectNames
import fr.ledlibre.ui.components.labelRes
import fr.ledlibre.ui.settings.rememberNotificationPermissionRequest
import fr.ledlibre.ui.theme.LedTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Effets maison enregistrés, import et partage de fichiers. */
class EffectsViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as LedLibreApp).container.effects

    val effects: StateFlow<List<SavedEffect>> =
        repo.effects.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Résultat du dernier import / partage (true = réussi), affiché sous la liste. */
    private val _fileResult = MutableStateFlow<Boolean?>(null)
    val fileResult: StateFlow<Boolean?> = _fileResult

    fun import(uri: Uri) = viewModelScope.launch {
        val text = withContext(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
            }.getOrNull()
        }
        val effect = text?.let(EffectCodec::decode)
        if (effect != null) repo.save(0, effect)
        _fileResult.value = effect != null
    }

    fun export(id: Long, uri: Uri) = viewModelScope.launch {
        val e = repo.get(id)?.effect ?: return@launch
        _fileResult.value = withContext(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use {
                    it.write(EffectCodec.encode(e).toByteArray())
                }
            }.isSuccess
        }
    }
}

/** Onglet Effets : sous-onglets Contrôleur, Maison et Musique. */
@Composable
fun EffectsScreen(
    vm: LedViewModel,
    onDevices: () -> Unit,
    onSettings: () -> Unit,
    onCreateEffect: () -> Unit,
    onEditEffect: (Long) -> Unit,
    music: @Composable () -> Unit = { ComingSoon() },
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(R.string.effects_tab_controller, R.string.effects_tab_app, R.string.effects_tab_music)
    TabPage(stringResource(R.string.tab_effects), vm, onDevices, onSettings) {
        TabRow(selectedTabIndex = tab) {
            tabs.forEachIndexed { i, res ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(res)) })
            }
        }
        when (tab) {
            0 -> ControllerEffects(vm)
            1 -> AppEffects(vm, onCreateEffect, onEditEffect)
            else -> music()
        }
    }
}

@Composable
private fun SpeedSlider(vm: LedViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    LabeledSlider(
        label = stringResource(R.string.label_speed, s.speed),
        value = s.speed.toFloat(),
        onValueChange = { vm.updateSpeed(it.roundToInt()) },
        valueRange = 1f..10f,
        steps = 8,
    )
}

/** Grille des 32 effets du contrôleur, avec un aperçu simulé de chacun. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControllerEffects(vm: LedViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val spacing = LedTheme.spacing
    SpeedSlider(vm)
    Text(
        stringResource(R.string.hw_brightness_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // Seulement les familles que la cible sait jouer (le BJ_LED classique n'a que la famille A).
    val drivers by vm.drivers.collectAsStateWithLifecycle()
    val families = remember(s.target, drivers) { vm.targetCapabilities().effectFamilies }
    families.forEach { family ->
        Section(stringResource(if (family == EffectFamily.A) R.string.hw_family_a else R.string.hw_family_b)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                hwEffectNames(family).forEachIndexed { id, name ->
                    val selected = s.hwEffect == HwEffect(family, id)
                    val preview = remember(family, id, s.speed) { HardwarePreview.of(family, id, s.speed) }
                    Card(
                        Modifier
                            .width(96.dp)
                            .semantics {
                                this.selected = selected
                                role = Role.Button
                            }
                            .clickable { vm.setHardwareEffect(family, id) },
                        border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        EffectPreview(preview, Modifier.fillMaxWidth().height(36.dp))
                        Text(
                            name,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth().padding(4.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppEffects(
    vm: LedViewModel,
    onCreateEffect: () -> Unit,
    onEditEffect: (Long) -> Unit,
    effectsVm: EffectsViewModel = viewModel(),
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val saved by effectsVm.effects.collectAsStateWithLifecycle()
    val fileResult by effectsVm.fileResult.collectAsStateWithLifecycle()
    val askNotifications = rememberNotificationPermissionRequest()
    val spacing = LedTheme.spacing
    var sharing by remember { mutableStateOf<SavedEffect?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(effectsVm::import)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val e = sharing
        if (uri != null && e != null) effectsVm.export(e.id, uri)
        sharing = null
    }

    Section(stringResource(R.string.label_app_effects_bg)) {
        SpeedSlider(vm)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
            AppEffect.entries.forEach { e ->
                FilterChip(
                    selected = s.appEffect == e,
                    onClick = {
                        if (s.appEffect == e) {
                            vm.stopAppEffect()
                        } else {
                            askNotifications()
                            vm.startAppEffect(e)
                        }
                    },
                    label = { Text(stringResource(e.labelRes)) },
                )
            }
        }
        LabeledSlider(
            label = stringResource(R.string.sun_duration, s.sunMinutes),
            value = s.sunMinutes.toFloat(),
            onValueChange = { vm.setSunMinutes((it / 5).roundToInt() * 5) },
            valueRange = BuiltInSteps.MIN_SUN_MINUTES.toFloat()..BuiltInSteps.MAX_SUN_MINUTES.toFloat(),
            steps = 10,
        )
    }

    Section(stringResource(R.string.my_effects)) {
        if (saved.isEmpty()) {
            Text(stringResource(R.string.my_effects_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column {
            saved.forEach { e ->
                val running = s.customEffect?.id == e.id
                ListItem(
                    leadingContent = { EffectPreview(e.effect, Modifier.size(32.dp), CircleShape) },
                    headlineContent = { Text(e.effect.name) },
                    supportingContent = {
                        val steps = pluralStringResource(R.plurals.effect_steps, e.effect.steps.size, e.effect.steps.size)
                        Text(stringResource(if (e.effect.loop) R.string.effect_steps_loop else R.string.effect_steps_once, steps))
                    },
                    trailingContent = {
                        Row {
                            IconButton(onClick = {
                                if (running) {
                                    vm.stopAppEffect()
                                } else {
                                    askNotifications()
                                    vm.startCustomEffect(e.id, e.effect)
                                }
                            }) {
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = stringResource(if (running) R.string.action_stop_effect else R.string.effect_play),
                                    tint = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onEditEffect(e.id) }) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.effect_edit))
                            }
                            IconButton(onClick = {
                                sharing = e
                                exportLauncher.launch("${e.effect.name}.json")
                            }) {
                                Icon(Icons.Default.Share, contentDescription = stringResource(R.string.effect_share))
                            }
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.small), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onCreateEffect) { Text(stringResource(R.string.action_create_effect)) }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                Text(stringResource(R.string.effect_import))
            }
        }
        fileResult?.let {
            Text(
                stringResource(if (it) R.string.effect_file_ok else R.string.effect_file_error),
                color = if (it) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }
    }
}
