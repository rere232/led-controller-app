package fr.ledlibre.ui.effects

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ledlibre.R
import fr.ledlibre.music.MusicPalette
import fr.ledlibre.music.MusicSettings
import fr.ledlibre.music.MusicSource
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.ColorDot
import fr.ledlibre.ui.components.Label
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.toColor
import fr.ledlibre.ui.settings.RadioGroup
import fr.ledlibre.ui.settings.rememberNotificationPermissionRequest
import fr.ledlibre.ui.theme.LedTheme
import kotlin.math.roundToInt

/** Effets > Musique : le ruban suit le son, analysé sur le téléphone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MusicTab(vm: LedViewModel) {
    val ctx = LocalContext.current
    val s by vm.state.collectAsStateWithLifecycle()
    val level by vm.musicLevel.collectAsStateWithLifecycle()
    val failed by vm.musicFailed.collectAsStateWithLifecycle()
    var source by rememberSaveable { mutableStateOf(MusicSource.MIC) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val askNotifications = rememberNotificationPermissionRequest()
    val spacing = LedTheme.spacing
    val m = s.musicSettings

    // Les deux sources passent par RECORD_AUDIO : demandée ici, à l'activation, jamais avant.
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) vm.startMusic(source)
    }
    fun start() {
        askNotifications()
        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) vm.startMusic(source) else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    Section(stringResource(R.string.music_source)) {
        RadioGroup(
            listOf(
                MusicSource.MIC to stringResource(R.string.music_source_mic),
                MusicSource.OUTPUT to stringResource(R.string.music_source_output),
            ),
            source,
        ) { source = it }
        Text(
            stringResource(R.string.music_builtin_mic_unknown),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.item), verticalAlignment = Alignment.CenterVertically) {
            if (s.music == null) {
                Button(onClick = ::start) { Text(stringResource(R.string.music_start)) }
            } else {
                OutlinedButton(onClick = vm::stopAppEffect) { Text(stringResource(R.string.music_stop)) }
                ColorDot(s.rgb().toColor(), size = 32)
            }
        }
        if (s.music != null) {
            LinearProgressIndicator(progress = { level }, modifier = Modifier.fillMaxWidth())
        }
        if (denied) Text(stringResource(R.string.music_permission_denied), color = MaterialTheme.colorScheme.error)
        if (failed) Text(stringResource(R.string.music_failed), color = MaterialTheme.colorScheme.error)
    }

    Section(stringResource(R.string.music_settings)) {
        Label(stringResource(R.string.music_sensitivity, (m.sensitivity * 100).roundToInt()))
        Slider(
            value = m.sensitivity,
            onValueChange = { vm.setMusicSettings(m.copy(sensitivity = it)) },
            valueRange = MusicSettings.MIN_SENSITIVITY..MusicSettings.MAX_SENSITIVITY,
        )
        Label(stringResource(R.string.music_smoothing, (m.smoothing * 100).roundToInt()))
        Slider(
            value = m.smoothing,
            onValueChange = { vm.setMusicSettings(m.copy(smoothing = it)) },
            valueRange = 0f..MusicSettings.MAX_SMOOTHING,
        )
        Label(stringResource(R.string.music_palette))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
            listOf(
                MusicPalette.RAINBOW to R.string.music_palette_rainbow,
                MusicPalette.WARM to R.string.music_palette_warm,
                MusicPalette.COOL to R.string.music_palette_cool,
            ).forEach { (p, label) ->
                FilterChip(selected = m.palette == p, onClick = { vm.setMusicSettings(m.copy(palette = p)) }, label = { Text(stringResource(label)) })
            }
        }
    }

    Text(
        stringResource(R.string.music_privacy),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
