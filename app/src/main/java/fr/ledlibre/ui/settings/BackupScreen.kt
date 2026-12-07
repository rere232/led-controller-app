package fr.ledlibre.ui.settings

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.ledlibre.LedLibreApp
import fr.ledlibre.R
import fr.ledlibre.data.Backup
import fr.ledlibre.data.BackupCodec
import fr.ledlibre.data.BackupScene
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Résultat affiché sous les boutons. */
sealed interface BackupMessage {
    data class Exported(val favorites: Int, val scenes: Int) : BackupMessage
    data class Imported(val favorites: Int, val scenes: Int) : BackupMessage
    data object NotABackup : BackupMessage
    data object TooNew : BackupMessage
    data object IoError : BackupMessage
}

class BackupViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as LedLibreApp).container

    private val _message = MutableStateFlow<BackupMessage?>(null)
    val message: StateFlow<BackupMessage?> = _message

    /** Sauvegarde lue, en attente de confirmation de l'utilisateur. */
    private val _pending = MutableStateFlow<Backup?>(null)
    val pending: StateFlow<Backup?> = _pending

    fun export(uri: Uri) = viewModelScope.launch {
        val backup = Backup(
            favorites = container.controller.state.value.favorites,
            scenes = container.scenes.all().map(BackupScene::from),
        )
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use {
                    it.write(BackupCodec.encode(backup).toByteArray())
                }
            }.isSuccess
        }
        _message.value = if (ok) BackupMessage.Exported(backup.favorites.size, backup.scenes.size) else BackupMessage.IoError
    }

    fun read(uri: Uri) = viewModelScope.launch {
        val text = withContext(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
            }.getOrNull()
        }
        if (text == null) {
            _message.value = BackupMessage.IoError
            return@launch
        }
        when (val r = BackupCodec.decode(text)) {
            is BackupCodec.Result.Ok -> _pending.value = r.backup
            BackupCodec.Result.NotABackup -> _message.value = BackupMessage.NotABackup
            is BackupCodec.Result.TooNew -> _message.value = BackupMessage.TooNew
        }
    }

    fun confirmImport() = viewModelScope.launch {
        val b = _pending.value ?: return@launch
        _pending.value = null
        container.controller.replaceFavorites(b.favorites)
        container.scenes.replaceAll(b.scenes.map(BackupScene::toScene))
        _message.value = BackupMessage.Imported(b.favorites.size, b.scenes.size)
    }

    fun cancelImport() {
        _pending.value = null
    }
}

/** Réglages > Sauvegarde : export et import des favoris et des scènes (fichier choisi par l'utilisateur). */
@Composable
fun BackupScreen(onBack: () -> Unit, vm: BackupViewModel = viewModel()) {
    val message by vm.message.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Backup.MIME)) { uri ->
        uri?.let(vm::export)
    }
    // Certains gestionnaires de fichiers ne connaissent pas le type JSON : on accepte aussi le texte.
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::read)
    }

    SubPage(stringResource(R.string.settings_backup), onBack) {
        Section(stringResource(R.string.backup_export_title)) {
            Text(stringResource(R.string.backup_export_text), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { exportLauncher.launch(Backup.FILE_NAME) }) { Text(stringResource(R.string.backup_export)) }
        }
        Section(stringResource(R.string.backup_import_title)) {
            Text(stringResource(R.string.backup_import_text), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { importLauncher.launch(arrayOf(Backup.MIME, "text/plain", "application/octet-stream")) }) {
                Text(stringResource(R.string.backup_import))
            }
        }
        message?.let { m ->
            Text(
                backupMessageText(m),
                color = if (m is BackupMessage.Exported || m is BackupMessage.Imported) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error,
            )
        }
        Text(
            stringResource(R.string.backup_privacy),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    pending?.let { b ->
        AlertDialog(
            onDismissRequest = vm::cancelImport,
            title = { Text(stringResource(R.string.backup_confirm_title)) },
            text = { Text(counts(b.favorites.size, b.scenes.size) + "\n" + stringResource(R.string.backup_confirm_text)) },
            confirmButton = { TextButton(onClick = { vm.confirmImport() }) { Text(stringResource(R.string.backup_confirm)) } },
            dismissButton = { TextButton(onClick = vm::cancelImport) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun counts(favorites: Int, scenes: Int) = stringResource(
    R.string.backup_counts,
    pluralStringResource(R.plurals.favorites_count, favorites, favorites),
    pluralStringResource(R.plurals.scenes_count, scenes, scenes),
)

@Composable
private fun backupMessageText(m: BackupMessage): String = when (m) {
    is BackupMessage.Exported -> stringResource(R.string.backup_exported, counts(m.favorites, m.scenes))
    is BackupMessage.Imported -> stringResource(R.string.backup_imported, counts(m.favorites, m.scenes))
    BackupMessage.NotABackup -> stringResource(R.string.backup_not_a_backup)
    BackupMessage.TooNew -> stringResource(R.string.backup_too_new)
    BackupMessage.IoError -> stringResource(R.string.backup_io_error)
}
