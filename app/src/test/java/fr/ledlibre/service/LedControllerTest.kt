package fr.ledlibre.service

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import fr.ledlibre.ble.FoundDevice
import fr.ledlibre.ble.GattServiceInfo
import fr.ledlibre.ble.SentFrame
import fr.ledlibre.protocol.Hex
import fr.ledlibre.ble.LedLink
import fr.ledlibre.ble.LinkMessage
import fr.ledlibre.ble.LinkStatus
import fr.ledlibre.data.DeviceDao
import fr.ledlibre.data.DeviceEntity
import fr.ledlibre.data.DeviceRepository
import fr.ledlibre.data.Favorite
import fr.ledlibre.data.SettingsRepository
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.protocol.BjProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Faux lien BLE : enregistre les trames au lieu de les envoyer. */
class FakeLink : LedLink {
    override val status = MutableStateFlow(LinkStatus.IDLE)
    override val devices = MutableStateFlow<List<FoundDevice>>(emptyList())
    override val message = MutableStateFlow<LinkMessage?>(null)
    override val sentLog = MutableStateFlow<List<SentFrame>>(emptyList())
    override val services = MutableStateFlow<List<GattServiceInfo>>(emptyList())
    override val rssi = MutableStateFlow<Int?>(null)
    var rssiReads = 0
    private val sent = mutableListOf<Pair<String, ByteArray>>()
    var connectedTo: String? = null

    override fun startScan() { status.value = LinkStatus.SCANNING }
    override fun stopScan() { status.value = LinkStatus.IDLE }
    override fun connect(address: String) { connectedTo = address; status.value = LinkStatus.CONNECTED }
    override fun disconnect() { connectedTo = null; status.value = LinkStatus.IDLE }

    @Synchronized override fun send(key: String, data: ByteArray) { sent += key to data }
    override fun readRssi() { rssiReads++ }
    override fun clearLog() { sentLog.value = emptyList() }
    @Synchronized fun last(key: String) = sent.last { it.first == key }.second
    @Synchronized fun count(key: String) = sent.count { it.first == key }
}

class FakeDeviceDao : DeviceDao {
    val rows = mutableMapOf<String, DeviceEntity>()
    override suspend fun upsert(device: DeviceEntity) { rows[device.address] = device }
    override suspend fun lastConnected() = rows.values.maxByOrNull { it.lastConnectedAt }
    override suspend fun insertIfAbsent(device: DeviceEntity) { rows.putIfAbsent(device.address, device) }
    override suspend fun markSeen(address: String, name: String?, time: Long): Int {
        val d = rows[address] ?: return 0
        rows[address] = d.copy(name = name ?: d.name, lastConnectedAt = time)
        return 1
    }
    val observed = kotlinx.coroutines.flow.MutableStateFlow<Map<String, DeviceEntity>>(emptyMap())
    override fun observe(address: String) = observed.map { it[address] }
    override suspend fun setCalibration(address: String, r: Float, g: Float, b: Float, order: String, gamma: Boolean) {
        rows[address]?.let { rows[address] = it.copy(calR = r, calG = g, calB = b, channelOrder = order, gamma = gamma) }
        observed.value = rows.toMap()
    }
}

class LedControllerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val link = FakeLink()
    private val dao = FakeDeviceDao()
    private val settings by lazy {
        SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("s.preferences_pb") })
    }
    private val controller by lazy {
        LedController(link, settings, DeviceRepository(dao, settings) { 1_000L }, scope)
    }

    @After fun tearDown() = scope.cancel()

    private fun ready() = runBlocking { controller.awaitLoaded() }

    @Test fun power_sends_power_frame() {
        ready()
        controller.power(true)
        assertArrayEquals(BjProtocol.power(true), link.last("power"))
    }

    @Test fun color_change_sends_rgb_and_clears_effects() {
        ready()
        controller.setHardwareEffect(3)
        controller.setHue(1f / 3f)
        assertArrayEquals(BjProtocol.color(0, 255, 0), link.last("color"))
        assertNull(controller.state.value.hwEffect)
    }

    @Test fun speed_change_resends_hardware_effect() {
        ready()
        controller.setHardwareEffect(5)
        controller.setSpeed(10)
        assertArrayEquals(BjProtocol.effect(5, 1), link.last("effect"))
    }

    @Test fun app_effect_runs_until_stopped() = runBlocking {
        ready()
        controller.startAppEffect(AppEffect.RAINBOW)
        assertEquals(AppEffect.RAINBOW, controller.state.value.appEffect)
        delay(300)
        assertTrue(link.count("color") >= 3)
        controller.stopAppEffect()
        assertNull(controller.state.value.appEffect)
    }

    @Test fun stop_any_effect_resends_color_after_hardware_effect() {
        ready()
        controller.setHue(0f)
        controller.setHardwareEffect(2)
        val colorsBefore = link.count("color")
        controller.stopAnyEffect()
        assertNull(controller.state.value.hwEffect)
        assertEquals(colorsBefore + 1, link.count("color"))
        assertArrayEquals(BjProtocol.color(255, 0, 0), link.last("color"))
    }

    @Test fun stop_any_effect_stops_app_effect() {
        ready()
        controller.startAppEffect(AppEffect.CANDLE)
        controller.stopAnyEffect()
        assertNull(controller.state.value.appEffect)
    }

    @Test fun raw_frame_is_sent_unchanged() {
        ready()
        val frame = (Hex.parse("69 96 02 01 01") as Hex.Result.Ok).bytes
        controller.sendRaw(frame)
        assertArrayEquals(BjProtocol.power(true), link.last("raw"))
    }

    @Test fun favorites_add_and_remove() {
        ready()
        val before = controller.state.value.favorites.size
        controller.setHue(0.5f)
        controller.addFavorite()
        assertEquals(Favorite(0.5f, 1f), controller.state.value.favorites.last())
        controller.removeFavorite(before)
        assertEquals(before, controller.state.value.favorites.size)
    }

    @Test fun settings_are_saved_after_debounce() = runBlocking {
        ready()
        controller.setBri(0.25f)
        delay(1_000)
        assertEquals(0.25f, settings.load().bri)
    }

    @Test fun connect_remembers_device_and_autoconnect_uses_it() = runBlocking {
        ready()
        link.devices.value = listOf(FoundDevice("FF:FF:00:00:00:01", "BJ_LED", -50))
        controller.connect("FF:FF:00:00:00:01")
        assertEquals("FF:FF:00:00:00:01", controller.currentAddress.value)
        delay(200)
        assertEquals("BJ_LED", dao.rows["FF:FF:00:00:00:01"]?.name)
        controller.disconnect()
        controller.autoConnect()
        delay(200)
        assertEquals("FF:FF:00:00:00:01", link.connectedTo)
    }
}
