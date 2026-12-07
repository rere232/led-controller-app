package fr.ledlibre.ui.theme

import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Générateur de palettes Material 3 « local », en pur Kotlin (aucune API Android, testé en JVM).
 *
 * Équivalent simplifié de Material Color Utilities : la teinte et la chroma viennent de la couleur
 * source dans l'espace CIELAB, et chaque rôle reçoit un ton (L*, de 0 à 100). Comme le contraste
 * WCAG ne dépend que de la luminance, donc de L*, les écarts de tons garantissent le contraste.
 */
object SchemeGenerator {

    fun generate(sourceArgb: Int, dark: Boolean, amoled: Boolean = false, highContrast: Boolean = false): SchemeColors {
        val lab = Lab.fromArgb(sourceArgb)
        val chroma = hypot(lab[1], lab[2])
        val hue = atan2(lab[2], lab[1])
        val mono = chroma < MONO_CHROMA

        val pc = if (mono) 0.0 else maxOf(chroma, 40.0)
        val p = TonalPalette(hue, pc)
        val s = TonalPalette(hue, pc / 3)
        val t = TonalPalette(hue + Math.toRadians(60.0), if (mono) 0.0 else pc / 2)
        val n = TonalPalette(hue, if (mono) 0.0 else minOf(pc / 12, 6.0))
        val nv = TonalPalette(hue, if (mono) 0.0 else minOf(pc / 6, 10.0))
        val e = ERROR

        return if (!dark) light(p, s, t, n, nv, e, highContrast) else dark(p, s, t, n, nv, e, highContrast, amoled)
    }

    private fun light(
        p: TonalPalette, s: TonalPalette, t: TonalPalette,
        n: TonalPalette, nv: TonalPalette, e: TonalPalette, hc: Boolean,
    ): SchemeColors {
        val main = if (hc) 25 else 40
        val container = if (hc) 30 else 90
        val onContainer = if (hc) 100 else 10
        return SchemeColors(
            primary = p.tone(main), onPrimary = p.tone(100),
            primaryContainer = p.tone(container), onPrimaryContainer = p.tone(onContainer),
            inversePrimary = p.tone(80),
            secondary = s.tone(main), onSecondary = s.tone(100),
            secondaryContainer = s.tone(container), onSecondaryContainer = s.tone(onContainer),
            tertiary = t.tone(main), onTertiary = t.tone(100),
            tertiaryContainer = t.tone(container), onTertiaryContainer = t.tone(onContainer),
            error = e.tone(main), onError = e.tone(100),
            errorContainer = e.tone(container), onErrorContainer = e.tone(onContainer),
            background = n.tone(98), onBackground = n.tone(if (hc) 0 else 10),
            surface = n.tone(98), onSurface = n.tone(if (hc) 0 else 10),
            surfaceVariant = nv.tone(90), onSurfaceVariant = nv.tone(if (hc) 15 else 30),
            outline = nv.tone(if (hc) 30 else 50), outlineVariant = nv.tone(if (hc) 50 else 80),
            inverseSurface = n.tone(20), inverseOnSurface = n.tone(95),
            surfaceDim = n.tone(87), surfaceBright = n.tone(98),
            surfaceContainerLowest = n.tone(100), surfaceContainerLow = n.tone(96),
            surfaceContainer = n.tone(94), surfaceContainerHigh = n.tone(92),
            surfaceContainerHighest = n.tone(90),
        )
    }

    private fun dark(
        p: TonalPalette, s: TonalPalette, t: TonalPalette,
        n: TonalPalette, nv: TonalPalette, e: TonalPalette, hc: Boolean, amoled: Boolean,
    ): SchemeColors {
        val main = if (hc) 90 else 80
        val onMain = if (hc) 10 else 20
        val container = if (hc) 70 else 30
        val onContainer = if (hc) 0 else 90
        val black = BLACK
        return SchemeColors(
            primary = p.tone(main), onPrimary = p.tone(onMain),
            primaryContainer = p.tone(container), onPrimaryContainer = p.tone(onContainer),
            inversePrimary = p.tone(40),
            secondary = s.tone(main), onSecondary = s.tone(onMain),
            secondaryContainer = s.tone(container), onSecondaryContainer = s.tone(onContainer),
            tertiary = t.tone(main), onTertiary = t.tone(onMain),
            tertiaryContainer = t.tone(container), onTertiaryContainer = t.tone(onContainer),
            error = e.tone(main), onError = e.tone(onMain),
            errorContainer = e.tone(container), onErrorContainer = e.tone(onContainer),
            background = if (amoled) black else n.tone(6), onBackground = n.tone(if (hc) 100 else 90),
            surface = if (amoled) black else n.tone(6), onSurface = n.tone(if (hc) 100 else 90),
            surfaceVariant = nv.tone(if (amoled) 20 else 30), onSurfaceVariant = nv.tone(if (hc) 95 else 80),
            outline = nv.tone(if (hc) 80 else 60), outlineVariant = nv.tone(if (hc) 60 else 30),
            inverseSurface = n.tone(90), inverseOnSurface = n.tone(20),
            surfaceDim = if (amoled) black else n.tone(6), surfaceBright = n.tone(24),
            surfaceContainerLowest = if (amoled) black else n.tone(4),
            surfaceContainerLow = n.tone(if (amoled) 4 else 10),
            surfaceContainer = n.tone(if (amoled) 6 else 12),
            surfaceContainerHigh = n.tone(if (amoled) 10 else 17),
            surfaceContainerHighest = n.tone(if (amoled) 14 else 22),
        )
    }

