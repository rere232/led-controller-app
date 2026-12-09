package fr.ledlibre.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectPolicyTest {

    /** Enchaîne les décisions pour une suite d'échecs avec le même code. */
    private fun delays(code: Int, failures: Int): List<Long> {
        var quick = 0
        var attempt = 0
        return (1..failures).map {
            val d = ReconnectPolicy.after(code, quick, attempt)
            quick = d.nextQuickRetries
            attempt = d.nextAttempt
            d.delayMs
        }
    }

    @Test fun gatt_133_retries_quickly_three_times_then_backs_off() =
        assertEquals(listOf(600L, 600L, 600L, 1_000L, 600L, 600L, 600L, 2_000L), delays(133, 8))

    @Test fun other_errors_back_off() =
        assertEquals(listOf(1_000L, 2_000L, 5_000L, 10_000L, 30_000L, 30_000L), delays(8, 6))

    @Test fun unreachable_after_repeated_failures_with_nothing_else_connected() {
        assertFalse(ReconnectPolicy.looksUnreachable(attempt = 1, othersConnected = 0))
        assertTrue(ReconnectPolicy.looksUnreachable(attempt = 2, othersConnected = 0))
        assertFalse(ReconnectPolicy.looksUnreachable(attempt = 5, othersConnected = 1))
    }

    @Test fun connection_limit_suspected_only_with_others_connected() {
        assertTrue(ReconnectPolicy.looksLikeConnectionLimit(133, othersConnected = 2))
        assertFalse(ReconnectPolicy.looksLikeConnectionLimit(133, othersConnected = 0))
        assertFalse(ReconnectPolicy.looksLikeConnectionLimit(19, othersConnected = 3))
    }
}
