package fr.ledlibre.service

import fr.ledlibre.ble.FoundDevice
import fr.ledlibre.ble.GattServiceInfo
import fr.ledlibre.ble.SentFrame
import fr.ledlibre.ble.LedLink
import fr.ledlibre.ble.LinkMessage
import fr.ledlibre.ble.LinkStatus
import fr.ledlibre.data.DeviceRepository
import fr.ledlibre.data.Favorite
import fr.ledlibre.data.LedSettings
import fr.ledlibre.data.SettingsRepository
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.effects.AppEffectEngine
import fr.ledlibre.effects.LiveParams
import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.ColorMath
import fr.ledlibre.protocol.Rgb
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** État complet affiché par l'UI. */
data class LedState(
    val hue: Float = 0f,          // 0..1
    val sat: Float = 1f,          // 0..1
    val bri: Float = 1f,          // 0..1
    val speed: Int = 5,           // 1 lent .. 10 rapide
    val hwEffect: Int? = null,
    val appEffect: AppEffect? = null,
    val favorites: List<Favorite> = emptyList(),
) {
    fun toSettings() = LedSettings(hue, sat, bri, speed, favorites)

    /** Couleur choisie, à pleine luminosité, en ARGB (pastille, accent dynamique). */
    fun previewArgb(): Int = ColorMath.hsvToRgb(hue, sat, 1f).let { (0xFF shl 24) or (it.r shl 16) or (it.g shl 8) or it.b }
}

/**
 * Point d'entrée unique pour piloter le ruban : l'UI aujourd'hui, puis le service,
 * les widgets et les intents. Vit aussi longtemps que l'application, pas que l'écran.
 */
@OptIn(FlowPreview::class)
class LedController(
    private val link: LedLink,
    private val settings: SettingsRepository,
    private val devices: DeviceRepository,
    private val scope: CoroutineScope,
    private val engine: AppEffectEngine = AppEffectEngine(),
) {
    private val _state = MutableStateFlow(LedState())
    val state: StateFlow<LedState> = _state.asStateFlow()

    val status: StateFlow<LinkStatus> get() = link.status
    val foundDevices: StateFlow<List<FoundDevice>> get() = link.devices
    val message: StateFlow<LinkMessage?> get() = link.message
    val sentLog: StateFlow<List<SentFrame>> get() = link.sentLog
    val services: StateFlow<List<GattServiceInfo>> get() = link.services
    val rssi: StateFlow<Int?> get() = link.rssi

    private val _address = MutableStateFlow<String?>(null)

    /** Adresse du ruban visé (dernier connecté ou en cours de connexion). */
    val currentAddress: StateFlow<String?> = _address.asStateFlow()

    private var effectJob: Job? = null

    private val loaded = CompletableDeferred<Unit>()

    init {
        scope.launch {
            val stored = settings.load()
            _state.update {
                it.copy(hue = stored.hue, sat = stored.sat, bri = stored.bri, speed = stored.speed, favorites = stored.favorites)
            }
            loaded.complete(Unit)
            // Sauvegarde différée : un glissé de slider ne réécrit pas le fichier 60 fois par seconde.
            // dropWhile (et pas drop(1)) : un changement fait juste après le chargement n'est pas perdu.
            _state.map { it.toSettings() }
                .distinctUntilChanged()
                .dropWhile { it == stored }
                .debounce(SAVE_DEBOUNCE_MS)
                .collect { settings.save(it) }
        }
    }

    suspend fun awaitLoaded() = loaded.await()

    // ---------- Connexion ----------

    fun startScan() = link.startScan()
    fun stopScan() = link.stopScan()

    fun autoConnect() {
        scope.launch {
            val last = devices.lastAddress()
            if (last != null && link.status.value == LinkStatus.IDLE) {
                _address.value = last
                link.connect(last)
            }
        }
    }

    fun connect(address: String) {
        val name = link.devices.value.firstOrNull { it.address == address }?.name
        scope.launch { devices.remember(address, name) }
        _address.value = address
        link.connect(address)
    }

    fun disconnect() {
        stopAppEffect()
        link.disconnect()
    }

    // ---------- Commandes ----------

    fun power(on: Boolean) {
        stopAppEffect()
        link.send(KEY_POWER, BjProtocol.power(on))
    }

    fun setHue(v: Float) {
        _state.update { it.copy(hue = v) }
        applyColor()
    }

    fun setSat(v: Float) {
        _state.update { it.copy(sat = v) }
        applyColor()
    }

    fun setBri(v: Float) {
        _state.update { it.copy(bri = v) }
        // Pendant un effet de l'app, la luminosité est prise en compte en direct.
        if (_state.value.appEffect == null) applyColor()
    }

    fun applyFavorite(f: Favorite) {
        _state.update { it.copy(hue = f.hue, sat = f.sat) }
        applyColor()
    }

    fun addFavorite() = _state.update { it.copy(favorites = it.favorites + Favorite(it.hue, it.sat)) }

    fun removeFavorite(index: Int) = _state.update {
        if (index in it.favorites.indices) it.copy(favorites = it.favorites.filterIndexed { i, _ -> i != index }) else it
    }

    fun setHardwareEffect(id: Int) {
        stopAppEffect()
        _state.update { it.copy(hwEffect = id) }
        link.send(KEY_EFFECT, BjProtocol.effect(id, BjProtocol.speedByteFor(_state.value.speed)))
    }

    fun setSpeed(v: Int) {
        if (v == _state.value.speed) return
        _state.update { it.copy(speed = v) }
        _state.value.hwEffect?.let { link.send(KEY_EFFECT, BjProtocol.effect(it, BjProtocol.speedByteFor(v))) }
    }

    fun startAppEffect(e: AppEffect) {
        stopAppEffect()
        _state.update { it.copy(hwEffect = null, appEffect = e) }
        val colors = _state.value.favorites.map { ColorMath.hsvToRgb(it.hue, it.sat, 1f) }
        effectJob = scope.launch {
            engine.run(
                effect = e,
                favoriteColors = colors,
                live = { _state.value.let { LiveParams(it.hue, it.sat, it.bri, it.speed) } },
                emit = ::sendRgb,
            )
        }
    }

    /**
     * Bouton Stop de l'accueil. Le protocole n'a pas de commande « arrêter l'effet » :
     * pour un effet du contrôleur, on renvoie la couleur choisie.
     */
    fun stopAnyEffect() {
        val s = _state.value
        when {
            s.appEffect != null -> stopAppEffect()
            s.hwEffect != null -> applyColor()
        }
    }

    fun stopAppEffect() {
        effectJob?.cancel()
        effectJob = null
        _state.update { it.copy(appEffect = null) }
    }

    // ---------- Diagnostic ----------

    /** Trame libre saisie dans l'écran Diagnostic, envoyée telle quelle. */
    fun sendRaw(bytes: ByteArray) = link.send(KEY_RAW, bytes)

    fun readRssi() = link.readRssi()

    fun clearLog() = link.clearLog()

    // ---------- Interne ----------

    private fun applyColor() {
        stopAppEffect()
        _state.update { it.copy(hwEffect = null) }
        val s = _state.value
        sendRgb(ColorMath.hsvToRgb(s.hue, s.sat, s.bri))
    }

    private fun sendRgb(c: Rgb) = link.send(KEY_COLOR, BjProtocol.color(c.r, c.g, c.b))

    companion object {
        const val KEY_POWER = "power"
        const val KEY_COLOR = "color"
        const val KEY_EFFECT = "effect"
        const val KEY_RAW = "raw"
        private const val SAVE_DEBOUNCE_MS = 300L
    }
}
