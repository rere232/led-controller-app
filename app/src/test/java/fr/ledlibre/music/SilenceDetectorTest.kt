package fr.ledlibre.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SilenceDetectorTest {
    private val rate = 44_100
    private val n = 1024
    private fun silence() = FloatArray(n)
    private fun tone() = FloatArray(n) { (0.5 * sin(2 * PI * 440 * it / rate)).toFloat() }

    @Test fun flat_signal_is_reported_after_four_seconds() {
        val d = SilenceDetector(rate)
        val framesFor4s = (rate * 4 / n) + 1
        repeat(framesFor4s - 2) { assertFalse(d.feed(silence())) }
        repeat(2) { d.feed(silence()) }
        assertTrue(d.feed(silence()))
    }

    @Test fun any_sound_resets_the_counter() {
        val d = SilenceDetector(rate, silentSeconds = 1f)
        repeat(100) { d.feed(silence()) }
        assertFalse(d.feed(tone()))
        assertFalse(d.feed(silence()))
    }

    @Test fun visualizer_quantization_noise_counts_as_silence() {
        val d = SilenceDetector(rate, silentSeconds = 0.1f)
        val noise = FloatArray(n) { if (it % 2 == 0) 1 / 128f * 0.5f else 0f }
        repeat(10) { d.feed(noise) }
        assertTrue(d.feed(noise))
    }
}
