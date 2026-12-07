package fr.ledlibre.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SchemeGeneratorTest {

    private val sources = mapOf(
        "Néon" to PaletteSources.NEON,
        "Océan" to PaletteSources.OCEAN,
        "Forêt" to PaletteSources.FOREST,
        "Coucher de soleil" to PaletteSources.SUNSET,
        "Monochrome" to PaletteSources.MONOCHROME,
        // Accents perso extrêmes : la roue peut donner n'importe quoi.
        "jaune pur" to 0xFFFFFF00.toInt(),
        "bleu pur" to 0xFF0000FF.toInt(),
        "blanc" to 0xFFFFFFFF.toInt(),
        "noir" to 0xFF000000.toInt(),
    )

    private data class Variant(val name: String, val dark: Boolean, val amoled: Boolean, val high: Boolean)

    private val variants = listOf(
        Variant("clair", false, false, false),
        Variant("clair contrasté", false, false, true),
        Variant("sombre", true, false, false),
        Variant("sombre contrasté", true, false, true),
        Variant("AMOLED", true, true, false),
        Variant("AMOLED contrasté", true, true, true),
    )

    private fun SchemeColors.textPairs() = mapOf(
        "onPrimary/primary" to (onPrimary to primary),
        "onPrimaryContainer/primaryContainer" to (onPrimaryContainer to primaryContainer),
        "onSecondaryContainer/secondaryContainer" to (onSecondaryContainer to secondaryContainer),
        "onTertiaryContainer/tertiaryContainer" to (onTertiaryContainer to tertiaryContainer),
        "onError/error" to (onError to error),
        "onBackground/background" to (onBackground to background),
        "onSurface/surface" to (onSurface to surface),
        "onSurfaceVariant/surface" to (onSurfaceVariant to surface),
        "onSurfaceVariant/surfaceVariant" to (onSurfaceVariant to surfaceVariant),
        "onSurface/surfaceContainerHighest" to (onSurface to surfaceContainerHighest),
        "primary/surface" to (primary to surface),
        "error/surface" to (error to surface),
        "inverseOnSurface/inverseSurface" to (inverseOnSurface to inverseSurface),
    )

    @Test fun every_palette_meets_wcag_aa() {
        val failures = mutableListOf<String>()
        for ((name, src) in sources) for (v in variants) {
            val s = SchemeGenerator.generate(src, v.dark, v.amoled, v.high)
            val minText = if (v.high) 7.0 else 4.5
            for ((pair, colors) in s.textPairs()) {
                val c = SchemeGenerator.contrast(colors.first, colors.second)
                if (c < minText) failures += "$name ${v.name} $pair = %.2f".format(c)
            }
            // Éléments non textuels (contours de champs, boutons) : 3:1.
            val outline = SchemeGenerator.contrast(s.outline, s.surface)
            if (outline < 3.0) failures += "$name ${v.name} outline/surface = %.2f".format(outline)
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun amoled_background_is_pure_black() {
        val s = SchemeGenerator.generate(PaletteSources.OCEAN, dark = true, amoled = true)
        assertEquals(0xFF000000.toInt(), s.background)
        assertEquals(0xFF000000.toInt(), s.surface)
    }

    @Test fun dark_is_darker_than_light() {
        val light = SchemeGenerator.generate(PaletteSources.FOREST, dark = false)
        val dark = SchemeGenerator.generate(PaletteSources.FOREST, dark = true)
        assertTrue(Lab.relativeLuminance(dark.surface) < Lab.relativeLuminance(light.surface))
    }

    @Test fun monochrome_is_gray() {
        val s = SchemeGenerator.generate(PaletteSources.MONOCHROME, dark = false)
        for (c in listOf(s.primary, s.secondary, s.tertiary, s.surface, s.outline)) {
            val r = c shr 16 and 0xFF
            val g = c shr 8 and 0xFF
            val b = c and 0xFF
            assertTrue("%08X".format(c), maxOf(r, g, b) - minOf(r, g, b) <= 2)
        }
    }

    @Test fun palette_keeps_source_hue() {
        // Le primaire de Forêt reste vert, celui d'Océan reste bleu.
        val forest = SchemeGenerator.generate(PaletteSources.FOREST, dark = false).primary
        assertTrue((forest shr 8 and 0xFF) > (forest shr 16 and 0xFF))
        val ocean = SchemeGenerator.generate(PaletteSources.OCEAN, dark = false).primary
        assertTrue((ocean and 0xFF) > (ocean shr 16 and 0xFF))
    }

    @Test fun lab_round_trip() {
        for (argb in listOf(0xFF123456.toInt(), 0xFFFF8800.toInt(), 0xFF00FF00.toInt(), 0xFF7F7F7F.toInt())) {
            val lab = Lab.fromArgb(argb)
            assertEquals("%08X".format(argb), argb, Lab.toArgbClamped(lab[0], lab[1], lab[2]))
        }
    }

    @Test fun tone_extremes() {
        val p = TonalPalette(0.0, 50.0)
        assertEquals(0xFF000000.toInt(), p.tone(0))
        assertEquals(0xFFFFFFFF.toInt(), p.tone(100))
    }

    @Test fun contrast_black_white_is_21() =
        assertEquals(21.0, SchemeGenerator.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
}
