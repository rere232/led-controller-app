package fr.ledlibre.music

import fr.ledlibre.protocol.ColorMath
import fr.ledlibre.protocol.Rgb
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Palette du mode musique : la bande dominante choisit une teinte dans cette plage. */
@Serializable
enum class MusicPalette(val hueFrom: Float, val hueTo: Float) {
    RAINBOW(0f, 0.8f),
    WARM(0f, 0.15f),
    COOL(0.45f, 0.75f),
}

@Serializable
data class MusicSettings(
    /** 0,5 (peu réactif) à 3 (très réactif). */
    val sensitivity: Float = 1f,
    /** 0 (nerveux) à 0,95 (très doux). */
    val smoothing: Float = 0.6f,
    val palette: MusicPalette = MusicPalette.RAINBOW,
) {
    companion object {
        const val MIN_SENSITIVITY = 0.5f
        const val MAX_SENSITIVITY = 3f
        const val MAX_SMOOTHING = 0.95f
    }
}

/**
 * Analyse locale du son : FFT, basses → luminosité, bande dominante → teinte.
 * Rien n'est enregistré : chaque trame est analysée puis oubliée. Pur Kotlin, testé sans téléphone.
 */
class MusicAnalyzer(private val sampleRate: Int) {

    /** Bandes en Hz : basses, bas-médiums, médiums, hauts-médiums, aigus. */
    val bands = listOf(20.0 to 250.0, 250.0 to 500.0, 500.0 to 2_000.0, 2_000.0 to 4_000.0, 4_000.0 to 16_000.0)

    private var bassPeak = MIN_PEAK
    private var level = 0f
    private var hueX = 1f
    private var hueY = 0f

    /** Énergie de chaque bande pour une trame (taille puissance de 2). */
    fun bandEnergies(samples: FloatArray): DoubleArray {
        val n = samples.size
        require(n >= 2 && n and (n - 1) == 0) { "taille de trame : puissance de 2" }
        val re = DoubleArray(n) { samples[it] * hann(it, n) }
        val im = DoubleArray(n)
        fft(re, im)
        val binHz = sampleRate.toDouble() / n
        return DoubleArray(bands.size) { b ->
            val (lo, hi) = bands[b]
            var sum = 0.0
            for (k in 1 until n / 2) {
                val f = k * binHz
                if (f >= lo && f < hi) sum += hypot(re[k], im[k])
            }
            sum
        }
    }

    /**
     * Couleur pour une trame. [maxBri] = luminosité choisie dans l'app.
     * Gain automatique : les basses sont rapportées au plus fort niveau récent.
     */
    fun process(samples: FloatArray, settings: MusicSettings, maxBri: Float): Rgb {
        val e = bandEnergies(samples)
        val bass = e[0]
        bassPeak = maxOf(bass, bassPeak * PEAK_DECAY, MIN_PEAK)
        val target = ((bass / bassPeak) * settings.sensitivity).toFloat().coerceIn(0f, 1f)
        val k = settings.smoothing.coerceIn(0f, MusicSettings.MAX_SMOOTHING)
        // Montée rapide, descente lissée : les coups de basse restent francs.
        level = if (target > level) target * (1 - k / 2) + level * (k / 2) else target * (1 - k) + level * k

        val dominant = e.indices.maxBy { e[it] }
        val total = e.sum()
        val hueTarget = if (total < SILENCE) null
        else settings.palette.hueFrom + (settings.palette.hueTo - settings.palette.hueFrom) * dominant / (bands.size - 1f)
        if (hueTarget != null) {
            // Lissage circulaire de la teinte (0 et 1 sont la même couleur).
            val a = 2 * PI * hueTarget
            hueX = (hueX * k + cos(a).toFloat() * (1 - k))
            hueY = (hueY * k + sin(a).toFloat() * (1 - k))
        }
        val hue = ((atan2(hueY.toDouble(), hueX.toDouble()) / (2 * PI) + 1) % 1).toFloat()
        val v = (MIN_LEVEL + (1 - MIN_LEVEL) * level) * maxBri
        return ColorMath.hsvToRgb(hue, 1f, v)
    }

    /** Niveau actuel des basses (0..1), pour l'indicateur de l'UI. */
    val currentLevel: Float get() = level

    companion object {
        const val FRAME_SIZE = 1024
        private const val PEAK_DECAY = 0.995
        private const val MIN_PEAK = 1e-3
        private const val MIN_LEVEL = 0.05f
        private const val SILENCE = 1e-4

        private fun hann(i: Int, n: Int) = 0.5 - 0.5 * cos(2 * PI * i / (n - 1))

        /** FFT radix-2 en place (Cooley–Tukey itérative). */
        fun fft(re: DoubleArray, im: DoubleArray) {
            val n = re.size
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
                j = j xor bit
                if (i < j) {
                    re[i] = re[j].also { re[j] = re[i] }
                    im[i] = im[j].also { im[j] = im[i] }
                }
            }
            var len = 2
            while (len <= n) {
                val ang = -2 * PI / len
                val wr = cos(ang)
                val wi = sin(ang)
                var i = 0
                while (i < n) {
                    var cr = 1.0
                    var ci = 0.0
                    for (k in 0 until len / 2) {
                        val ar = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                        val ai = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                        re[i + k + len / 2] = re[i + k] - ar
                        im[i + k + len / 2] = im[i + k] - ai
                        re[i + k] += ar
                        im[i + k] += ai
                        val ncr = cr * wr - ci * wi
                        ci = cr * wi + ci * wr
                        cr = ncr
                    }
                    i += len
                }
                len = len shl 1
            }
        }

        /** PCM 16 bits → flottants -1..1. */
        fun toFloats(pcm: ShortArray, count: Int = pcm.size) = FloatArray(count) { pcm[it] / 32768f }
    }
}
