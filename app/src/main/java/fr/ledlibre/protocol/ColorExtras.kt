package fr.ledlibre.protocol

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** Teinte, saturation, luminosité entre 0 et 1. */
data class Hsv(val h: Float, val s: Float, val v: Float)

/** Conversions et saisies de couleur supplémentaires (Couleur avancée). Pur Kotlin. */
object ColorInput {

    const val MIN_KELVIN = 2700
    const val MAX_KELVIN = 6500

    fun rgbToHsv(c: Rgb): Hsv {
        val r = c.r.coerceIn(0, 255) / 255f
        val g = c.g.coerceIn(0, 255) / 255f
        val b = c.b.coerceIn(0, 255) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val d = max - min
        val h = when {
            d == 0f -> 0f
            max == r -> ((g - b) / d).mod(6f) / 6f
            max == g -> ((b - r) / d + 2f) / 6f
            else -> ((r - g) / d + 4f) / 6f
        }
        val s = if (max == 0f) 0f else d / max
        return Hsv(h, s, max)
    }

    /**
     * Température de blanc vers RVB (approximation de Tanner Helland, précise à quelques
     * unités près entre 1000 et 40000 K). Bornée à 2700–6500 K comme dans l'UI.
     */
    fun kelvinToRgb(kelvin: Int): Rgb {
        val t = kelvin.coerceIn(MIN_KELVIN, MAX_KELVIN) / 100.0
        val r = if (t <= 66) 255.0 else 329.698727446 * (t - 60).pow(-0.1332047592)
        val g = if (t <= 66) 99.4708025861 * ln(t) - 161.1195681661 else 288.1221695283 * (t - 60).pow(-0.0755148492)
        val b = when {
            t >= 66 -> 255.0
            t <= 19 -> 0.0
            else -> 138.5177312231 * ln(t - 10) - 305.0447927307
        }
        return Rgb(r.clamp8(), g.clamp8(), b.clamp8())
    }

    /** « #FF8000 », « ff8000 », « #f80 » ; null si illisible. */
    fun parseHex(input: String): Rgb? {
        var s = input.trim().removePrefix("#")
        if (s.length == 3) s = s.map { "$it$it" }.joinToString("")
        if (s.length != 6 || s.any { it.digitToIntOrNull(16) == null }) return null
        return Rgb(s.substring(0, 2).toInt(16), s.substring(2, 4).toInt(16), s.substring(4, 6).toInt(16))
    }

    fun formatHex(c: Rgb) = "#%02X%02X%02X".format(c.r, c.g, c.b)

    private fun Double.clamp8() = roundToInt().coerceIn(0, 255)
}

/**
 * Ordre des canaux du ruban : position de chaque couleur dans la trame.
 * GRB = le 1er octet pilote le vert, le 2e le rouge, le 3e le bleu.
 */
enum class ChannelOrder { RGB, RBG, GRB, GBR, BRG, BGR }

/**
 * Calibration d'un ruban, appliquée juste avant l'envoi d'une couleur.
 * Le protocole n'a pas de commande pour l'ordre des canaux : l'app permute elle-même les octets.
 */
data class Calibration(
    val r: Float = 1f,
    val g: Float = 1f,
    val b: Float = 1f,
    val order: ChannelOrder = ChannelOrder.RGB,
    val gamma: Boolean = false,
) {
    /** Couleur voulue → octets à envoyer, dans l'ordre de la trame. */
    fun apply(c: Rgb): Rgb {
        val rr = channel(c.r, r)
        val gg = channel(c.g, g)
        val bb = channel(c.b, b)
        fun of(ch: Char) = when (ch) { 'R' -> rr; 'G' -> gg; else -> bb }
        val o = order.name
        return Rgb(of(o[0]), of(o[1]), of(o[2]))
    }

    private fun channel(value: Int, factor: Float): Int {
        var v = value.coerceIn(0, 255) / 255.0
        if (gamma) v = v.pow(GAMMA)
        return (v * factor.coerceIn(MIN_FACTOR, 1f) * 255).roundToInt().coerceIn(0, 255)
    }

    val isNeutral get() = this == Calibration()

    companion object {
        const val MIN_FACTOR = 0.5f
        const val GAMMA = 2.2
    }
}
