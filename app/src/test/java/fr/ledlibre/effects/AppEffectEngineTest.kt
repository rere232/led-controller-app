package fr.ledlibre.effects

import fr.ledlibre.protocol.Rgb
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Moteur d'effets maison, sur horloge simulée : 1 s de test ne prend que quelques ms. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppEffectEngineTest {

    private fun TestScope.record(
        effect: AppEffect,
        durationMs: Long,
        params: LiveParams = LiveParams(hue = 0f, sat = 1f, bri = 1f, speed = 10),
        favorites: List<Rgb> = emptyList(),
    ): List<Rgb> {
        val out = mutableListOf<Rgb>()
        val job = launch { AppEffectEngine(Random(42)).run(effect, favorites, { params }, { out += it }) }
        runCurrent()
        advanceTimeBy(durationMs)
        job.cancel()
        return out
    }

    @Test fun breathe_sends_25_frames_per_second() = runTest {
        val frames = record(AppEffect.BREATHE, 1_000)
        assertEquals(25, frames.size)
    }

    @Test fun breathe_follows_hue_and_brightness() = runTest {
        val frames = record(AppEffect.BREATHE, 2_000, LiveParams(hue = 2f / 3f, sat = 1f, bri = 1f, speed = 10))
        // Bleu pur : rouge et vert restent à 0, le bleu monte puis redescend.
        assertTrue(frames.all { it.r == 0 && it.g == 0 })
        assertTrue(frames.maxOf { it.b } > 240)
        assertTrue(frames.first().b < 30)
    }

    @Test fun zero_brightness_sends_black() = runTest {
        for (e in AppEffect.entries) {
            val frames = record(e, 1_500, LiveParams(0.3f, 1f, bri = 0f, speed = 10), listOf(Rgb(255, 0, 0)))
            assertTrue("$e", frames.isNotEmpty())
            assertTrue("$e", frames.all { it == Rgb(0, 0, 0) })
        }
    }

    @Test fun rainbow_turns_once_in_4_seconds_at_full_speed() = runTest {
        val frames = record(AppEffect.RAINBOW, 4_000)
        assertEquals(100, frames.size)
        // Au tiers du tour : vert dominant ; aux deux tiers : bleu dominant.
        val third = frames[33]
        assertTrue(third.g > third.r && third.g > third.b)
        val twoThirds = frames[66]
        assertTrue(twoThirds.b > twoThirds.r && twoThirds.b > twoThirds.g)
    }

    @Test fun favorites_fades_from_first_to_second_color() = runTest {
        // Vitesse 10 : transition de 1 s, soit 25 pas + 1.
        val frames = record(AppEffect.FAVORITES, 1_040, favorites = listOf(Rgb(255, 0, 0), Rgb(0, 0, 255)))
        assertEquals(Rgb(255, 0, 0), frames.first())
        assertEquals(Rgb(0, 0, 255), frames.last())
        assertEquals(26, frames.size)
    }

    @Test fun candle_is_warm_and_flickers() = runTest {
        val frames = record(AppEffect.CANDLE, 5_000)
        assertTrue(frames.size > 20)
        assertTrue(frames.all { it.r >= it.g * 3 && it.b <= 10 })
        assertTrue(frames.map { it.r }.distinct().size > 5)
    }
}
