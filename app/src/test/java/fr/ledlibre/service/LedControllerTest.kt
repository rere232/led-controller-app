package fr.ledlibre.service

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import fr.ledlibre.ble.ConnectionPhase
import fr.ledlibre.ble.ConnectionState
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
import fr.ledlibre.data.Look
import fr.ledlibre.data.Scene
import fr.ledlibre.data.SceneDao
import fr.ledlibre.data.SceneEntity
import fr.ledlibre.data.SceneRepository
import fr.ledlibre.data.SceneState
import fr.ledlibre.protocol.Calibration
import fr.ledlibre.protocol.ChannelOrder
import fr.ledlibre.protocol.EffectFamily
import fr.ledlibre.protocol.Rgb
import fr.ledlibre.effects.EffectStep
import fr.ledlibre.effects.StepEffect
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

/** Faux lien BLE : enregistre les trames au lieu de les envoyer ; les connexions réussissent aussitôt. */
class FakeLink : LedLink {
    override val status = MutableStateFlow(LinkStatus.IDLE)
    override val devices = MutableStateFlow<List<FoundDevice>>(emptyList())
    override val message = MutableStateFlow<LinkMessage?>(null)
    override val connections = MutableStateFlow<Map<String, ConnectionState>>(emptyMap())
    override val sentLog = MutableStateFlow<List<SentFrame>>(emptyList())
    override val services = MutableStateFlow<List<GattServiceInfo>>(emptyList())
    override val rssi = MutableStateFlow<Int?>(null)
    private val sent = mutableListOf<Triple<String?, String, ByteArray>>()
    var rssiReads = 0

    /** Dernier ruban connecté (null si aucun). */
    val connectedTo: String? get() = connections.value.keys.lastOrNull()

    override fun startScan() { status.value = LinkStatus.SCANNING }
    override fun stopScan() { status.value = LinkStatus.IDLE }
    override fun connect(address: String) {
        connections.value = connections.value + (address to ConnectionState(ConnectionPhase.CONNECTED))
        status.value = LinkStatus.CONNECTED
    }
    override fun disconnect(address: String) {
        connections.value = connections.value - address
        if (connections.value.isEmpty()) status.value = LinkStatus.IDLE
    }
    override fun disconnect() {
        connections.value = emptyMap()
        status.value = LinkStatus.IDLE
    }

    /** Pilote de chaque ruban, tel que fourni par le contrôleur à la couche BLE. */
    var resolver: ((String) -> fr.ledlibre.protocol.drivers.LedDriver)? = null
    override fun setDriverResolver(resolver: (address: String) -> fr.ledlibre.protocol.drivers.LedDriver) {
        this.resolver = resolver
    }

    @Synchronized override fun send(key: String, data: ByteArray) { sent += Triple(null, key, data) }
    @Synchronized override fun send(address: String, key: String, data: ByteArray) { sent += Triple(address, key, data) }
    override fun readRssi() { rssiReads++ }
    override fun clearLog() { sentLog.value = emptyList() }

    @Synchronized fun last(key: String) = sent.last { it.second == key }.third
    @Synchronized fun last(address: String, key: String) = sent.last { it.first == address && it.second == key }.third
    @Synchronized fun count(key: String) = sent.count { it.second == key }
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
    override fun observeAll() = observed.map { it.values.toList() }
    override suspend fun setLabel(address: String, nickname: String?, icon: String) {
        rows[address]?.let { rows[address] = it.copy(nickname = nickname, icon = icon) }
        observed.value = rows.toMap()
    }
    override suspend fun delete(address: String) { rows.remove(address); observed.value = rows.toMap() }
    override suspend fun setDriver(address: String, driver: String?) {
        rows[address]?.let { rows[address] = it.copy(driver = driver) }
        observed.value = rows.toMap()
    }
    override suspend fun setCalibration(address: String, r: Float, g: Float, b: Float, order: String, gamma: Boolean) {
        rows[address]?.let { rows[address] = it.copy(calR = r, calG = g, calB = b, channelOrder = order, gamma = gamma) }
        observed.value = rows.toMap()
    }
}

class FakeSceneDao : SceneDao {
    private val rows = MutableStateFlow<List<SceneEntity>>(emptyList())
    private var nextId = 1L
    override fun observeAll() = rows
    override suspend fun all() = rows.value
    override suspend fun get(id: Long) = rows.value.firstOrNull { it.id == id }
    override suspend fun upsert(scene: SceneEntity): Long {
        val id = if (scene.id == 0L) nextId++ else scene.id
        rows.value = rows.value.filter { it.id != id } + scene.copy(id = id)
        return id
    }
    override suspend fun insertAll(scenes: List<SceneEntity>) {
        scenes.forEach { upsert(it) }
    }
    override suspend fun delete(id: Long) {
        rows.value = rows.value.filter { it.id != id }
    }
    override suspend fun deleteAll() {
        rows.value = emptyList()
    }
    override suspend fun markUsed(id: Long) {
        rows.value = rows.value.map { if (it.id == id) it.copy(useCount = it.useCount + 1) else it }
    }
}

class LedControllerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val link = FakeLink()
    private val dao = FakeDeviceDao()
    private val sceneDao = FakeSceneDao()
    private val sceneRepo = SceneRepository(sceneDao)
    private val settings by lazy {
        SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("s.preferences_pb") })
    }
    private val controller by lazy {
        LedController(link, settings, DeviceRepository(dao, settings) { 1_000L }, sceneRepo, scope)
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

    @Test fun family_b_effect_and_speed() {
        ready()
        controller.setHardwareEffect(EffectFamily.B, 4)
        assertEquals(HwEffect(EffectFamily.B, 4), controller.state.value.hwEffect)
        controller.setSpeed(10)
        assertArrayEquals(BjProtocol.effect(EffectFamily.B, 4, 1), link.last("effect"))
    }

    @Test fun rgb_input_sets_hue_sat_and_brightness() {
        ready()
        controller.setRgb(Rgb(0, 0, 128))
        assertArrayEquals(BjProtocol.color(0, 0, 128), link.last("color"))
        assertEquals(2f / 3f, controller.state.value.hue, 1e-3f)
        assertEquals(128f / 255f, controller.state.value.bri, 1e-3f)
    }

    @Test fun kelvin_input() {
        ready()
        controller.setKelvin(2700)
        assertArrayEquals(BjProtocol.color(255, 167, 87), link.last("color"))
    }

    @Test fun calibration_is_applied_to_every_color() = runBlocking {
        ready()
        controller.setRgb(Rgb(255, 255, 255))
        // Sans ruban connu : calibration gardée en mémoire seulement.
        controller.setCalibration(Calibration(g = 0.5f, order = ChannelOrder.GRB))
        controller.setRgb(Rgb(200, 100, 50))
        // G réduit de moitié, puis octets dans l'ordre G, R, B.
        assertArrayEquals(BjProtocol.color(50, 200, 50), link.last("color"))
    }

    @Test fun calibration_of_connected_strip_is_loaded() = runBlocking {
        ready()
        link.devices.value = listOf(FoundDevice("FF:FF:00:00:00:01", "BJ_LED_M", -50))
        controller.connect("FF:FF:00:00:00:01")
        delay(100)
        controller.setCalibration(Calibration(r = 0.5f))
        delay(200)
        assertEquals(Calibration(r = 0.5f), controller.state.value.calibration)
        controller.setRgb(Rgb(255, 0, 0))
        assertArrayEquals(BjProtocol.color(128, 0, 0), link.last("color"))
    }

    @Test fun scene_applied_then_captured_gives_same_state() {
        ready()
        val states = listOf(
            SceneState(true, Look.Color(0.25f, 0.5f), bri = 0.6f, speed = 3),
            SceneState(true, Look.Hardware(EffectFamily.B, 2), bri = 0.9f, speed = 8),
            SceneState(true, Look.App(AppEffect.BREATHE), bri = 0.3f, speed = 6),
            SceneState(power = false, look = Look.Color(0.25f, 0.5f), bri = 0.6f, speed = 3)
        )
        for (s in states) {
            controller.applySceneState(s)
            assertEquals(s, controller.state.value.toSceneState())
        }
        controller.stopAppEffect()
    }

    @Test fun scene_sends_power_on_then_look() {
        ready()
        controller.applySceneState(SceneState(true, Look.Hardware(EffectFamily.A, 7), bri = 1f, speed = 10))
        assertArrayEquals(BjProtocol.power(true), link.last("power"))
        assertArrayEquals(BjProtocol.effect(7, 1), link.last("effect"))
    }

    @Test fun applying_a_saved_scene_counts_its_use() = runBlocking {
        ready()
        val id = sceneRepo.save(Scene(name = "Soir", state = SceneState(true, Look.Color(0.1f, 1f))))
        assertTrue(controller.applyScene(id))
        delay(100)
        assertEquals(1, sceneDao.get(id)?.useCount)
    }

    @Test fun favorites_reorder_and_rename() {
        ready()
        val before = controller.state.value.favorites
        controller.moveFavorite(0, 2)
        assertEquals(listOf(before[1], before[2], before[0]), controller.state.value.favorites.take(3))
        controller.renameFavorite(2, "  Rouge  ")
        assertEquals("Rouge", controller.state.value.favorites[2].name)
        controller.renameFavorite(2, " ")
        assertNull(controller.state.value.favorites[2].name)
    }

    @Test fun blink_flashes_white_three_times() = runBlocking {
        ready()
        controller.setRgb(Rgb(10, 20, 30))
        controller.blink()
        delay(2_000)
        assertArrayEquals(BjProtocol.color(10, 20, 30), link.last("color"))
        assertTrue(link.count("color") >= 7)
    }

    @Test fun once_custom_effect_ends_on_its_last_color() = runBlocking {
        ready()
        val effect = StepEffect(
            "Court",
            listOf(EffectStep(Rgb(255, 0, 0), 0, 100), EffectStep(Rgb(0, 0, 255), 100, 0)),
            loop = false
        )
        controller.setBri(1f)
        controller.startCustomEffect(0, effect)
        assertTrue(controller.backgroundActive.value || controller.state.value.effectRunning)
        delay(800)
        val s = controller.state.value
        assertNull(s.customEffect)
        assertEquals(2f / 3f, s.hue, 1e-3f)
        assertArrayEquals(BjProtocol.color(0, 0, 255), link.last("color"))
    }

    @Test fun background_flag_follows_effects() = runBlocking {
        ready()
        controller.startAppEffect(AppEffect.AURORA)
        delay(100)
        assertTrue(controller.backgroundActive.value)
        controller.onUiClosed()
        assertEquals(LinkStatus.IDLE, link.status.value) // jamais connecté ici, mais pas de déconnexion forcée
        assertEquals(AppEffect.AURORA, controller.state.value.appEffect)
        controller.stopAnyEffect()
        delay(100)
        assertTrue(!controller.backgroundActive.value)
    }

    @Test fun ui_closed_disconnects_when_nothing_runs() {
        ready()
        controller.connect("FF:FF:00:00:00:01")
        controller.onUiClosed()
        assertNull(link.connectedTo)
    }

    @Test fun music_mode_turns_bass_into_brightness() = runBlocking {
        ready()
        val n = fr.ledlibre.music.MusicAnalyzer.FRAME_SIZE
        val audio = object : fr.ledlibre.music.AudioFrames {
            override val sampleRate = 44_100
            override fun frames() = kotlinx.coroutines.flow.flow {
                repeat(20) {
                    emit(FloatArray(n) { i -> (0.8 * kotlin.math.sin(2 * Math.PI * 80 * (i + it * n) / 44_100)).toFloat() })
                }
                kotlinx.coroutines.awaitCancellation()
            }
        }
        controller.startMusic(fr.ledlibre.music.MusicSource.MIC, audio)
        delay(300)
        assertEquals(fr.ledlibre.music.MusicSource.MIC, controller.state.value.music)
        assertTrue(controller.backgroundActive.value)
        assertTrue(controller.musicLevel.value > 0.5f)
        controller.stopAnyEffect()
        assertNull(controller.state.value.music)
    }

    @Test fun silent_source_is_reported() = runBlocking {
        ready()
        val n = fr.ledlibre.music.MusicAnalyzer.FRAME_SIZE
        val mute = object : fr.ledlibre.music.AudioFrames {
            override val sampleRate = 44_100

            // 6 s de silence d'un coup, puis la source reste ouverte.
            override fun frames() = kotlinx.coroutines.flow.flow {
                repeat(44_100 * 6 / n) { emit(FloatArray(n)) }
                kotlinx.coroutines.awaitCancellation()
            }
        }
        controller.startMusic(fr.ledlibre.music.MusicSource.OUTPUT, mute)
        delay(500)
        assertTrue(controller.musicSilent.value)
        controller.stopAnyEffect()
        delay(100)
        assertTrue(!controller.musicSilent.value)
    }

    @Test fun music_source_failure_is_reported() = runBlocking {
        ready()
        val broken = object : fr.ledlibre.music.AudioFrames {
            override val sampleRate = 44_100
            override fun frames() = kotlinx.coroutines.flow.flow<FloatArray> { error("micro pris") }
        }
        controller.startMusic(fr.ledlibre.music.MusicSource.MIC, broken)
        delay(200)
        assertTrue(controller.musicFailed.value)
        assertNull(controller.state.value.music)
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
        link.devices.value = listOf(FoundDevice("FF:FF:00:00:00:01", "BJ_LED_M", -50))
        controller.connect("FF:FF:00:00:00:01")
        assertEquals("FF:FF:00:00:00:01", controller.currentAddress.value)
        delay(200)
        assertEquals("BJ_LED_M", dao.rows["FF:FF:00:00:00:01"]?.name)
        controller.disconnect()
        controller.autoConnect()
        delay(200)
        assertEquals("FF:FF:00:00:00:01", link.connectedTo)
    }
}
