package fr.ledlibre.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlarmWakeTest {
    private val min = 60_000L
    private val now = 1_000_000_000L

    @Test fun sunrise_starts_the_chosen_minutes_before_the_alarm() {
        assertEquals(now + 40 * min, AlarmWake.startAt(now + 60 * min, 20, now))
    }

    @Test fun nothing_without_an_alarm() {
        assertNull(AlarmWake.startAt(null, 20, now))
        assertNull(AlarmWake.minutesAtFire(null, 20, now))
    }

    @Test fun alarm_too_close_or_sunrise_already_started_is_skipped() {
        assertNull(AlarmWake.startAt(now + 10 * min, 20, now))
        // Au déclenchement, l'alarme est encore la même : pas de second réveil pour elle.
        assertNull(AlarmWake.startAt(now + 20 * min, 20, now))
    }

    @Test fun at_fire_time_the_sunrise_ends_exactly_at_the_alarm() {
        assertEquals(20, AlarmWake.minutesAtFire(now + 20 * min, 20, now))
        // Déclenché avec 30 s de retard : 20 minutes restantes, arrondies au-dessus, sans dépasser le réglage.
        assertEquals(20, AlarmWake.minutesAtFire(now + 20 * min - 30_000, 20, now))
        // Une minute de retard : le lever dure une minute de moins.
        assertEquals(19, AlarmWake.minutesAtFire(now + 19 * min, 20, now))
    }

    @Test fun alarm_moved_or_removed_cancels_the_sunrise() {
        // Alarme repoussée d'une heure entre la pose et le déclenchement.
        assertNull(AlarmWake.minutesAtFire(now + 80 * min, 20, now))
        // Alarme déjà passée.
        assertNull(AlarmWake.minutesAtFire(now - min, 20, now))
    }
}
