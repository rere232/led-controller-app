package fr.ledlibre.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import fr.ledlibre.R
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage

fun Context.ignoresBatteryOptimizations(): Boolean =
    getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

fun Context.notificationsAllowed(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/**
 * Demande la permission de notification (Android 13+) au premier effet lancé, une seule fois par écran.
 * Refusée, l'effet tourne quand même : seule la notification est masquée.
 */
@Composable
fun rememberNotificationPermissionRequest(): () -> Unit {
    val ctx = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return remember(launcher) {
        {
            if (!asked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ctx.notificationsAllowed()) {
                asked = true
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

/** Réglages > Comportement : arrière-plan, notification, batterie. */
@Composable
fun BehaviorScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var ignoring by remember { mutableStateOf(ctx.ignoresBatteryOptimizations()) }
    var notifications by remember { mutableStateOf(ctx.notificationsAllowed()) }
    // Retour depuis les paramètres Android : on relit l'état.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        ignoring = ctx.ignoresBatteryOptimizations()
        notifications = ctx.notificationsAllowed()
    }

    SubPage(stringResource(R.string.settings_behavior), onBack) {
        Section(stringResource(R.string.behavior_background_title)) {
            Text(stringResource(R.string.behavior_background_text), style = MaterialTheme.typography.bodyMedium)
        }

        Section(stringResource(R.string.behavior_notification_title)) {
            Text(
                stringResource(if (notifications) R.string.behavior_notification_on else R.string.behavior_notification_off),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!notifications) {
                OutlinedButton(onClick = { ctx.openAppNotificationSettings() }) {
                    Text(stringResource(R.string.behavior_open_settings))
                }
            }
        }

        Section(stringResource(R.string.behavior_battery_title)) {
            Text(stringResource(R.string.behavior_battery_text), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(if (ignoring) R.string.behavior_battery_unrestricted else R.string.behavior_battery_optimized),
                color = if (ignoring) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!ignoring) {
                // Liste système des optimisations : pas de permission spéciale, l'utilisateur choisit.
                OutlinedButton(onClick = { ctx.safeStart(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) {
                    Text(stringResource(R.string.behavior_open_battery_settings))
                }
            }
        }
    }
}

private fun Context.openAppNotificationSettings() {
    safeStart(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    )
}

private fun Context.safeStart(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // Certaines surcouches n'ont pas cet écran : rien à faire.
    }
}
