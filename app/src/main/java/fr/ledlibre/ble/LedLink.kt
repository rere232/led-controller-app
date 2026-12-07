package fr.ledlibre.ble

import kotlinx.coroutines.flow.StateFlow

/**
 * Lien vers un contrôleur BJ_LED. Implémenté par [LedBle] ; une fausse implémentation
 * permet de tester le reste de l'app sans matériel.
 */
interface LedLink {
    val status: StateFlow<LinkStatus>
    val devices: StateFlow<List<FoundDevice>>
    val message: StateFlow<LinkMessage?>

    fun startScan()
    fun stopScan()
    fun connect(address: String)
    fun disconnect()

    /** Met une trame en file. Une nouvelle trame avec la même clé remplace l'ancienne. */
    fun send(key: String, data: ByteArray)
}

enum class LinkStatus { IDLE, SCANNING, CONNECTING, CONNECTED }

data class FoundDevice(val address: String, val name: String?, val rssi: Int)

/** Événements à afficher ; le texte vient des ressources, côté UI. */
sealed interface LinkMessage {
    data object BluetoothOff : LinkMessage
    data class ScanFailed(val code: Int) : LinkMessage
    data object NoDeviceFound : LinkMessage
    data object Disconnected : LinkMessage
    data class ConnectionLost(val code: Int) : LinkMessage
    data object NotABjLed : LinkMessage
}
