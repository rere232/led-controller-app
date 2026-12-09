package fr.ledlibre.ui.effects

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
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
import fr.ledlibre.ui.components.LabeledSlider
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
    val silent by vm.musicSilent.collectAsStateWithLifecycle()
    val error by vm.musicError.collectAsStateWithLifecycle()
    var source by rememberSaveable { mutableStateOf(MusicSource.MIC) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val askNotifications = rememberNotificationPermissionRequest()
    val spacing = LedTheme.spacing
    val m = s.musicSettings

    // Son du téléphone, Android 10+ : Android demande l'autorisation de capture (fenêtre de partage).
    var captureRefused by rememberSaveable { mutableStateOf(false) }
    val captureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        captureRefused = res.resultCode != android.app.Activity.RESULT_OK || data == null
        if (!captureRefused && data != null) fr.ledlibre.service.LedService.startOutputCapture(ctx, res.resultCode, data)
    }
    fun launch() {
        if (source == MusicSource.OUTPUT && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mpm = ctx.getSystemService(android.media.projection.MediaProjectionManager::class.java)
            captureLauncher.launch(mpm.createScreenCaptureIntent())
        } else {
            vm.startMusic(source)
        }
    }
    // Les deux sources passent par RECORD_AUDIO : demandée ici, à l'activation, jamais avant.
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) launch()
    }
    fun start() {
        askNotifications()
        captureRefused = false
        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) launch() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    ScreenSyncSection(vm)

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
        if (failed) {
            Text(stringResource(R.string.music_failed), color = MaterialTheme.colorScheme.error)
            // Détail technique, pour comprendre une panne sur un téléphone précis.
            error?.let { Text(stringResource(R.string.music_error_detail, it), style = MaterialTheme.typography.bodySmall) }
        }
        if (captureRefused) Text(stringResource(R.string.music_capture_refused), color = MaterialTheme.colorScheme.error)
        if (silent && s.music != null) {
            Text(
                stringResource(if (s.music == MusicSource.OUTPUT) R.string.music_silent_output else R.string.music_silent_mic),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }

    Section(stringResource(R.string.music_settings)) {
        LabeledSlider(
            label = stringResource(R.string.music_sensitivity, (m.sensitivity * 100).roundToInt()),
            value = m.sensitivity,
            onValueChange = { vm.setMusicSettings(m.copy(sensitivity = it)) },
            valueRange = MusicSettings.MIN_SENSITIVITY..MusicSettings.MAX_SENSITIVITY,
        )
        LabeledSlider(
            label = stringResource(R.string.music_smoothing, (m.smoothing * 100).roundToInt()),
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

/** « Suivre l'écran » : le ruban prend la couleur dominante de ce qui est affiché (vidéo, jeu…). */
@Composable
private fun ScreenSyncSection(vm: LedViewModel) {
    val ctx = LocalContext.current
    val s by vm.state.collectAsStateWithLifecycle()
    val failed by vm.screenFailed.collectAsStateWithLifecycle()
    val error by vm.screenError.collectAsStateWithLifecycle()
    var refused by rememberSaveable { mutableStateOf(false) }
    val askNotifications = rememberNotificationPermissionRequest()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        refused = res.resultCode != android.app.Activity.RESULT_OK || data == null
        if (!refused && data != null) fr.ledlibre.service.LedService.startScreenCapture(ctx, res.resultCode, data)
    }
    Section(stringResource(R.string.screen_sync_title)) {
        Text(stringResource(R.string.screen_sync_text), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(LedTheme.spacing.item), verticalAlignment = Alignment.CenterVertically) {
            if (!s.screenSync) {
                Button(onClick = {
                    askNotifications()
                    refused = false
                    val mpm = ctx.getSystemService(android.media.projection.MediaProjectionManager::class.java)
                    runCatching { launcher.launch(mpm.createScreenCaptureIntent()) }
                }) { Text(stringResource(R.string.screen_sync_start)) }
            } else {
                OutlinedButton(onClick = vm::stopAppEffect) { Text(stringResource(R.string.screen_sync_stop)) }
                ColorDot(s.rgb().toColor(), size = 32)
            }
        }
        if (refused) Text(stringResource(R.string.music_capture_refused), color = MaterialTheme.colorScheme.error)
        if (failed) {
            Text(stringResource(R.string.screen_sync_failed), color = MaterialTheme.colorScheme.error)
            error?.let { Text(stringResource(R.string.music_error_detail, it), style = MaterialTheme.typography.bodySmall) }
        }
        Text(
            stringResource(R.string.screen_sync_privacy),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
