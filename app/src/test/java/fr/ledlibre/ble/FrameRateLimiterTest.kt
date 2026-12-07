package fr.ledlibre.ble

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FrameRateLimiterTest {

    @Test fun never_more_than_30_frames_per_second() = runTest {
        val limiter = FrameRateLimiter(now = { currentTime })
        val times = mutableListOf<Long>()
        repeat(100) {
            limiter.awaitSlot(); limiter.markSent()
            times += currentTime
        }
        val perSecond = times.groupingBy { it / 1000 }.eachCount().values.max()
        assertTrue("$perSecond trames dans une seconde", perSecond <= 30)
        times.zipWithNext().forEach { (a, b) -> assertTrue(b - a >= FrameRateLimiter.MIN_INTERVAL_MS) }
    }

    @Test fun first_frame_is_immediate() = runTest {
        val limiter = FrameRateLimiter(now = { currentTime })
        limiter.awaitSlot(); limiter.markSent()
        assertEquals(0L, currentTime)
    }

    @Test fun no_wait_when_frames_are_already_spaced() = runTest {
        val limiter = FrameRateLimiter(now = { currentTime })
        limiter.awaitSlot(); limiter.markSent()
        delay(100)
        limiter.awaitSlot(); limiter.markSent()
        assertEquals(100L, currentTime)
    }
}
