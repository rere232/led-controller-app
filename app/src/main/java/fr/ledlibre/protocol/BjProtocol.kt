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
    const val DEVICE_NAME = "BJ_LED"
    val WRITE_UUID: UUID = UUID.fromString("0000ee01-0000-1000-8000-00805f9b34fb")

    /** Nombre d'effets intégrés au contrôleur (ids 0x00 à 0x15). */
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

    /**
     * Convertit la vitesse de l'UI (1 = lent ... 10 = rapide) en octet de vitesse du contrôleur
     * (0x01 = rapide ... 0x0A = lent).
     */
    fun speedByteFor(uiSpeed: Int) = 11 - uiSpeed.coerceIn(1, 10)
}
