package fr.ledlibre.ui.screens

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fr.ledlibre.R
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.ComingSoon
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.components.TabPage

/*
 * Pages navigables dont le contenu arrive aux lots 2 à 4 (voir le cahier des charges).
 */

@Composable
fun ScenesScreen(vm: LedViewModel, onDevices: () -> Unit, onSettings: () -> Unit, onCreate: () -> Unit) {
    TabPage(stringResource(R.string.tab_scenes), vm, onDevices, onSettings) {
        ComingSoon()
        Button(onClick = onCreate) { Text(stringResource(R.string.action_create_scene)) }
    }
}

@Composable
fun PlanningScreen(vm: LedViewModel, onDevices: () -> Unit, onSettings: () -> Unit, onCreate: () -> Unit) {
    TabPage(stringResource(R.string.tab_planning), vm, onDevices, onSettings) {
        ComingSoon()
        Button(onClick = onCreate) { Text(stringResource(R.string.action_create_schedule)) }
    }
}

/** Page secondaire vide : titre, retour, et le message « arrive dans une prochaine version ». */
@Composable
fun PlaceholderPage(title: String, onBack: () -> Unit) {
    SubPage(title, onBack) { ComingSoon() }
}
