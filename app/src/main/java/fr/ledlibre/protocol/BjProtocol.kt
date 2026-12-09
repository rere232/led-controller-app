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

    /**
     * Couleur : `69 96 05 02 RR GG BB VV`. La longueur (05) annonce 4 octets après la commande :
     * [v] est la luminosité, que le contrôleur mémorise (même après coupure de courant).
     *
     * Capture HCI de MohuanLED sur un BJ_LED_M : RR GG BB déjà proportionnels à la luminosité,
     * et VV = leur maximum. La v1 n'envoyait que 3 octets : le contrôleur lisait VV = 0 et restait
     * noir. Voir CapturedFramesTest.
     */
    fun color(r: Int, g: Int, b: Int, v: Int = maxOf(r, g, b)) = frame(
        0x69, 0x96, 0x05, 0x02,
        r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255), v.coerceIn(0, 255)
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
     * Couleur au format d'origine (v1, documenté par 8none1/bj_led) : `69 96 05 02 RR GG BB`, sans
     * octet de luminosité. Gardée pour le pilote « BJ_LED classique » : c'est la trame qu'utilisait
     * la v1 avec ces contrôleurs. À ne pas envoyer à un BJ_LED_M (il lit une luminosité nulle).
     */
    fun colorV1(r: Int, g: Int, b: Int) = frame(
        0x69, 0x96, 0x05, 0x02,
        r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255)
    )

    /**
     * ON avec couleur en une seule trame : `69 96 06 01 01 RR GG BB VV`.
     * VV est la luminosité, comme pour [color] (MohuanLED envoie `FF FF FF 7F`) : jamais 0 par défaut,
     * sinon le ruban s'allume… en noir.
     */
    fun powerOnWithColor(r: Int, g: Int, b: Int, w: Int = maxOf(r, g, b)) = frame(
        0x69, 0x96, 0x06, 0x01, 0x01,
        r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255), w.coerceIn(0, 255)
    )

    /**
     * Mise à l'heure du contrôleur : `69 96 06 07 <timestamp Unix UTC, 4 octets gros-boutistes> <fuseau>`.
     * Capture HCI de MohuanLED (téléphone en France, UTC+1) : timestamp UTC exact et dernier octet = 01,
     * donc vraisemblablement le décalage horaire en heures. Voir CapturedFramesTest.
     */
    fun setClock(epochSecondsUtc: Long, utcOffsetHours: Int) = frame(
        0x69, 0x96, 0x06, 0x07,
        (epochSecondsUtc ushr 24 and 0xFF).toInt(), (epochSecondsUtc ushr 16 and 0xFF).toInt(),
        (epochSecondsUtc ushr 8 and 0xFF).toInt(), (epochSecondsUtc and 0xFF).toInt(),
        utcOffsetHours and 0xFF,
    )

    /**
     * Programmation exécutée par le contrôleur : `69 96 06 05 <slot> <jours> <HH> <MM> <action>`.
     * Capture HCI de MohuanLED : deux emplacements, 00 suivi d'action 01 et 01 suivi d'action 00,
     * soit vraisemblablement « minuterie d'allumage » et « minuterie d'extinction ».
     * [days] : bit 7 = activée (l'app MohuanLED le bascule), bits 0 à 6 = jours (correspondance à vérifier).
     */
    fun schedule(on: Boolean, days: Int, hour: Int, minute: Int) = frame(
        0x69, 0x96, 0x06, 0x05,
        if (on) SCHEDULE_SLOT_ON else SCHEDULE_SLOT_OFF,
        days and 0xFF, hour.coerceIn(0, 23), minute.coerceIn(0, 59),
        if (on) 0x01 else 0x00,
    )

    const val SCHEDULE_SLOT_ON = 0x00
    const val SCHEDULE_SLOT_OFF = 0x01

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
