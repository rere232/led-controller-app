package fr.ledlibre.ble

import fr.ledlibre.protocol.drivers.LedDriver
import kotlinx.coroutines.flow.StateFlow

/**
 * Liens vers un ou plusieurs contrôleurs BJ_LED. Implémenté par [LedBle] ; une fausse implémentation
 * permet de tester le reste de l'app sans matériel.
 */
interface LedLink {
    /** État global : SCANNING pendant un scan, CONNECTED si au moins un ruban l'est, etc. */
    val status: StateFlow<LinkStatus>
    val devices: StateFlow<List<FoundDevice>>
    val message: StateFlow<LinkMessage?>

    /** État de chaque connexion voulue, par adresse. */
    val connections: StateFlow<Map<String, ConnectionState>>

    fun startScan()
    fun stopScan()

    /** Ajoute une connexion (les autres restent ouvertes) ; reconnexion automatique tant qu'elle est voulue. */
    fun connect(address: String)

    fun disconnect(address: String)

    /** Ferme toutes les connexions. */
    fun disconnect()

    /** Met une trame en file pour tous les rubans connectés. Même clé = remplace la trame en attente. */
    fun send(key: String, data: ByteArray)

    /** Met une trame en file pour un ruban précis. */
    fun send(address: String, key: String, data: ByteArray)

    /**
     * Le contrôleur indique le pilote de chaque ruban (choix manuel ou détection) : sa [LedDriver.connection]
     * dit quelle caractéristique utiliser, comment écrire, à quoi s'abonner et quoi envoyer à la connexion.
     */
    fun setDriverResolver(resolver: (address: String) -> LedDriver) {}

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

/**
 * Trame envoyée au contrôleur, ou reçue de lui si [incoming] (notification).
 * [written] = false si Android a refusé l'écriture.
 */
data class SentFrame(
    val timeMillis: Long,
    val key: String,
    val hex: String,
    val written: Boolean,
    val address: String = "",
    val incoming: Boolean = false
)

enum class ConnectionPhase { CONNECTING, CONNECTED, RECONNECTING }

/** [attempt] : nombre d'échecs consécutifs ; [retryAt] : prochain essai (horloge murale), si en attente. */
data class ConnectionState(val phase: ConnectionPhase, val attempt: Int = 0, val retryAt: Long? = null)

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

    /** Plusieurs échecs de suite : ruban éteint, hors de portée, ou déjà pris par une autre app. */
    data object Unreachable : LinkMessage

    /** Une connexion échoue alors que [connected] rubans sont déjà connectés : limite du téléphone ? */
    data class TooManyConnections(val connected: Int) : LinkMessage
}
