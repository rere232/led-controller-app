package fr.ledlibre.ui.settings

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Card
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.ledlibre.LedLibreApp
import fr.ledlibre.R
import fr.ledlibre.data.AppearanceSettings
import fr.ledlibre.ui.components.SubPage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppearanceViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as LedLibreApp).container.appearance

    val settings: StateFlow<AppearanceSettings> =
        repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppearanceSettings())

    fun update(transform: (AppearanceSettings) -> AppearanceSettings) {
        viewModelScope.launch { repo.update(transform) }
    }
}

/** Entrée de réglages : un titre, un tap ouvre la sous-page. */
@Composable
fun SettingsItem(title: String, onClick: () -> Unit, supporting: String? = null) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = supporting?.let { { Text(it) } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onAppearance: () -> Unit,
    onLanguage: () -> Unit,
    onBehavior: () -> Unit,
    onIntegrations: () -> Unit,
    onBackup: () -> Unit,
    onDiagnostic: () -> Unit,
    onAbout: () -> Unit,
    onReplayIntro: () -> Unit = {}
) {
    SubPage(stringResource(R.string.title_settings), onBack) {
        Card {
            SettingsItem(stringResource(R.string.settings_appearance), onAppearance)
            SettingsItem(stringResource(R.string.settings_language), onLanguage)
            SettingsItem(stringResource(R.string.settings_behavior), onBehavior)
            SettingsItem(stringResource(R.string.settings_integrations), onIntegrations)
            SettingsItem(stringResource(R.string.settings_backup), onBackup)
            SettingsItem(stringResource(R.string.settings_diagnostic), onDiagnostic)
            SettingsItem(stringResource(R.string.settings_about), onAbout)
            SettingsItem(stringResource(R.string.settings_replay_intro), onReplayIntro)
        }
    }
}

/** Liste à choix unique accessible (rôle radio, un seul tap sur toute la ligne). */
@Composable
fun <T> RadioGroup(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column(Modifier.selectableGroup()) {
        options.forEach { (value, label) ->
            ListItem(
                headlineContent = { Text(label) },
                leadingContent = { RadioButton(selected = value == selected, onClick = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.selectable(
                    selected = value == selected,
                    role = Role.RadioButton,
                    onClick = { onSelect(value) },
                ),
            )
        }
    }
}

@Composable
fun LanguageScreen(onBack: () -> Unit) {
    var current by remember { mutableStateOf(AppLanguages.current()) }
    val options = listOf<Pair<String?, String>>(null to stringResource(R.string.language_system)) +
        AppLanguages.SUPPORTED.map { it to AppLanguages.nativeName(it) }
    SubPage(stringResource(R.string.settings_language), onBack) {
        Card {
            RadioGroup(options, current) {
                current = it
                AppLanguages.set(it)
            }
        }
        Text(
            stringResource(R.string.language_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    SubPage(stringResource(R.string.settings_about), onBack) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.about_version, version))
        Text(stringResource(R.string.about_privacy))
        Text(stringResource(R.string.about_license))
        Text(stringResource(R.string.about_source, stringResource(R.string.source_url)))
        Text(stringResource(R.string.about_protocol, stringResource(R.string.protocol_url)))
    }
}
