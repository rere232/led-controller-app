package fr.ledlibre.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.schedule.Executor
import fr.ledlibre.schedule.ScheduleAction
import fr.ledlibre.schedule.ScheduleRule
import fr.ledlibre.schedule.TargetRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AutomationDataTest {
    @get:Rule val tmp = TemporaryFolder()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LedDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store by lazy { PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("a.preferences_pb") } }

    @After fun tearDown() {
        runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }
        db.close()
    }

    @Test fun groups_with_members() = runBlocking {
        val repo = GroupRepository(db.groups())
        val id = repo.save(LedGroup(name = "Salon", members = setOf("A", "B")))
        assertEquals(LedGroup(id, "Salon", setOf("A", "B")), repo.get(id))
        repo.save(LedGroup(id, "Salon", setOf("B", "C")))
        assertEquals(setOf("B", "C"), repo.groups.first().single().members)
        repo.delete(id)
        assertEquals(emptyList<LedGroup>(), repo.groups.first())
        assertEquals(emptyList<String>(), db.groups().members(id))
    }

    @Test fun schedules_round_trip_every_action() = runBlocking {
        val repo = ScheduleRepository(db.schedules())
        val rules = listOf(
            ScheduleRule(hour = 7, action = ScheduleAction.PowerOn, executor = Executor.CONTROLLER),
            ScheduleRule(hour = 23, action = ScheduleAction.PowerOff, target = TargetRef.Group(3)),
            ScheduleRule(action = ScheduleAction.Scene(5), target = TargetRef.Device("FF:FF:00:00:00:01")),
            ScheduleRule(action = ScheduleAction.Effect(AppEffect.AURORA), atSunset = true, offsetMinutes = -20),
            ScheduleRule(action = ScheduleAction.CustomEffect(9), daysMask = 0),
            ScheduleRule(action = ScheduleAction.Wake(30), daysMask = ScheduleRule.WEEKDAYS),
        )
        val ids = rules.map { repo.save(it) }
        assertEquals(rules.mapIndexed { i, r -> r.copy(id = ids[i]) }, repo.all())
        repo.save(repo.get(ids[0])!!.copy(enabled = false))
        assertEquals(false, repo.get(ids[0])!!.enabled)
        repo.delete(ids[1])
        assertNull(repo.get(ids[1]))
    }

    @Test fun device_label_and_forget() = runBlocking {
        val devices = DeviceRepository(db.devices(), SettingsRepository(store))
        devices.remember("FF:FF:00:00:00:01", "BJ_LED")
        devices.setLabel("FF:FF:00:00:00:01", " Cuisine ", SceneIcon.HOME)
        val d = devices.all.first().single()
        assertEquals("Cuisine", d.displayName)
        assertEquals(SceneIcon.HOME, d.iconKey)
        devices.setLabel("FF:FF:00:00:00:01", "", SceneIcon.HOME)
        assertEquals("BJ_LED", devices.all.first().single().displayName)
        devices.forget("FF:FF:00:00:00:01")
        assertEquals(emptyList<DeviceEntity>(), devices.all.first())
    }

    @Test fun automation_settings() = runBlocking {
        val repo = AutomationRepository(store)
        assertEquals(AutomationSettings(), repo.load())
        repo.update {
            it.copy(
                location = ManualLocation("Lyon", 45.764, 4.8357),
                allowExternalApps = true,
                defaultTarget = TargetRef.Group(2),
                currentTarget = TargetRef.Device("A"),
            )
        }
        val s = repo.load()
        assertEquals(ManualLocation("Lyon", 45.764, 4.8357), s.location)
        assertEquals(true, s.allowExternalApps)
        assertEquals(TargetRef.Group(2), s.defaultTarget)
        assertEquals(TargetRef.Device("A"), s.currentTarget)
        repo.update { it.copy(location = null) }
        assertNull(repo.load().location)
    }
}
