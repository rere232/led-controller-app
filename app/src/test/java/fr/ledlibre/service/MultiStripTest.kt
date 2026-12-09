package fr.ledlibre.service

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import fr.ledlibre.data.AutomationRepository
import fr.ledlibre.data.DeviceEntity
import fr.ledlibre.data.DeviceRepository
import fr.ledlibre.data.GroupDao
import fr.ledlibre.data.GroupEntity
import fr.ledlibre.data.GroupMemberEntity
import fr.ledlibre.data.GroupRepository
import fr.ledlibre.data.SceneRepository
import fr.ledlibre.data.SettingsRepository
import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.Calibration
import fr.ledlibre.protocol.ChannelOrder
import fr.ledlibre.protocol.Rgb
import fr.ledlibre.schedule.TargetRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FakeGroupDao : GroupDao {
    val groups = MutableStateFlow<List<GroupEntity>>(emptyList())
    val members = MutableStateFlow<List<GroupMemberEntity>>(emptyList())
    override fun observeGroups() = groups
    override fun observeMembers() = members
    override suspend fun members(id: Long) = members.value.filter { it.groupId == id }.map { it.address }
    override suspend fun get(id: Long) = groups.value.firstOrNull { it.id == id }
    override suspend fun upsert(g: GroupEntity): Long {
        val id = if (g.id == 0L) (groups.value.maxOfOrNull { it.id } ?: 0) + 1 else g.id
        groups.value = groups.value.filter { it.id != id } + g.copy(id = id)
        return id
    }
    override suspend fun addMembers(m: List<GroupMemberEntity>) { members.value = (members.value + m).distinct() }
    override suspend fun clearMembers(id: Long) { members.value = members.value.filter { it.groupId != id } }
    override suspend fun removeDeviceEverywhere(address: String) { members.value = members.value.filter { it.address != address } }
    override suspend fun delete(id: Long) {
        groups.value = groups.value.filter { it.id != id }
        clearMembers(id)
    }
}

class MultiStripTest {
    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val link = FakeLink()
    private val deviceDao = FakeDeviceDao()
    private val groupDao = FakeGroupDao()
    private val store by lazy { PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("m.preferences_pb") } }
    private val settings by lazy { SettingsRepository(store) }
    private var now = 1_000_000L
    private val controller by lazy {
        LedController(
            link, settings, DeviceRepository(deviceDao, settings) { now }, SceneRepository(FakeSceneDao()), scope,
            groups = GroupRepository(groupDao), automation = AutomationRepository(store), clock = { now },
        )
    }

    private val a = "FF:FF:00:00:00:0A"
    private val b = "FF:FF:00:00:00:0B"
    private val c = "FF:FF:00:00:00:0C"

    @After fun tearDown() = scope.cancel()

    private fun ready() = runBlocking {
        controller.awaitLoaded()
        val id = GroupRepository(groupDao).save(fr.ledlibre.data.LedGroup(name = "Salon", members = setOf(a, b)))
        delay(100)
        id
    }

    @Test fun group_command_goes_to_every_member() = runBlocking {
        val group = ready()
        controller.setTarget(TargetRef.Group(group))
        assertEquals(setOf(a, b), link.connections.value.keys)
        controller.power(true)
        assertArrayEquals(BjProtocol.power(true), link.last(a, "power"))
        assertArrayEquals(BjProtocol.power(true), link.last(b, "power"))
    }

    @Test fun each_strip_gets_its_own_calibration() = runBlocking {
        val group = ready()
        deviceDao.rows[b] = DeviceEntity(b, "BJ_LED_M", 1, calG = 0.5f, channelOrder = ChannelOrder.GRB.name)
        deviceDao.observed.value = deviceDao.rows.toMap()
        delay(100)
        controller.setTarget(TargetRef.Group(group))
        controller.setRgb(Rgb(200, 100, 50))
        assertArrayEquals(BjProtocol.color(200, 100, 50), link.last(a, "color"))
        assertArrayEquals(BjProtocol.color(50, 200, 50), link.last(b, "color"))
    }

    @Test fun changing_target_frees_other_strips() = runBlocking {
        val group = ready()
        controller.setTarget(TargetRef.Group(group))
        controller.setTarget(TargetRef.Device(c))
        assertEquals(setOf(c), link.connections.value.keys)
        // Choix mémorisé pour le prochain lancement.
        delay(200)
        assertEquals(TargetRef.Device(c), AutomationRepository(store).load().currentTarget)
    }

    @Test fun background_command_connects_then_runs_and_keeps_service_alive() = runBlocking {
        ready()
        deviceDao.rows[a] = DeviceEntity(a, "BJ_LED_M", 5)
        var ranWhileBusy = false
        val job = launch(Dispatchers.Default) {
            controller.runInBackground(TargetRef.Current) {
                ranWhileBusy = controller.backgroundActive.value
                controller.power(true)
            }
        }
        job.join()
        assertTrue(ranWhileBusy)
        assertEquals(a, link.connectedTo)
        assertArrayEquals(BjProtocol.power(true), link.last(a, "power"))
        delay(100)
        assertFalse(controller.backgroundActive.value)
    }

    @Test fun sleep_timer_dims_then_turns_off_and_restores_brightness() = runBlocking {
        ready()
        controller.setTarget(TargetRef.Device(a))
        controller.setRgb(Rgb(255, 0, 0))
        controller.startSleepTimerMs(600)
        assertTrue(controller.state.value.sleepEndsAt != null)
        assertTrue(controller.backgroundActive.first { it })
        delay(1_200)
        assertArrayEquals(BjProtocol.power(false), link.last(a, "power"))
        assertEquals(1f, controller.state.value.bri)
        assertNull(controller.state.value.sleepEndsAt)
        assertArrayEquals(BjProtocol.color(0, 0, 0), link.last(a, "color"))
    }

    @Test fun cancelling_sleep_timer_restores_color() = runBlocking {
        ready()
        controller.setTarget(TargetRef.Device(a))
        controller.setRgb(Rgb(0, 0, 255))
        controller.startSleepTimerMs(60_000)
        controller.cancelSleepTimer()
        assertNull(controller.state.value.sleepEndsAt)
        assertArrayEquals(BjProtocol.color(0, 0, 255), link.last(a, "color"))
    }

    @Test fun clock_and_controller_schedule_frames() = runBlocking {
        ready()
        controller.setTarget(TargetRef.Device(a))
        controller.sendControllerSchedule(on = true, weekMask = 0x1F, hour = 7, minute = 0)
        assertArrayEquals(BjProtocol.schedule(on = true, days = 0x9F, hour = 7, minute = 0), link.last(a, "schedule"))
        val clock = link.last(a, "clock")
        assertEquals(0x07.toByte(), clock[3])
    }

    @Test fun device_detail_calibration_targets_one_strip() = runBlocking {
        val group = ready()
        controller.setTarget(TargetRef.Group(group))
        controller.setRgb(Rgb(255, 255, 255))
        controller.setCalibration(b, Calibration(r = 0.5f))
        assertEquals(Calibration(r = 0.5f), controller.calibrationOf(b))
        assertArrayEquals(BjProtocol.color(128, 255, 255), link.last(b, "color"))
        assertArrayEquals(BjProtocol.color(255, 255, 255), link.last(a, "color"))
    }
}
