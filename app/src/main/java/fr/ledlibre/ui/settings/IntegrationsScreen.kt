package fr.ledlibre.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.ledlibre.R
import fr.ledlibre.schedule.TargetRef
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.planning.PlanningViewModel

/** Réglages > Intégrations : cible de la tuile et des widgets, intents publics (désactivés par défaut). */
@Composable
fun IntegrationsScreen(vm: LedViewModel, onBack: () -> Unit, planning: PlanningViewModel = viewModel()) {
    val automation by planning.automation.collectAsStateWithLifecycle()
    val known by vm.knownDevices.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)

    SubPage(stringResource(R.string.settings_integrations), onBack) {
        Section(stringResource(R.string.integrations_default_target)) {
            Text(stringResource(R.string.integrations_default_target_text), style = MaterialTheme.typography.bodySmall)
            val targets = buildList {
                add(TargetRef.Current as TargetRef to stringResource(R.string.target_current))
                known.forEach { add(TargetRef.Device(it.address) to it.displayName) }
                groups.forEach { add(TargetRef.Group(it.id) to stringResource(R.string.target_group, it.name)) }
            }
            RadioGroup(targets, automation.defaultTarget) { t -> planning.updateAutomation { it.copy(defaultTarget = t) } }
        }

        Section(stringResource(R.string.integrations_external)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = automation.allowExternalApps, role = Role.Switch) { v ->
                        planning.updateAutomation { it.copy(allowExternalApps = v) }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.integrations_allow), Modifier.weight(1f))
                Switch(checked = automation.allowExternalApps, onCheckedChange = null)
            }
            Text(stringResource(R.string.integrations_external_text), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.intent_doc_power), style = mono)
            Text(stringResource(R.string.intent_doc_color), style = mono)
            Text(stringResource(R.string.intent_doc_scene), style = mono)
        }
    }
}
