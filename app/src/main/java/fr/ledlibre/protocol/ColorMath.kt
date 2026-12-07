package fr.ledlibre.protocol

import kotlin.math.floor
import kotlin.math.roundToInt

/** Couleur 8 bits par canal. Sérialisable pour l'export des effets maison. */
@kotlinx.serialization.Serializable
data class Rgb(val r: Int, val g: Int, val b: Int)

/** Conversions de couleur en pur Kotlin (testables sans téléphone). */
object ColorMath {

    /**
     * HSV vers RVB, h, s et v entre 0 et 1.
     * Reproduit exactement `android.graphics.Color.HSVToColor` (algorithme Skia),
     * pour que la v1 envoie les mêmes trames qu'avant.
     */
    fun hsvToRgb(h: Float, s: Float, v: Float): Rgb {
        val hue = (h * 360f).coerceIn(0f, 359.99f)
        val sat = s.coerceIn(0f, 1f)
        val value = v.coerceIn(0f, 1f)
        val vByte = (value * 255f).roundToInt()
        if (sat <= 0f) return Rgb(vByte, vByte, vByte)

        val hx = if (hue < 0f || hue >= 360f) 0f else hue / 60f
        val w = floor(hx)
        val f = hx - w
        val p = ((1f - sat) * value * 255f).roundToInt()
        val q = ((1f - sat * f) * value * 255f).roundToInt()
        val t = ((1f - sat * (1f - f)) * value * 255f).roundToInt()
        return when (w.toInt()) {
            0 -> Rgb(vByte, t, p)
            1 -> Rgb(q, vByte, p)
            2 -> Rgb(p, vByte, t)
            3 -> Rgb(p, q, vByte)
            4 -> Rgb(t, p, vByte)
            else -> Rgb(vByte, p, q)
        }
    }

    fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
}
