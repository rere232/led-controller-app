package fr.ledlibre.ui.components

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fr.ledlibre.R
import fr.ledlibre.ble.LinkMessage
import androidx.compose.ui.res.stringArrayResource
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.protocol.EffectFamily
import fr.ledlibre.service.HwEffect

val AppEffect.labelRes: Int
    @StringRes get() = when (this) {
        AppEffect.RAINBOW -> R.string.app_effect_rainbow
        AppEffect.FAVORITES -> R.string.app_effect_favorites
        AppEffect.CANDLE -> R.string.app_effect_candle
        AppEffect.BREATHE -> R.string.app_effect_breathe
        AppEffect.POLICE -> R.string.app_effect_police
        AppEffect.FIREPLACE -> R.string.app_effect_fireplace
        AppEffect.AURORA -> R.string.app_effect_aurora
        AppEffect.SUNRISE -> R.string.app_effect_sunrise
        AppEffect.SUNSET -> R.string.app_effect_sunset
    }

@Composable
fun messageText(m: LinkMessage): String = when (m) {
    LinkMessage.BluetoothOff -> stringResource(R.string.msg_bluetooth_off)
    is LinkMessage.ScanFailed -> stringResource(R.string.msg_scan_failed, m.code)
    LinkMessage.NoDeviceFound -> stringResource(R.string.msg_no_device_found)
    LinkMessage.Disconnected -> stringResource(R.string.msg_disconnected)
    is LinkMessage.ConnectionLost -> stringResource(R.string.msg_connection_lost, m.code)
    LinkMessage.NotABjLed -> stringResource(R.string.msg_not_bj_led)
    is LinkMessage.TooManyConnections ->
        androidx.compose.ui.res.pluralStringResource(R.plurals.msg_too_many_connections, m.connected, m.connected)
}

/** Noms des effets du contrôleur, par famille (index = id envoyé). */
@Composable
fun hwEffectNames(family: EffectFamily): Array<String> = stringArrayResource(
    when (family) {
        EffectFamily.A -> R.array.hw_effects
        EffectFamily.B -> R.array.hw_effects_b
    }
)

@Composable
fun hwEffectName(e: HwEffect): String = hwEffectNames(e.family).getOrElse(e.id) { "" }

/** Nom lisible d'un pilote ; un pilote sans libellé dédié affiche son identifiant. */
@Composable
fun driverLabel(d: fr.ledlibre.protocol.drivers.ControllerDriver): String = when (d.id) {
    fr.ledlibre.protocol.drivers.BjLedMDriver.id -> stringResource(R.string.driver_bj_led_m)
    fr.ledlibre.protocol.drivers.BjLedClassicDriver.id -> stringResource(R.string.driver_bj_led_classic)
    else -> d.id
}
