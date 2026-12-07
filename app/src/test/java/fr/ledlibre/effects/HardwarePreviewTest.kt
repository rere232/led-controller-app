package fr.ledlibre.effects

import fr.ledlibre.protocol.EffectFamily
import fr.ledlibre.protocol.Rgb
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwarePreviewTest {

    private fun colors(e: StepEffect) = (0 until e.durationMs.toInt() step 20).mapNotNull { e.frameAt(it.toLong()) }.toSet()

    @Test fun every_effect_has_a_preview() {
        for (f in EffectFamily.entries) for (id in 0 until f.count) {
            val e = HardwarePreview.of(f, id, 5)
            assertTrue("$f $id", e.steps.isNotEmpty() && e.durationMs > 0)
        }
    }

    @Test fun strobes_blink_to_black() {
        for (id in 12..19) assertTrue("$id", Rgb(0, 0, 0) in colors(HardwarePreview.of(EffectFamily.A, id, 5)))
    }

    @Test fun red_fade_is_red_only() {
        assertTrue(colors(HardwarePreview.of(EffectFamily.A, 1, 5)).all { it.g == 0 && it.b == 0 })
    }

    @Test fun faster_speed_gives_shorter_cycle() {
        assertTrue(HardwarePreview.of(EffectFamily.A, 0, 10).durationMs < HardwarePreview.of(EffectFamily.A, 0, 1).durationMs)
    }
}