    /** Rapport de contraste WCAG 2 entre deux couleurs (1 à 21). */
    fun contrast(a: Int, b: Int): Double {
        val la = Lab.relativeLuminance(a)
        val lb = Lab.relativeLuminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private const val MONO_CHROMA = 5.0
    private const val BLACK = 0xFF000000.toInt()
    private val ERROR = Lab.fromArgb(0xFFB3261E.toInt()).let { TonalPalette(atan2(it[2], it[1]), 60.0) }
}

/** Les rôles de couleur Material 3, en ARGB. */
data class SchemeColors(
    val primary: Int, val onPrimary: Int, val primaryContainer: Int, val onPrimaryContainer: Int,
    val inversePrimary: Int,
    val secondary: Int, val onSecondary: Int, val secondaryContainer: Int, val onSecondaryContainer: Int,
    val tertiary: Int, val onTertiary: Int, val tertiaryContainer: Int, val onTertiaryContainer: Int,
    val error: Int, val onError: Int, val errorContainer: Int, val onErrorContainer: Int,
    val background: Int, val onBackground: Int, val surface: Int, val onSurface: Int,
    val surfaceVariant: Int, val onSurfaceVariant: Int, val outline: Int, val outlineVariant: Int,
    val inverseSurface: Int, val inverseOnSurface: Int,
    val surfaceDim: Int, val surfaceBright: Int,
    val surfaceContainerLowest: Int, val surfaceContainerLow: Int, val surfaceContainer: Int,
    val surfaceContainerHigh: Int, val surfaceContainerHighest: Int,
)

/** Toutes les couleurs d'une teinte et d'une chroma données, du noir (0) au blanc (100). */
class TonalPalette(private val hueRad: Double, private val chroma: Double) {
    private val cache = HashMap<Int, Int>()

    /** Couleur au ton [t], avec la plus forte chroma possible (≤ chroma demandée) dans le gamut sRGB. */
    fun tone(t: Int): Int = cache.getOrPut(t) {
        val l = t.toDouble().coerceIn(0.0, 100.0)
        if (l <= 0.0) return@getOrPut 0xFF000000.toInt()
        if (l >= 100.0) return@getOrPut 0xFFFFFFFF.toInt()
        var lo = 0.0
        var hi = chroma
        if (Lab.toArgbOrNull(l, hi * cos(hueRad), hi * sin(hueRad)) != null) {
            lo = hi
        } else {
            repeat(24) {
                val mid = (lo + hi) / 2
                if (Lab.toArgbOrNull(l, mid * cos(hueRad), mid * sin(hueRad)) != null) lo = mid else hi = mid
            }
        }
        Lab.toArgbOrNull(l, lo * cos(hueRad), lo * sin(hueRad)) ?: Lab.toArgbClamped(l, 0.0, 0.0)
    }
}

/** Conversions sRGB ⇄ CIELAB (illuminant D65). */
internal object Lab {
    private const val XN = 0.95047
    private const val YN = 1.0
    private const val ZN = 1.08883

    private fun toLinear(c: Int): Double {
        val v = c / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun fromLinear(v: Double): Double =
        if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - 0.055

    fun relativeLuminance(argb: Int): Double {
        val r = toLinear(argb shr 16 and 0xFF)
        val g = toLinear(argb shr 8 and 0xFF)
        val b = toLinear(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun fromArgb(argb: Int): DoubleArray {
        val r = toLinear(argb shr 16 and 0xFF)
        val g = toLinear(argb shr 8 and 0xFF)
        val b = toLinear(argb and 0xFF)
        val x = 0.4124 * r + 0.3576 * g + 0.1805 * b
        val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
        val z = 0.0193 * r + 0.1192 * g + 0.9505 * b
        val fx = f(x / XN)
        val fy = f(y / YN)
        val fz = f(z / ZN)
        return doubleArrayOf(116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz))
    }

    /** Renvoie null si la couleur sort du gamut sRGB. */
    fun toArgbOrNull(l: Double, a: Double, b: Double): Int? {
        val rgb = linearRgb(l, a, b)
        if (rgb.any { it < -1e-4 || it > 1 + 1e-4 }) return null
        return pack(rgb)
    }

    fun toArgbClamped(l: Double, a: Double, b: Double): Int = pack(linearRgb(l, a, b))

    private fun linearRgb(l: Double, a: Double, b: Double): DoubleArray {
        val fy = (l + 16) / 116
        val fx = fy + a / 500
        val fz = fy - b / 200
        val x = XN * fInv(fx)
        val y = YN * fInv(fy)
        val z = ZN * fInv(fz)
        return doubleArrayOf(
            3.2406 * x - 1.5372 * y - 0.4986 * z,
            -0.9689 * x + 1.8758 * y + 0.0415 * z,
            0.0557 * x - 0.2040 * y + 1.0570 * z,
        )
    }

    private fun pack(rgb: DoubleArray): Int {
        val c = rgb.map { (fromLinear(it.coerceIn(0.0, 1.0)) * 255).roundToInt().coerceIn(0, 255) }
        return (0xFF shl 24) or (c[0] shl 16) or (c[1] shl 8) or c[2]
    }

    private const val EPS = 216.0 / 24389.0
    private const val KAPPA = 24389.0 / 27.0

    private fun f(t: Double) = if (t > EPS) cbrt(t) else (KAPPA * t + 16) / 116
    private fun fInv(t: Double): Double {
        val t3 = t * t * t
        return if (t3 > EPS) t3 else (116 * t - 16) / KAPPA
    }
}
