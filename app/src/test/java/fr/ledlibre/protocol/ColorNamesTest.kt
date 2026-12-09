package fr.ledlibre.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorNamesTest {
    private fun name(r: Int, g: Int, b: Int) = ColorNames.of(Rgb(r, g, b))

    @Test fun primaries_are_vivid() {
        assertEquals(ColorName(HueName.RED, ToneName.VIVID), name(255, 0, 0))
        assertEquals(ColorName(HueName.GREEN, ToneName.VIVID), name(0, 255, 0))
        assertEquals(ColorName(HueName.BLUE, ToneName.VIVID), name(0, 0, 255))
    }

    @Test fun secondaries_and_in_betweens() {
        assertEquals(HueName.YELLOW, name(255, 255, 0).hue)
        assertEquals(HueName.CYAN, name(0, 255, 255).hue)
        assertEquals(HueName.MAGENTA, name(255, 0, 255).hue)
        assertEquals(HueName.ORANGE, name(255, 128, 0).hue)
        assertEquals(HueName.PURPLE, name(128, 0, 255).hue)
    }

    @Test fun neutrals() {
        assertEquals(ColorName(HueName.WHITE, ToneName.NONE), name(255, 255, 255))
        assertEquals(ColorName(HueName.BLACK, ToneName.NONE), name(5, 5, 5))
        assertEquals(ColorName(HueName.GRAY, ToneName.NONE), name(140, 140, 140))
        assertEquals(ColorName(HueName.GRAY, ToneName.DARK), name(60, 60, 60))
        assertEquals(ColorName(HueName.GRAY, ToneName.LIGHT), name(200, 200, 200))
    }

    @Test fun tones() {
        assertEquals(ColorName(HueName.BLUE, ToneName.DARK), name(0, 0, 90))
        assertEquals(ColorName(HueName.GREEN, ToneName.PALE), name(170, 255, 170))
        assertEquals(ColorName(HueName.PINK, ToneName.PALE), name(255, 170, 230))
    }

    @Test fun every_color_gets_a_name() {
        for (r in 0..255 step 17) for (g in 0..255 step 17) for (b in 0..255 step 17) name(r, g, b)
    }
}
