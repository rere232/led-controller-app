package fr.ledlibre

import java.util.UUID

/**
 * Protocole BLE des contrôleurs "BJ_LED" (app MohuanLED, Shenzhen Bojia).
 * Décodé par https://github.com/8none1/bj_led
 *
 * Trame : 69 96 <longueur> <commande> <données...>
 */
object BjProtocol {
    const val DEVICE_NAME = "BJ_LED"
    val WRITE_UUID: UUID = UUID.fromString("0000ee01-0000-1000-8000-00805f9b34fb")

    private fun frame(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    fun power(on: Boolean) = frame(0x69, 0x96, 0x02, 0x01, if (on) 0x01 else 0x00)

    fun color(r: Int, g: Int, b: Int) = frame(
        0x69, 0x96, 0x05, 0x02,
        r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255)
    )

    /** speedByte : 0x01 = rapide ... 0x0A = lent */
    fun effect(id: Int, speedByte: Int) = frame(
        0x69, 0x96, 0x03, 0x03, id.coerceIn(0, 0x15), speedByte.coerceIn(1, 10)
    )

    /** Effets intégrés au contrôleur, index = id envoyé. */
    val EFFECTS = listOf(
        "Boucle couleurs", "Fondu rouge", "Fondu vert", "Fondu bleu",
        "Fondu jaune", "Fondu cyan", "Fondu magenta", "Fondu blanc",
        "Rouge ↔ vert", "Rouge ↔ bleu", "Vert ↔ bleu", "Fondu arc-en-ciel",
        "Stroboscope couleurs", "Strobo rouge", "Strobo vert", "Strobo bleu",
        "Strobo jaune", "Strobo cyan", "Strobo magenta", "Strobo blanc",
        "Saut couleurs", "Saut RVB"
    )
}
