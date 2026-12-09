package fr.ledlibre.service

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import fr.ledlibre.data.DeviceEntity
import fr.ledlibre.data.DeviceRepository
import fr.ledlibre.data.GroupRepository
import fr.ledlibre.data.LedGroup
import fr.ledlibre.data.SceneRepository
import fr.ledlibre.data.SettingsRepository
import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.EffectFamily
import fr.ledlibre.protocol.Rgb
import fr.ledlibre.protocol.drivers.BjLedClassicDriver
import fr.ledlibre.protocol.drivers.BjLedMDriver
import fr.ledlibre.schedule.TargetRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Un groupe qui mélange deux modèles : chaque ruban reçoit les trames de son pilote. */
class MixedDriversTest {
    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val link = FakeLink()
    private val deviceDao = FakeDeviceDao()
    private val groupDao = FakeGroupDao()
    private val settings by lazy {
        SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("x.preferences_pb") })
    }
    private val controller by lazy {
        LedController(
            link,
            settings,
            DeviceRepository(deviceDao, settings) { 1L },
            SceneRepository(FakeSceneDao()),
            scope,
            groups = GroupRepository(groupDao)
        )
    }
    private val classic = "AA:00:00:00:00:01"
    private val m = "BE:68:DA:00:1E:C5"

    @After fun tearDown() = scope.cancel()

    private fun mixedGroup() = runBlocking {
        controller.awaitLoaded()
        deviceDao.rows[classic] = DeviceEntity(classic, "BJ_LED", 1)
        deviceDao.rows[m] = DeviceEntity(m, "BJ_LED_M", 2)
        deviceDao.observed.value = deviceDao.rows.toMap()
        val id = GroupRepository(groupDao).save(LedGroup(name = "Salon", members = setOf(classic, m)))
        // Les pilotes et les groupes arrivent de façon asynchrone : on attend qu'ils soient en place.
        kotlinx.coroutines.withTimeout(5_000) {
            controller.drivers.first { it.keys.containsAll(listOf(classic, m)) }
            while (controller.targetAddresses(TargetRef.Group(id)).size < 2) delay(10)
        }
        controller.setTarget(TargetRef.Group(id))
    }

    @Test fun drivers_are_detected_from_stored_names() {
        mixedGroup()
        assertSame(BjLedClassicDriver, controller.driverFor(classic))
        assertSame(BjLedMDriver, controller.driverFor(m))
    }

    @Test fun each_strip_gets_its_own_color_frame() {
        mixedGroup()
        controller.setRgb(Rgb(255, 128, 0))
        assertArrayEquals(BjProtocol.colorV1(255, 128, 0), link.last(classic, "color"))
        assertArrayEquals(BjProtocol.color(255, 128, 0), link.last(m, "color"))
        assertEquals(7, link.last(classic, "color").size)
        assertEquals(8, link.last(m, "color").size)
    }

    @Test fun unsupported_effect_is_not_sent_to_the_classic_strip() {
        mixedGroup()
        controller.setHardwareEffect(EffectFamily.B, 3)
        // Vitesse par défaut (5) = octet 06.
        assertArrayEquals(BjProtocol.effect(EffectFamily.B, 3, 6), link.last(m, "effect"))
        assertTrue(runCatching { link.last(classic, "effect") }.isFailure)
    }

    @Test fun ble_layer_connects_with_each_strip_driver() {
        mixedGroup()
        val resolver = link.resolver!!
        assertSame(BjLedClassicDriver, resolver(classic))
        assertSame(BjLedMDriver, resolver(m))
    }

    @Test fun capabilities_are_the_union_of_the_target() {
        mixedGroup()
        val caps = controller.targetCapabilities()
        assertEquals(EffectFamily.entries, caps.effectFamilies)
        assertTrue(caps.controllerSchedules)
        controller.setTarget(TargetRef.Device(classic))
        assertEquals(listOf(EffectFamily.A), controller.targetCapabilities().effectFamilies)
    }

    @Test fun manual_choice_overrides_detection() = runBlocking<Unit> {
        mixedGroup()
        controller.setDriver(classic, BjLedMDriver.id)
        kotlinx.coroutines.withTimeout(5_000) { controller.drivers.first { it[classic] === BjLedMDriver } }
        controller.setDriver(classic, null)
        kotlinx.coroutines.withTimeout(5_000) { controller.drivers.first { it[classic] === BjLedClassicDriver } }
    }

    @Test fun screen_sync_sends_screen_colors_then_stops_with_its_source() = runBlocking<Unit> {
        mixedGroup()
        controller.startScreenSync(kotlinx.coroutines.flow.flowOf(Rgb(0, 0, 255)))
        // La source finie, le mode s'arrête de lui-même.
        kotlinx.coroutines.withTimeout(5_000) { controller.state.first { !it.screenSync } }
        val b = (255 * controller.state.value.bri).toInt()
        assertArrayEquals(BjProtocol.color(0, 0, b), link.last(m, "color"))
        assertArrayEquals(BjProtocol.colorV1(0, 0, b), link.last(classic, "color"))
    }
}
