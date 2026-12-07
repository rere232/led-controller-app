package fr.ledlibre.music

import fr.ledlibre.protocol.ColorInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

class MusicAnalyzerTest {
    private val rate = 44_100
    private val n = MusicAnalyzer.FRAME_SIZE

    private fun sine(freq: Double, amp: Double = 0.8, offset: Int = 0) =
        FloatArray(n) { (amp * sin(2 * PI * freq * (it + offset) / rate)).toFloat() }

    @Test fun fft_finds_the_right_bin() {
        val freq = 43 * rate.toDouble() / n // tombe pile sur la case 43
        val re = DoubleArray(n) { sin(2 * PI * freq * it / rate) }
        val im = DoubleArray(n)
        MusicAnalyzer.fft(re, im)
        val peak = (1 until n / 2).maxBy { hypot(re[it], im[it]) }
        assertEquals(43, peak)
    }

    @Test fun bass_tone_lands_in_bass_band() {
        val e = MusicAnalyzer(rate).bandEnergies(sine(80.0))
        assertEquals(0, e.indices.maxBy { e[it] })
    }

    @Test fun treble_tone_lands_in_treble_band() {
        val e = MusicAnalyzer(rate).bandEnergies(sine(8_000.0))
        assertEquals(4, e.indices.maxBy { e[it] })
    }

    @Test fun bass_hits_make_it_bright_and_silence_dims() {
        val a = MusicAnalyzer(rate)
        val s = MusicSettings(smoothing = 0f)
        var loud = a.process(sine(80.0), s, 1f)
        repeat(5) { loud = a.process(sine(80.0, offset = it * n), s, 1f) }
        assertTrue("fort : $loud", ColorInput.rgbToHsv(loud).v > 0.9f)
        var quiet = loud
        repeat(5) { quiet = a.process(FloatArray(n), s, 1f) }
        assertTrue("silence : $quiet", ColorInput.rgbToHsv(quiet).v < 0.1f)
    }

    @Test fun brightness_respects_app_slider() {
        val a = MusicAnalyzer(rate)
        var c = a.process(sine(80.0), MusicSettings(smoothing = 0f), 0.5f)
        repeat(5) { c = a.process(sine(80.0), MusicSettings(smoothing = 0f), 0.5f) }
        assertTrue(ColorInput.rgbToHsv(c).v <= 0.51f)
    }

    @Test fun dominant_band_sets_hue_within_palette() {
        for (p in MusicPalette.entries) for (f in listOf(80.0, 300.0, 1_000.0, 3_000.0, 8_000.0)) {
            val a = MusicAnalyzer(rate)
            var c = a.process(sine(f), MusicSettings(smoothing = 0f, palette = p), 1f)
            repeat(3) { c = a.process(sine(f), MusicSettings(smoothing = 0f, palette = p), 1f) }
            val h = ColorInput.rgbToHsv(c).h
            assertTrue("$p $f Hz → $h", h >= p.hueFrom - 0.02f && h <= p.hueTo + 0.02f)
        }
    }

    @Test fun low_and_high_tones_get_different_hues() {
        fun hueOf(f: Double): Float {
            val a = MusicAnalyzer(rate)
            var c = a.process(sine(f), MusicSettings(smoothing = 0f), 1f)
            repeat(3) { c = a.process(sine(f), MusicSettings(smoothing = 0f), 1f) }
            return ColorInput.rgbToHsv(c).h
        }
        assertTrue(hueOf(8_000.0) - hueOf(80.0) > 0.5f)
    }

    @Test fun pcm_conversion() {
        val f = MusicAnalyzer.toFloats(shortArrayOf(0, 16384, -32768))
        assertEquals(0f, f[0])
        assertEquals(0.5f, f[1])
        assertEquals(-1f, f[2])
    }
}
