package fr.ledlibre.schedule

import fr.ledlibre.protocol.BjProtocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

class ScheduleTest {
    private val paris = ZoneId.of("Europe/Paris")

    // Lundi 7 décembre 2026, 10 h 00
    private val monday10h = ZonedDateTime.of(2026, 12, 7, 10, 0, 0, 0, paris)

    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    // ----- Trames -----

    @Test fun clock_frame() =
        assertArrayEquals(hex("69 96 06 07 6A 3B C1 00 01"), BjProtocol.setClock(0x6A3BC100, utcOffsetHours = 1))

    @Test fun schedule_frame() =
        assertArrayEquals(hex("69 96 06 05 00 9F 07 00 01"), BjProtocol.schedule(on = true, BjProtocol.scheduleDays(0x1F), 7, 0))

    @Test fun schedule_days_mask() {
        assertEquals(0xFF, BjProtocol.scheduleDays(0x7F))
        assertEquals(0x7F, BjProtocol.scheduleDays(0x7F, enabled = false))
    }

    // ----- Prochain déclenchement -----

    @Test fun later_today() = assertEquals(
        ZonedDateTime.of(2026, 12, 7, 18, 30, 0, 0, paris),
        NextTrigger.next(ScheduleRule(hour = 18, minute = 30), monday10h),
    )

    @Test fun already_passed_today_goes_to_tomorrow() = assertEquals(
        ZonedDateTime.of(2026, 12, 8, 7, 0, 0, 0, paris),
        NextTrigger.next(ScheduleRule(hour = 7, minute = 0), monday10h),
    )

    @Test fun exactly_now_is_not_next() = assertEquals(
        ZonedDateTime.of(2026, 12, 8, 10, 0, 0, 0, paris),
        NextTrigger.next(ScheduleRule(hour = 10, minute = 0), monday10h),
    )

    @Test fun weekdays_skip_the_weekend() {
        val friday20h = ZonedDateTime.of(2026, 12, 11, 20, 0, 0, 0, paris)
        assertEquals(
            ZonedDateTime.of(2026, 12, 14, 7, 0, 0, 0, paris),
            NextTrigger.next(ScheduleRule(hour = 7, daysMask = ScheduleRule.WEEKDAYS), friday20h),
        )
    }

    @Test fun only_sunday() {
        val sunday = 1 shl 6
        assertEquals(
            ZonedDateTime.of(2026, 12, 13, 9, 0, 0, 0, paris),
            NextTrigger.next(ScheduleRule(hour = 9, daysMask = sunday), monday10h),
        )
    }

    @Test fun disabled_has_no_trigger() = assertNull(NextTrigger.next(ScheduleRule(enabled = false), monday10h))

    @Test fun wake_starts_before_the_time() = assertEquals(
        ZonedDateTime.of(2026, 12, 8, 6, 30, 0, 0, paris),
        NextTrigger.next(ScheduleRule(hour = 7, action = ScheduleAction.Wake(30)), monday10h),
    )

    @Test fun wake_crossing_midnight() = assertEquals(
        ZonedDateTime.of(2026, 12, 7, 23, 40, 0, 0, paris),
        NextTrigger.next(ScheduleRule(hour = 0, minute = 10, action = ScheduleAction.Wake(30)), monday10h),
    )

    @Test fun daylight_saving_day_keeps_wall_clock_time() {
        // Passage à l'heure d'été le dimanche 29 mars 2026.
        val saturday = ZonedDateTime.of(2026, 3, 28, 12, 0, 0, 0, paris)
        val next = NextTrigger.next(ScheduleRule(hour = 7), saturday)!!
        assertEquals(LocalTime.of(7, 0), next.toLocalTime())
        assertEquals(29, next.dayOfMonth)
    }

    @Test fun sunset_rule_uses_computed_time_plus_offset() {
        val rule = ScheduleRule(atSunset = true, offsetMinutes = -15)
        val next = NextTrigger.next(rule, monday10h) { LocalTime.of(16, 54) }
        assertEquals(ZonedDateTime.of(2026, 12, 7, 16, 39, 0, 0, paris), next)
    }

    @Test fun controller_only_does_fixed_on_off() {
        assertTrue(ScheduleRule(action = ScheduleAction.PowerOn).controllerCompatible)
        assertTrue(!ScheduleRule(action = ScheduleAction.Wake(20)).controllerCompatible)
        assertTrue(!ScheduleRule(atSunset = true).controllerCompatible)
    }

    // ----- Backoff -----

    @Test fun backoff_sequence() {
        assertEquals(listOf(1_000L, 2_000L, 5_000L, 10_000L, 30_000L, 30_000L), (0..5).map(Backoff::delayFor))
    }

    // ----- Soleil -----

    private fun near(expected: LocalTime, actual: LocalTime?, toleranceMin: Long = 3) =
        assertTrue("$actual au lieu de $expected", actual != null && abs(java.time.Duration.between(expected, actual).toMinutes()) <= toleranceMin)

    @Test fun paris_sunset_summer_and_winter() {
        near(LocalTime.of(21, 58), SunCalc.sunset(LocalDate.of(2026, 6, 21), 48.8566, 2.3522, paris))
        near(LocalTime.of(16, 56), SunCalc.sunset(LocalDate.of(2026, 12, 21), 48.8566, 2.3522, paris))
    }

    @Test fun new_york_sunset() =
        near(LocalTime.of(20, 31), SunCalc.sunset(LocalDate.of(2026, 6, 21), 40.7128, -74.0060, ZoneId.of("America/New_York")))

    @Test fun polar_night_has_no_sunset() =
        assertNull(SunCalc.sunset(LocalDate.of(2026, 12, 21), 78.22, 15.65, ZoneId.of("Arctic/Longyearbyen")))
}
