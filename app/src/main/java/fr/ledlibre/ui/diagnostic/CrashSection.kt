package fr.ledlibre.ui.diagnostic

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import fr.ledlibre.LedLibreApp
import fr.ledlibre.R
import fr.ledlibre.crash.CrashLog
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.theme.LedTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Rapports de plantage gardés sur le téléphone : lisibles ici, partagés seulement si l'utilisateur
 * le demande (feuille de partage d'Android : c'est lui qui choisit l'app et le destinataire).
 */
@Composable
fun CrashSection() {
    val ctx = LocalContext.current
    val log = remember { (ctx.applicationContext as LedLibreApp).crashLog }
    var reports by remember { mutableStateOf(log.list()) }
    var open by remember { mutableStateOf<CrashLog.Report?>(null) }
    val spacing = LedTheme.spacing
    val dateFmt = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()) }
    val shareTitle = stringResource(R.string.crash_share_subject)

    Section(stringResource(R.string.crash_title)) {
        if (reports.isEmpty()) {
            Text(stringResource(R.string.crash_none), style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            stringResource(R.string.crash_privacy),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        reports.forEach { r ->
            Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
                Text(dateFmt.format(Instant.ofEpochMilli(r.timeMillis)), style = MaterialTheme.typography.titleSmall)
                Text(r.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                    TextButton(onClick = { open = if (open == r) null else r }) {
                        Text(stringResource(if (open == r) R.string.crash_hide else R.string.crash_show))
                    }
                    TextButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_SUBJECT, shareTitle)
                            .putExtra(Intent.EXTRA_TEXT, log.read(r))
                        runCatching { ctx.startActivity(Intent.createChooser(send, shareTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text(stringResource(R.string.crash_share)) }
                }
                if (open == r) {
                    SelectionContainer {
                        Text(log.read(r), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                    }
                }
            }
        }
        if (reports.isNotEmpty()) {
            OutlinedButton(onClick = {
                log.clear()
                reports = log.list()
                open = null
            }) { Text(stringResource(R.string.crash_delete_all)) }
        }
    }
}
