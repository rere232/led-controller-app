package fr.ledlibre.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashLogTest {
    @get:Rule val tmp = TemporaryFolder()

    private var now = 1_000L
    private val log by lazy { CrashLog(tmp.newFolder("crashes")) { now } }

    @Test fun records_header_and_stack_trace() {
        log.record(IllegalStateException("boum"), "LED Libre 0.6.0")
        val r = log.list().single()
        assertEquals(1_000L, r.timeMillis)
        assertEquals("java.lang.IllegalStateException: boum", r.summary)
        val text = log.read(r)
        assertTrue(text.startsWith("LED Libre 0.6.0\n\n"))
        assertTrue(text.contains("CrashLogTest"))
    }

    @Test fun keeps_only_the_most_recent_reports() {
        repeat(CrashLog.MAX_REPORTS + 3) {
            now = 1_000L + it
            log.record(RuntimeException("n$it"), "h")
        }
        val reports = log.list()
        assertEquals(CrashLog.MAX_REPORTS, reports.size)
        assertEquals("java.lang.RuntimeException: n${CrashLog.MAX_REPORTS + 2}", reports.first().summary)
    }

    @Test fun clear_removes_everything() {
        log.record(RuntimeException(), "h")
        log.clear()
        assertTrue(log.list().isEmpty())
    }

    @Test fun handler_records_then_lets_android_handle_the_crash() {
        var forwarded: Throwable? = null
        val error = RuntimeException("x")
        log.handler({ "h" }, { _, e -> forwarded = e }).uncaughtException(Thread.currentThread(), error)
        assertSame(error, forwarded)
        assertTrue(log.read(log.list().single()).contains("Thread: "))
    }

    @Test fun huge_reports_are_truncated() {
        log.record(RuntimeException("x".repeat(CrashLog.MAX_CHARS * 2)), "h")
        assertEquals(CrashLog.MAX_CHARS, log.read(log.list().single()).length)
    }
}
