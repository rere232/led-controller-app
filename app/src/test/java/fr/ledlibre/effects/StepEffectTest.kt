package fr.ledlibre.effects

import fr.ledlibre.protocol.ColorInput
import fr.ledlibre.protocol.Rgb
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class StepEffectTest {

    private val red = Rgb(255, 0, 0)
    private val blue = Rgb(0, 0, 255)

    @Test fun curves() {
        assertEquals(0.5f, Curve.LINEAR.apply(0.5f))
        assertEquals(0.5f, Curve.EASE.apply(0.5f))
        assertEquals(0.15625f, Curve.EASE.apply(0.25f))
        assertEquals(0f, Curve.STEP.apply(0f))
        assertEquals(1f, Curve.STEP.apply(0.01f))
        assertEquals(1f, Curve.LINEAR.apply(3f))
    }

    @Test fun loop_transitions_and_holds() {
        val e = StepEffect("t", listOf(EffectStep(red, 1_000, 500), EffectStep(blue, 1_000, 500)))
        assertEquals(3_000, e.durationMs)
        // La 1re transition part de la dernière couleur (bleu) en boucle.
        assertEquals(blue, e.frameAt(0))
        assertEquals(Rgb(128, 0, 128), e.frameAt(500))
        assertEquals(red, e.frameAt(1_200))
        assertEquals(Rgb(128, 0, 128), e.frameAt(2_000))
        assertEquals(blue, e.frameAt(2_900))
        // Boucle
        assertEquals(e.frameAt(500), e.frameAt(3_500))
    }

    @Test fun once_starts_on_first_color_and_ends() {
        val e = StepEffect("t", listOf(EffectStep(red, 1_000), EffectStep(blue, 1_000)), loop = false)
        assertEquals(red, e.frameAt(0))
        assertEquals(red, e.frameAt(999))
        assertEquals(Rgb(128, 0, 128), e.frameAt(1_500))
        assertNull(e.frameAt(2_000))
        assertEquals(blue, e.lastColor)
    }

    @Test fun step_curve_jumps() {
        val e = StepEffect("t", listOf(EffectStep(red, 1_000, curve = Curve.STEP), EffectStep(blue, 1_000, curve = Curve.STEP)))
        assertEquals(red, e.frameAt(10))
        assertEquals(blue, e.frameAt(1_010))
    }

    @Test fun empty_or_instant_effects() {
        assertNull(StepEffect("t", emptyList()).frameAt(0))
        assertEquals(blue, StepEffect("t", listOf(EffectStep(red, 0), EffectStep(blue, 0))).frameAt(1234))
    }

    @Test fun sunrise_lasts_its_duration_and_gets_brighter() = runTest {
        val out = mutableListOf<Rgb>()
        val job = launch {
            AppEffectEngine(Random(1)).runSteps(BuiltInSteps.sunrise(5), { LiveParams(0f, 1f, 1f, 5) }) { out += it }
        }
        advanceUntilIdle()
        assertTrue(job.isCompleted)
        assertEquals(5 * 60_000L, currentTime)
        assertEquals(Rgb(8, 0, 0), out.first())
        assertEquals(Rgb(255, 180, 107), out.last())
        val luminance = out.map { it.r + it.g + it.b }
        assertTrue(luminance.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test fun sunset_ends_dark() {
        val e = BuiltInSteps.sunset(60)
        assertEquals(60 * 60_000L, e.durationMs)
        assertEquals(Rgb(0, 0, 0), e.lastColor)
    }

    @Test fun sun_duration_is_bounded() {
        assertEquals(5 * 60_000L, BuiltInSteps.sunrise(1).durationMs)
        assertEquals(60 * 60_000L, BuiltInSteps.sunrise(600).durationMs)
    }

    private fun record(effect: AppEffect, ms: Long, speed: Int = 5): List<Rgb> {
        val out = mutableListOf<Rgb>()
        runTest {
            val job = launch { AppEffectEngine(Random(7)).run(effect, emptyList(), { LiveParams(0f, 1f, 1f, speed) }, { out += it }) }
            runCurrent()
            advanceTimeBy(ms)
            job.cancel()
        }
        return out
    }

    @Test fun police_is_only_red_blue_or_black() {
        val frames = record(AppEffect.POLICE, 5_000, speed = 10)
        assertTrue(frames.all { it == Rgb(255, 0, 0) || it == Rgb(0, 0, 255) || it == Rgb(0, 0, 0) })
        assertTrue(frames.contains(Rgb(255, 0, 0)) && frames.contains(Rgb(0, 0, 255)))
    }

    @Test fun fireplace_is_warm_and_moving() {
        val frames = record(AppEffect.FIREPLACE, 10_000)
        assertTrue(frames.size > 50)
        assertTrue(frames.all { it.r >= it.g && it.b <= 5 })
        assertTrue(frames.map { it.r }.distinct().size > 10)
    }

    @Test fun aurora_stays_between_green_and_purple() {
        val frames = record(AppEffect.AURORA, 40_000)
        frames.forEach {
            val h = ColorInput.rgbToHsv(it).h
            assertTrue("teinte $h", h in 0.28f..0.83f)
        }
    }

    @Test fun once_effects_are_flagged() {
        assertTrue(AppEffect.SUNRISE.playsOnce)
        assertTrue(AppEffect.SUNSET.playsOnce)
        assertTrue(AppEffect.entries.count { it.playsOnce } == 2)
    }
}
