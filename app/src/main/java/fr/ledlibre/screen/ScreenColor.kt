package fr.ledlibre.screen

import fr.ledlibre.protocol.Rgb
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Couleur de l'écran pour le ruban (mode « suivre l'écran »). Pur Kotlin, testé.
 *
 * Une simple moyenne donne du gris boueux : on pondère chaque pixel par sa saturation et sa
 * luminosité, pour que les couleurs vives dominent. Les bandes noires (vidéo en 21:9) et les
 * pixels presque noirs ne comptent pas. Un écran sombre donne un ruban sombre, pas éteint au hasard.
 */
object ScreenColor {
    /** En dessous : pixel considéré noir (bandes, fonds sombres). */
    private const val BLACK_LEVEL = 24

    /** Part minimale de poids, pour qu'une scène grise ou blanche donne quand même du blanc. */
    private const val BASE_WEIGHT = 0.08f

    /**
     * Couleur dominante de [pixels] (ARGB, comme `Bitmap.getPixels`). Pixels lus un sur [step]
     * (l'image est déjà réduite). Renvoie le noir si tout est noir.
     */
    fun dominant(pixels: IntArray, step: Int = 1): Rgb {
        var r = 0f
        var g = 0f
        var b = 0f
        var total = 0f
        var i = 0
        while (i < pixels.size) {
            val p = pixels[i]
            val pr = (p shr 16) and 0xFF
            val pg = (p shr 8) and 0xFF
            val pb = p and 0xFF
            val hi = max(pr, max(pg, pb))
            if (hi >= BLACK_LEVEL) {
                val lo = min(pr, min(pg, pb))
                val sat = (hi - lo) / hi.toFloat()
                val w = (BASE_WEIGHT + sat) * (hi / 255f)
                r += pr * w
                g += pg * w
                b += pb * w
                total += w
            }
            i += step
        }
        if (total == 0f) return Rgb(0, 0, 0)
        return Rgb((r / total).roundToInt(), (g / total).roundToInt(), (b / total).roundToInt())
    }

    /** Pixels RGBA_8888 d'un `ImageReader` (octets R, G, B, A ; lignes de [rowStride] octets) → ARGB. */
    fun fromRgba(bytes: ByteArray, width: Int, height: Int, rowStride: Int, pixelStride: Int = 4): IntArray {
        val out = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val o = y * rowStride + x * pixelStride
                val r = bytes[o].toInt() and 0xFF
                val g = bytes[o + 1].toInt() and 0xFF
                val b = bytes[o + 2].toInt() and 0xFF
                out[y * width + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }
}

/**
 * Lissage exponentiel des couleurs successives : pas de clignotement à chaque changement de plan.
 * [smoothing] : 0 = réactif, proche de 1 = très doux.
 */
class ColorSmoother(private val smoothing: Float) {
    private var r = -1f
    private var g = 0f
    private var b = 0f

    fun next(c: Rgb): Rgb {
        if (r < 0f) {
            r = c.r.toFloat()
            g = c.g.toFloat()
            b = c.b.toFloat()
        } else {
            val k = 1f - smoothing.coerceIn(0f, 0.95f)
            r += (c.r - r) * k
            g += (c.g - g) * k
            b += (c.b - b) * k
        }
        return Rgb(r.roundToInt(), g.roundToInt(), b.roundToInt())
    }
}
