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

    // ---------- Diagnostic ----------

    /** Trames réellement écrites (après conflation), les plus récentes en dernier. */
    val sentLog: StateFlow<List<SentFrame>>

    /** Services et caractéristiques GATT du dernier appareil connecté. */
    val services: StateFlow<List<GattServiceInfo>>

    /** Dernier RSSI lu (dBm), null si non connecté. */
    val rssi: StateFlow<Int?>

    /** Demande une lecture du RSSI ; le résultat arrive dans [rssi]. */
    fun readRssi()

    fun clearLog()
}

/** Trame envoyée au contrôleur. [written] = false si Android a refusé l'écriture. */
data class SentFrame(val timeMillis: Long, val key: String, val hex: String, val written: Boolean)

data class GattServiceInfo(val uuid: String, val characteristics: List<GattCharInfo>)

data class GattCharInfo(val uuid: String, val properties: Set<GattProperty>)

enum class GattProperty { READ, WRITE, WRITE_NO_RESPONSE, NOTIFY, INDICATE }

/** Taille du journal : assez pour une session de test, sans grossir indéfiniment. */
const val SENT_LOG_SIZE = 200

fun List<SentFrame>.appendCapped(f: SentFrame): List<SentFrame> = (this + f).takeLast(SENT_LOG_SIZE)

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
