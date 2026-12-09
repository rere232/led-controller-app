package fr.ledlibre.screen

import fr.ledlibre.protocol.Rgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenColorTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun uniform_screen_gives_its_color() {
        assertEquals(Rgb(200, 30, 10), ScreenColor.dominant(IntArray(100) { argb(200, 30, 10) }))
    }

    @Test fun black_screen_gives_black() {
        assertEquals(Rgb(0, 0, 0), ScreenColor.dominant(IntArray(100) { argb(5, 5, 5) }))
    }

    @Test fun letterbox_bars_are_ignored() {
        // 60 % de bandes noires, 40 % d'image bleue : le ruban est bleu, pas bleu nuit.
        val pixels = IntArray(100) { if (it < 60) argb(0, 0, 0) else argb(20, 60, 230) }
        assertEquals(Rgb(20, 60, 230), ScreenColor.dominant(pixels))
    }

    @Test fun vivid_colors_outweigh_grey() {
        // Moitié gris moyen, moitié rouge vif : le rouge domine nettement.
        val pixels = IntArray(100) { if (it % 2 == 0) argb(128, 128, 128) else argb(230, 20, 20) }
        val c = ScreenColor.dominant(pixels)
        assertTrue("$c", c.r > 200 && c.g < 70 && c.b < 70)
    }

    @Test fun white_scene_stays_white() {
        assertEquals(Rgb(240, 240, 240), ScreenColor.dominant(IntArray(10) { argb(240, 240, 240) }))
    }

    @Test fun rgba_rows_with_padding_are_read_correctly() {
        // 2×2 pixels, lignes de 12 octets (4 octets de remplissage).
        val bytes = byteArrayOf(
            10, 20, 30, -1, 40, 50, 60, -1, 0, 0, 0, 0,
            70, 80, 90, -1, 100, 110, 120, -1, 0, 0, 0, 0
        )
        val px = ScreenColor.fromRgba(bytes, 2, 2, rowStride = 12)
        assertEquals(listOf(argb(10, 20, 30), argb(40, 50, 60), argb(70, 80, 90), argb(100, 110, 120)), px.toList())
    }

    @Test fun smoother_moves_progressively() {
        val s = ColorSmoother(0.5f)
        assertEquals(Rgb(0, 0, 0), s.next(Rgb(0, 0, 0)))
        assertEquals(Rgb(100, 0, 0), s.next(Rgb(200, 0, 0)))
        assertEquals(Rgb(150, 0, 0), s.next(Rgb(200, 0, 0)))
    }
}
