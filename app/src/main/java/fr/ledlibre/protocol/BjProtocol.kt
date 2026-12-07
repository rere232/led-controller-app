package fr.ledlibre.protocol

import java.util.UUID

/**
 * Protocole BLE des contrôleurs "BJ_LED" (app MohuanLED, Shenzhen Bojia).
 * Décodé par https://github.com/8none1/bj_led
 *
 * Trame : 69 96 <longueur> <commande> <données...>
 *
 * Pur Kotlin : aucune API Android, testé dans `BjProtocolTest`.
 */
object BjProtocol {
    /**
     * Préfixe du nom annoncé. Les modèles varient : « BJ_LED », « BJ_LED_M »…
     * L'adresse MAC, elle, n'a pas de préfixe fiable (FF:FF:…, BE:68:…) : on ne s'en sert pas.
     */
    const val DEVICE_NAME = "BJ_LED"

    /** Service qui contient la caractéristique d'écriture (relevé sur un BJ_LED_M avec nRF Connect). */
    val SERVICE_UUID: UUID = UUID.fromString("0000eea0-0000-1000-8000-00805f9b34fb")
    val WRITE_UUID: UUID = UUID.fromString("0000ee01-0000-1000-8000-00805f9b34fb")

    /** Le nom annoncé est-il celui d'un contrôleur BJ_LED ? Commence par « BJ_LED », sans tenir compte de la casse. */
    fun isBjLedName(name: String?): Boolean = name != null && name.startsWith(DEVICE_NAME, ignoreCase = true)

    /**
     * Où écrire les trames, parmi les services découverts ([services] : UUID du service → UUID de ses
     * caractéristiques, dans l'ordre de découverte). EE01 est cherchée d'abord dans le service EEA0,
     * puis dans tous les services. Renvoie (service, caractéristique), ou null si EE01 est absente.
     */
    fun locateWrite(services: List<Pair<UUID, List<UUID>>>): Pair<UUID, UUID>? {
        services.firstOrNull { it.first == SERVICE_UUID && WRITE_UUID in it.second }?.let { return it.first to WRITE_UUID }
        return services.firstOrNull { WRITE_UUID in it.second }?.let { it.first to WRITE_UUID }
    }

    /** Nombre d'effets de la famille A (ids 0x00 à 0x15). */
    const val EFFECT_COUNT = 22
    const val SPEED_FASTEST = 1
    const val SPEED_SLOWEST = 10

    private fun frame(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    fun power(on: Boolean) = frame(0x69, 0x96, 0x02, 0x01, if (on) 0x01 else 0x00)

    fun color(r: Int, g: Int, b: Int) = frame(
        0x69, 0x96, 0x05, 0x02,
        r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255)
    )

    /** speedByte : 0x01 = rapide ... 0x0A = lent */
    fun effect(id: Int, speedByte: Int) = frame(
        0x69, 0x96, 0x03, 0x03, id.coerceIn(0, EFFECT_COUNT - 1), speedByte.coerceIn(SPEED_FASTEST, SPEED_SLOWEST)
    )

    /** Effet d'une famille donnée : `69 96 03 <03|04> <id> <vitesse>`. */
    fun effect(family: EffectFamily, id: Int, speedByte: Int) = frame(
        0x69, 0x96, 0x03, family.command, id.coerceIn(0, family.count - 1), speedByte.coerceIn(SPEED_FASTEST, SPEED_SLOWEST)
    )

    /**
     * ON avec couleur en une seule trame : `69 96 06 01 01 RR GG BB WW`.
     * Relevée dans les logs HCI ; le sens de WW (canal blanc ?) reste à vérifier sur le vrai ruban.
     */
    fun powerOnWithColor(r: Int, g: Int, b: Int, w: Int = 0) = frame(
        0x69, 0x96, 0x06, 0x01, 0x01,
        r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255), w.coerceIn(0, 255)
    )

    /**
     * Mise à l'heure du contrôleur : `69 96 06 07 <timestamp, 4 octets> 00`.
     * Relevée dans les logs HCI. À vérifier sur le vrai ruban : ordre des octets (gros-boutiste
     * supposé), heure locale ou UTC, sens du dernier octet (fuseau ?). [tail] permet d'essayer.
     */
    fun setClock(epochSeconds: Long, tail: Int = 0) = frame(
        0x69, 0x96, 0x06, 0x07,
        (epochSeconds ushr 24 and 0xFF).toInt(), (epochSeconds ushr 16 and 0xFF).toInt(),
        (epochSeconds ushr 8 and 0xFF).toInt(), (epochSeconds and 0xFF).toInt(),
        tail.coerceIn(0, 255),
    )

    /**
     * Programmation exécutée par le contrôleur : `69 96 06 05 <action> <jours> <HH> <MM> 00`.
     * Partiellement comprise : [days] est un masque (bit 7 = activée, bits 0 à 6 = jours),
     * [action] vaut 0x01 dans les logs (ON ? numéro de programmation ?).
     */
    fun schedule(action: Int, days: Int, hour: Int, minute: Int) = frame(
        0x69, 0x96, 0x06, 0x05, action.coerceIn(0, 255), days and 0xFF, hour.coerceIn(0, 23), minute.coerceIn(0, 59), 0x00,
    )

    /** Masque des jours pour [schedule] : bit 7 = activée, puis lundi = bit 0 … dimanche = bit 6 (supposé). */
    fun scheduleDays(weekMask: Int, enabled: Boolean = true) = (weekMask and 0x7F) or (if (enabled) 0x80 else 0)

    /**
     * Convertit la vitesse de l'UI (1 = lent ... 10 = rapide) en octet de vitesse du contrôleur
     * (0x01 = rapide ... 0x0A = lent).
     */
    fun speedByteFor(uiSpeed: Int) = 11 - uiSpeed.coerceIn(1, 10)
}

/** Les deux familles d'effets intégrés au contrôleur. */
enum class EffectFamily(val command: Int, val count: Int) {
    /** 22 effets, commande 0x03 (utilisés depuis la v1). */
    A(0x03, 22),

    /** 10 effets, commande 0x04. */
    B(0x04, 10),
}
