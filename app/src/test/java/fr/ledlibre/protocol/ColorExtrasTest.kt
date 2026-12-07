package fr.ledlibre.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ColorExtrasTest {

    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    // ----- Nouvelles trames -----

    @Test fun family_b_effect_frame() =
        assertArrayEquals(hex("69 96 03 04 09 0A"), BjProtocol.effect(EffectFamily.B, 9, 10))

    @Test fun family_b_is_clamped_to_10_effects() =
        assertArrayEquals(hex("69 96 03 04 09 01"), BjProtocol.effect(EffectFamily.B, 15, 1))

    @Test fun family_a_matches_v1_frame() =
        assertArrayEquals(BjProtocol.effect(21, 3), BjProtocol.effect(EffectFamily.A, 21, 3))

    @Test fun power_on_with_color_frame() =
        assertArrayEquals(hex("69 96 06 01 01 FF 80 00 FF"), BjProtocol.powerOnWithColor(255, 128, 0))

    @Test fun families_total_32_effects() =
        assertEquals(32, EffectFamily.entries.sumOf { it.count })

    // ----- Conversions -----

    @Test fun rgb_to_hsv_primaries() {
        assertEquals(Hsv(0f, 1f, 1f), ColorInput.rgbToHsv(Rgb(255, 0, 0)))
        assertEquals(1f / 3f, ColorInput.rgbToHsv(Rgb(0, 255, 0)).h, 1e-4f)
        assertEquals(2f / 3f, ColorInput.rgbToHsv(Rgb(0, 0, 255)).h, 1e-4f)
        assertEquals(Hsv(0f, 0f, 0f), ColorInput.rgbToHsv(Rgb(0, 0, 0)))
    }

    @Test fun rgb_hsv_round_trip() {
        for (c in listOf(Rgb(255, 128, 0), Rgb(12, 200, 99), Rgb(77, 77, 200), Rgb(255, 255, 255), Rgb(1, 2, 3))) {
            val hsv = ColorInput.rgbToHsv(c)
            val back = ColorMath.hsvToRgb(hsv.h, hsv.s, hsv.v)
            assertTrue("$c → $back", abs(c.r - back.r) <= 1 && abs(c.g - back.g) <= 1 && abs(c.b - back.b) <= 1)
        }
    }

    @Test fun kelvin_warm_and_cold() {
        assertEquals(Rgb(255, 167, 87), ColorInput.kelvinToRgb(2700))
        assertEquals(Rgb(255, 254, 250), ColorInput.kelvinToRgb(6500))
    }

    @Test fun kelvin_is_clamped() {
        assertEquals(ColorInput.kelvinToRgb(2700), ColorInput.kelvinToRgb(1000))
        assertEquals(ColorInput.kelvinToRgb(6500), ColorInput.kelvinToRgb(9000))
    }

    @Test fun kelvin_gets_bluer_when_colder() {
        val warm = ColorInput.kelvinToRgb(3000)
        val cold = ColorInput.kelvinToRgb(6000)
        assertTrue(cold.b > warm.b)
    }

    @Test fun hex_color() {
        assertEquals(Rgb(255, 128, 0), ColorInput.parseHex("#FF8000"))
        assertEquals(Rgb(255, 128, 0), ColorInput.parseHex(" ff8000 "))
        assertEquals(Rgb(255, 136, 0), ColorInput.parseHex("#f80"))
        assertNull(ColorInput.parseHex("#GG0000"))
        assertNull(ColorInput.parseHex("#12345"))
        assertEquals("#FF8000", ColorInput.formatHex(Rgb(255, 128, 0)))
    }

    // ----- Calibration -----

    @Test fun neutral_calibration_changes_nothing() {
        val c = Rgb(12, 34, 56)
        assertEquals(c, Calibration().apply(c))
        assertTrue(Calibration().isNeutral)
    }

    @Test fun factors_scale_each_channel() =
        assertEquals(Rgb(255, 204, 128), Calibration(r = 1f, g = 0.8f, b = 0.5f).apply(Rgb(255, 255, 255)))

    @Test fun factors_are_bounded_to_half() =
        assertEquals(Rgb(128, 255, 255), Calibration(r = 0.1f).apply(Rgb(255, 255, 255)))

    @Test fun channel_orders() {
        val c = Rgb(1, 2, 3)
        assertEquals(Rgb(1, 2, 3), Calibration(order = ChannelOrder.RGB).apply(c))
        assertEquals(Rgb(2, 1, 3), Calibration(order = ChannelOrder.GRB).apply(c))
        assertEquals(Rgb(3, 1, 2), Calibration(order = ChannelOrder.BRG).apply(c))
        assertEquals(Rgb(1, 3, 2), Calibration(order = ChannelOrder.RBG).apply(c))
        assertEquals(Rgb(2, 3, 1), Calibration(order = ChannelOrder.GBR).apply(c))
        assertEquals(Rgb(3, 2, 1), Calibration(order = ChannelOrder.BGR).apply(c))
    }

    @Test fun gamma_darkens_mid_tones_only() {
        val cal = Calibration(gamma = true)
        assertEquals(Rgb(0, 255, 56), cal.apply(Rgb(0, 255, 128)))
    }
}
