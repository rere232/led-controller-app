package fr.ledlibre.schedule

import android.app.AlarmManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import fr.ledlibre.data.AutomationRepository
import fr.ledlibre.data.DeviceEntity
import fr.ledlibre.data.DeviceRepository
import fr.ledlibre.data.EffectRepository
import fr.ledlibre.data.LedDatabase
import fr.ledlibre.data.ManualLocation
import fr.ledlibre.data.ScheduleRepository
import fr.ledlibre.data.SceneRepository
import fr.ledlibre.data.SettingsRepository
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.service.FakeLink
import fr.ledlibre.service.LedController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
class SchedulingTest {
    @get:Rule val tmp = TemporaryFolder()

    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val db = Room.inMemoryDatabaseBuilder(ctx, LedDatabase::class.java).allowMainThreadQueries().build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store by lazy { PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("s.preferences_pb") } }
    private val link = FakeLink()
    private val schedules = ScheduleRepository(db.schedules())
    private val automation by lazy { AutomationRepository(store) }
    private val controller by lazy {
        val settings = SettingsRepository(store)
        LedController(
            link, settings, DeviceRepository(db.devices(), settings), SceneRepository(db.scenes()), scope,
            automation = automation,
        )
    }
    private val runner by lazy { ScheduleRunner(controller, schedules, EffectRepository(db.effects()), automation) }
    private val strip = "FF:FF:00:00:00:07"

    @After fun tearDown() {
        // D'abord arrêter les coroutines qui lisent la base, sinon close() peut s'interbloquer avec elles.
        runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }
        db.close()
    }

    private fun knownStrip() = runBlocking { db.devices().upsert(DeviceEntity(strip, "BJ_LED_M", 10)) }

    @Test fun firing_power_on_connects_the_last_strip_and_turns_it_on() = runBlocking {
        knownStrip()
        val id = schedules.save(ScheduleRule(hour = 7, action = ScheduleAction.PowerOn))
        runner.fire(id)
        assertEquals(strip, link.connectedTo)
        assertArrayEquals(BjProtocol.power(true), link.last(strip, "power"))
    }

    @Test fun one_shot_rule_is_disabled_after_firing() = runBlocking {
        knownStrip()
        val id = schedules.save(ScheduleRule(daysMask = 0, action = ScheduleAction.PowerOff))
        runner.fire(id)
        assertArrayEquals(BjProtocol.power(false), link.last(strip, "power"))
        assertFalse(schedules.get(id)!!.enabled)
    }

    @Test fun wake_starts_a_sunrise_of_the_chosen_length() = runBlocking {
        knownStrip()
        val id = schedules.save(ScheduleRule(action = ScheduleAction.Wake(15)))
        runner.fire(id)
        assertEquals(AppEffect.SUNRISE, controller.state.value.appEffect)
        controller.stopAppEffect()
    }

    @Test fun disabled_or_controller_rules_are_not_fired_by_the_app() = runBlocking {
        knownStrip()
        val a = schedules.save(ScheduleRule(enabled = false))
        val b = schedules.save(ScheduleRule(executor = Executor.CONTROLLER))
        runner.fire(a)
        runner.fire(b)
        assertNull(link.connectedTo)
    }

    @Test fun controller_rule_sends_clock_then_schedule() = runBlocking {
        knownStrip()
        val sent = runner.sendToController(ScheduleRule(hour = 7, minute = 0, daysMask = ScheduleRule.WEEKDAYS, executor = Executor.CONTROLLER))
        assertTrue(sent)
        assertArrayEquals(BjProtocol.schedule(on = true, days = 0x9F, hour = 7, minute = 0), link.last(strip, "schedule"))
        assertNotNull(link.last(strip, "clock"))
    }

    @Test fun sunset_rule_uses_manual_location() = runBlocking {
        automation.update { it.copy(location = ManualLocation("Paris", 48.8566, 2.3522)) }
        val paris = ZoneId.of("Europe/Paris")
        val next = runner.nextTrigger(ScheduleRule(atSunset = true), ZonedDateTime.of(2026, 12, 21, 12, 0, 0, 0, paris))!!
        assertEquals(21, next.dayOfMonth)
        assertTrue(next.hour == 16 && next.minute in 50..59)
    }

    @Test fun alarms_are_set_for_app_rules_only() = runBlocking {
        val alarms = AlarmScheduler(ctx, runner)
        val now = ZonedDateTime.now()
        val appRule = ScheduleRule(id = 1, hour = (now.hour + 1) % 24, minute = 0)
        val controllerRule = ScheduleRule(id = 2, executor = Executor.CONTROLLER)
        alarms.reschedule(listOf(appRule, controllerRule), now)
        val shadow = shadowOf(ctx.getSystemService(AlarmManager::class.java))
        assertEquals(1, shadow.scheduledAlarms.size)
        val expected = NextTrigger.next(appRule, now)!!.toInstant().toEpochMilli()
        assertEquals(expected, shadow.nextScheduledAlarm!!.triggerAtTime)
        // Désactivé : l'alarme disparaît.
        alarms.reschedule(listOf(appRule.copy(enabled = false)), now)
        assertEquals(0, shadow.scheduledAlarms.size)
    }

    @Test fun alarm_wake_starts_a_sunrise_ending_at_the_phone_alarm() = runBlocking {
        knownStrip()
        automation.update { it.copy(alarmWake = AlarmWakeSettings(enabled = true, minutes = 20)) }
        val now = System.currentTimeMillis()
        runner.fireAlarmWake(now + 20 * 60_000L, now)
        assertEquals(AppEffect.SUNRISE, controller.state.value.appEffect)
        assertArrayEquals(BjProtocol.power(true), link.last(strip, "power"))
        controller.stopAppEffect()
    }

    @Test fun alarm_wake_does_nothing_when_off_or_when_the_alarm_moved() = runBlocking {
        knownStrip()
        val now = System.currentTimeMillis()
        runner.fireAlarmWake(now + 20 * 60_000L, now)
        automation.update { it.copy(alarmWake = AlarmWakeSettings(enabled = true)) }
        runner.fireAlarmWake(now + 3 * 3_600_000L, now)
        runner.fireAlarmWake(null, now)
        assertNull(link.connectedTo)
    }

    @Test fun alarm_wake_is_scheduled_before_the_next_phone_alarm() = runBlocking {
        val alarms = AlarmScheduler(ctx, runner)
        val manager = ctx.getSystemService(AlarmManager::class.java)
        val shadow = shadowOf(manager)
        val now = System.currentTimeMillis()
        val ring = now + 3_600_000L
        // L'alarme de l'app Horloge.
        val clockIntent = android.app.PendingIntent.getBroadcast(
            ctx,
            1,
            android.content.Intent("horloge"),
            android.app.PendingIntent.FLAG_IMMUTABLE
        )
        manager.setAlarmClock(AlarmManager.AlarmClockInfo(ring, null), clockIntent)
        assertEquals(ring, alarms.nextAlarmMillis())

        alarms.scheduleAlarmWake(AlarmWakeSettings(enabled = true, minutes = 20), now)
        assertTrue(shadow.scheduledAlarms.any { it.triggerAtTime == ring - 20 * 60_000L })
        // Coupé : seule l'alarme de l'Horloge reste.
        alarms.scheduleAlarmWake(AlarmWakeSettings(enabled = false), now)
        assertEquals(listOf(ring), shadow.scheduledAlarms.map { it.triggerAtTime })
    }
}
