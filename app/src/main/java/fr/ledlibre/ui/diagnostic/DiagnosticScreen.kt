package fr.ledlibre.ui.diagnostic

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fr.ledlibre.R
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.screens.PlaceholderPage

@Composable
fun DiagnosticScreen(@Suppress("UNUSED_PARAMETER") vm: LedViewModel, onBack: () -> Unit) {
    PlaceholderPage(stringResource(R.string.settings_diagnostic), onBack)
}
