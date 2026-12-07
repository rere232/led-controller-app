package fr.ledlibre.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorMathTest {

    @Test fun primaries() {
        assertEquals(Rgb(255, 0, 0), ColorMath.hsvToRgb(0f, 1f, 1f))
        assertEquals(Rgb(0, 255, 0), ColorMath.hsvToRgb(1f / 3f, 1f, 1f))
        assertEquals(Rgb(0, 0, 255), ColorMath.hsvToRgb(2f / 3f, 1f, 1f))
    }

    @Test fun secondaries() {
        assertEquals(Rgb(255, 255, 0), ColorMath.hsvToRgb(1f / 6f, 1f, 1f))
        assertEquals(Rgb(0, 255, 255), ColorMath.hsvToRgb(0.5f, 1f, 1f))
        assertEquals(Rgb(255, 0, 255), ColorMath.hsvToRgb(5f / 6f, 1f, 1f))
    }

    @Test fun zero_saturation_is_gray() {
        assertEquals(Rgb(255, 255, 255), ColorMath.hsvToRgb(0.4f, 0f, 1f))
        assertEquals(Rgb(128, 128, 128), ColorMath.hsvToRgb(0.4f, 0f, 0.5f))
    }

    @Test fun zero_value_is_black() = assertEquals(Rgb(0, 0, 0), ColorMath.hsvToRgb(0.7f, 1f, 0f))

    @Test fun hue_one_wraps_like_v1() {
        // La v1 bornait la teinte à 359.99° : h = 1 donne un rouge, pas un magenta.
        val c = ColorMath.hsvToRgb(1f, 1f, 1f)
        assertEquals(255, c.r)
        assertEquals(0, c.g)
    }

    @Test fun orange() = assertEquals(Rgb(255, 122, 0), ColorMath.hsvToRgb(0.08f, 1f, 1f))

    @Test fun out_of_range_inputs_are_clamped() =
        assertEquals(Rgb(255, 0, 0), ColorMath.hsvToRgb(-0.5f, 2f, 3f))

    @Test fun lerp() {
        assertEquals(10f, ColorMath.lerp(10f, 20f, 0f))
        assertEquals(15f, ColorMath.lerp(10f, 20f, 0.5f))
        assertEquals(20f, ColorMath.lerp(10f, 20f, 1f))
    }
}
