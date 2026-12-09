package fr.ledlibre.ui.components

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import fr.ledlibre.R

private fun Context.bluetoothOn(): Boolean =
    getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true

/** État du Bluetooth du téléphone, mis à jour en direct. [onTurnedOn] : appelé quand il se rallume. */
@Composable
fun rememberBluetoothOn(onTurnedOn: () -> Unit = {}): Boolean {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(ctx.bluetoothOn()) }
    DisposableEffect(ctx) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val now = c.bluetoothOn()
                if (now && !on) onTurnedOn()
                on = now
            }
        }
        ContextCompat.registerReceiver(
            ctx, receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { ctx.unregisterReceiver(receiver) }
    }
    return on
}

/**
 * Carte « Bluetooth désactivé », avec un bouton qui ouvre la demande d'activation d'Android.
 * Rien n'est affiché quand le Bluetooth est actif. La reconnexion se fait toute seule ensuite.
 */
@Composable
fun BluetoothOffCard(onTurnedOn: () -> Unit) {
    val on = rememberBluetoothOn(onTurnedOn)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    if (on) return
    Section(stringResource(R.string.bt_off_title)) {
        Text(stringResource(R.string.bt_off_text), style = MaterialTheme.typography.bodyMedium)
        Button(onClick = {
            // Android 12+ : la demande d'activation exige BLUETOOTH_CONNECT, déjà accordée à ce stade.
            runCatching { launcher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
        }) { Text(stringResource(R.string.bt_off_enable)) }
    }
}
