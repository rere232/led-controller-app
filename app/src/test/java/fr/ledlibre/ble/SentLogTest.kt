package fr.ledlibre.ble

import org.junit.Assert.assertEquals
import org.junit.Test

class SentLogTest {

    private fun frame(i: Int) = SentFrame(i.toLong(), "color", "69 96", written = true)

    @Test fun keeps_order() {
        val log = emptyList<SentFrame>().appendCapped(frame(1)).appendCapped(frame(2))
        assertEquals(listOf(1L, 2L), log.map { it.timeMillis })
    }

    @Test fun drops_oldest_beyond_capacity() {
        var log = emptyList<SentFrame>()
        repeat(SENT_LOG_SIZE + 5) { log = log.appendCapped(frame(it)) }
        assertEquals(SENT_LOG_SIZE, log.size)
        assertEquals(5L, log.first().timeMillis)
        assertEquals((SENT_LOG_SIZE + 4).toLong(), log.last().timeMillis)
    }
}
