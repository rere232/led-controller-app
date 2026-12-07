package fr.ledlibre.service

import fr.ledlibre.ble.FoundDevice
import fr.ledlibre.ble.GattServiceInfo
import fr.ledlibre.ble.LedLink
import fr.ledlibre.ble.LinkMessage
import fr.ledlibre.ble.LinkStatus
import fr.ledlibre.ble.SentFrame
import fr.ledlibre.data.DeviceRepository
import fr.ledlibre.data.Favorite
import fr.ledlibre.data.LedSettings
import fr.ledlibre.data.Look
import fr.ledlibre.data.Scene
import fr.ledlibre.data.SceneRepository
import fr.ledlibre.data.SceneState
import fr.ledlibre.data.SettingsRepository
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.effects.AppEffectEngine
import fr.ledlibre.effects.LiveParams
import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.Calibration
import fr.ledlibre.protocol.ColorInput
import fr.ledlibre.protocol.ColorMath
import fr.ledlibre.protocol.EffectFamily
import fr.ledlibre.protocol.Rgb
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import fr.ledlibre.effects.StepEffect
import fr.ledlibre.music.AudioFrames
import fr.ledlibre.music.MusicAnalyzer
import fr.ledlibre.music.MusicSettings
import fr.ledlibre.music.MusicSource
import kotlinx.coroutines.launch

/** Effet de l'éditeur en cours : [id] = 0 pour un essai depuis l'éditeur, non enregistré. */
data class RunningCustom(val id: Long, val name: String)

/** Effet du contrôleur sélectionné : famille A (22 effets) ou B (10). */
data class HwEffect(val family: EffectFamily, val id: Int)

/** État complet affiché par l'UI. */
data class LedState(
    val hue: Float = 0f,          // 0..1
    val sat: Float = 1f,          // 0..1
    val bri: Float = 1f,          // 0..1
    val speed: Int = 5,           // 1 lent .. 10 rapide
    /** Dernière commande ON/OFF envoyée ; null tant qu'aucune (le contrôleur ne renvoie jamais son état). */
    val power: Boolean? = null,
    val hwEffect: HwEffect? = null,
    val appEffect: AppEffect? = null,
    val favorites: List<Favorite> = emptyList(),
    /** Calibration du ruban courant. */
    val calibration: Calibration = Calibration(),
    /** Effet maison de l'éditeur en cours (null sinon). */
    val customEffect: RunningCustom? = null,
    val sunMinutes: Int = 20,
    /** Mode musique en cours (null sinon). */
    val music: MusicSource? = null,
    val musicSettings: MusicSettings = MusicSettings(),
) {
    fun toSettings() = LedSettings(hue, sat, bri, speed, favorites, sunMinutes, musicSettings)

    /** Un effet calculé par l'app tourne : la connexion doit survivre à l'écran (foreground service). */
    val effectRunning: Boolean get() = appEffect != null || customEffect != null || music != null

    /** Couleur choisie, à pleine luminosité, en ARGB (pastille, accent dynamique). */
    fun previewArgb(): Int = ColorMath.hsvToRgb(hue, sat, 1f).let { (0xFF shl 24) or (it.r shl 16) or (it.g shl 8) or it.b }

    /** Couleur choisie, luminosité comprise (avant calibration). */
    fun rgb(): Rgb = ColorMath.hsvToRgb(hue, sat, bri)

    /** État actuel sous forme de scène. */
    fun toSceneState() = SceneState(
        power = power ?: true,
        look = appEffect?.let { Look.App(it) }
            ?: hwEffect?.let { Look.Hardware(it.family, it.id) }
            ?: Look.Color(hue, sat),
        bri = bri,
        speed = speed,
    )
}

/**
 * Point d'entrée unique pour piloter le ruban : l'UI aujourd'hui, puis le service,
 * les widgets et les intents. Vit aussi longtemps que l'application, pas que l'écran.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class LedController(
    private val link: LedLink,
    private val settings: SettingsRepository,
    private val devices: DeviceRepository,
    private val scenes: SceneRepository,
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

    /** Vrai tant qu'un travail doit continuer écran éteint (effet maison, plus tard musique et groupes). */
    val backgroundActive: StateFlow<Boolean> = _state.map { it.effectRunning }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val loaded = CompletableDeferred<Unit>()

    init {
        scope.launch {
            val stored = settings.load()
            _state.update {
                it.copy(
                    hue = stored.hue, sat = stored.sat, bri = stored.bri, speed = stored.speed,
                    favorites = stored.favorites, sunMinutes = stored.sunMinutes, musicSettings = stored.music,
                )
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
        // Calibration du ruban courant : rechargée quand on change de ruban ou de réglage.
        scope.launch {
            _address.flatMapLatest { a -> if (a == null) flowOf(Calibration()) else devices.calibration(a) }
                .distinctUntilChanged()
                .collect { cal ->
                    val changed = cal != _state.value.calibration
                    _state.update { it.copy(calibration = cal) }
                    // Couleur fixe affichée : on la renvoie pour voir la calibration tout de suite.
                    val s = _state.value
                    if (changed && s.appEffect == null && s.hwEffect == null && s.power != false) sendRgb(s.rgb())
                }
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

    /** L'écran se ferme : on libère le ruban, sauf si un effet doit continuer en arrière-plan. */
    fun onUiClosed() {
        if (!backgroundActive.value) disconnect()
    }

    /** Notification : ON/OFF selon la dernière commande envoyée. */
    fun togglePower() = power(_state.value.power == false)

    // ---------- Commandes ----------

    fun power(on: Boolean) {
        stopAppEffect()
        _state.update { it.copy(power = on) }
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

    /** Roue chromatique : teinte et saturation d'un seul geste. */
    fun setHueSat(h: Float, s: Float) {
        _state.update { it.copy(hue = h, sat = s) }
        applyColor()
    }

    /** Saisie RVB, hex ou Kelvin : la luminosité devient la valeur (V) de la couleur. */
    fun setRgb(c: Rgb) {
        val hsv = ColorInput.rgbToHsv(c)
        _state.update { it.copy(hue = hsv.h, sat = hsv.s, bri = hsv.v) }
        applyColor()
    }

    fun setKelvin(kelvin: Int) = setRgb(ColorInput.kelvinToRgb(kelvin))

    fun applyFavorite(f: Favorite) {
        _state.update { it.copy(hue = f.hue, sat = f.sat) }
        applyColor()
    }

    fun addFavorite(name: String? = null) =
        _state.update { it.copy(favorites = it.favorites + Favorite(it.hue, it.sat, name?.takeIf(String::isNotBlank))) }

    fun removeFavorite(index: Int) = _state.update {
        if (index in it.favorites.indices) it.copy(favorites = it.favorites.filterIndexed { i, _ -> i != index }) else it
    }

    fun renameFavorite(index: Int, name: String?) = _state.update {
        if (index !in it.favorites.indices) return@update it
        it.copy(favorites = it.favorites.toMutableList().also { l -> l[index] = l[index].copy(name = name?.trim()?.ifEmpty { null }) })
    }

    /** Import d'une sauvegarde : remplace tous les favoris. */
    fun replaceFavorites(list: List<Favorite>) = _state.update { it.copy(favorites = list) }

    /** Glisser-déposer : déplace le favori [from] à la position [to]. */
    fun moveFavorite(from: Int, to: Int) = _state.update {
        if (from !in it.favorites.indices || to !in it.favorites.indices || from == to) return@update it
        it.copy(favorites = it.favorites.toMutableList().also { l -> l.add(to, l.removeAt(from)) })
    }

    fun setHardwareEffect(id: Int) = setHardwareEffect(EffectFamily.A, id)

    fun setHardwareEffect(family: EffectFamily, id: Int) {
        stopAppEffect()
        _state.update { it.copy(hwEffect = HwEffect(family, id)) }
        link.send(KEY_EFFECT, BjProtocol.effect(family, id, BjProtocol.speedByteFor(_state.value.speed)))
    }

    fun setSpeed(v: Int) {
        if (v == _state.value.speed) return
        _state.update { it.copy(speed = v) }
        _state.value.hwEffect?.let { link.send(KEY_EFFECT, BjProtocol.effect(it.family, it.id, BjProtocol.speedByteFor(v))) }
    }

    fun startAppEffect(e: AppEffect) {
        stopAppEffect()
        _state.update { it.copy(hwEffect = null, appEffect = e) }
        val colors = _state.value.favorites.map { ColorMath.hsvToRgb(it.hue, it.sat, 1f) }
        var last: Rgb? = null
        effectJob = scope.launch {
            engine.run(
                effect = e,
                favoriteColors = colors,
                live = ::liveParams,
                emit = { c -> last = c; sendRgb(c) },
                sunMinutes = _state.value.sunMinutes,
            )
            // Effet joué une fois (lever, coucher) : fini, l'état garde la dernière couleur.
            // ensureActive : un effet remplacé entre-temps ne doit pas effacer le nouveau.
            ensureActive()
            finishOnce(last)
        }
    }

    /** Joue un effet de l'éditeur ([id] = 0 : essai sans enregistrement). */
    fun startCustomEffect(id: Long, effect: StepEffect) {
        stopAppEffect()
        _state.update { it.copy(hwEffect = null, customEffect = RunningCustom(id, effect.name)) }
        var last: Rgb? = null
        effectJob = scope.launch {
            engine.runSteps(effect, ::liveParams) { c -> last = c; sendRgb(c) }
            ensureActive()
            finishOnce(last)
        }
    }

    fun setSunMinutes(m: Int) = _state.update { it.copy(sunMinutes = m.coerceIn(5, 60)) }

    // ---------- Mode musique ----------

    private val _musicLevel = MutableStateFlow(0f)

    /** Niveau des basses (0..1), pour l'indicateur de l'UI. */
    val musicLevel: StateFlow<Float> = _musicLevel.asStateFlow()

    private val _musicFailed = MutableStateFlow(false)

    /** La source audio a échoué (micro pris, Visualizer indisponible…). */
    val musicFailed: StateFlow<Boolean> = _musicFailed.asStateFlow()

    /** Démarre le mode musique : chaque trame audio est analysée puis oubliée. */
    fun startMusic(source: MusicSource, audio: AudioFrames) {
        stopAppEffect()
        _musicFailed.value = false
        _state.update { it.copy(hwEffect = null, music = source) }
        effectJob = scope.launch {
            val analyzer = MusicAnalyzer(audio.sampleRate)
            try {
                audio.frames().collect { frame ->
                    val s = _state.value
                    sendRgb(analyzer.process(frame, s.musicSettings, s.bri))
                    _musicLevel.value = analyzer.currentLevel
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _musicFailed.value = true
            }
            ensureActive()
            effectJob = null
            _musicLevel.value = 0f
            _state.update { it.copy(music = null) }
        }
    }

    fun setMusicSettings(m: MusicSettings) = _state.update { it.copy(musicSettings = m) }

    private fun liveParams() = _state.value.let { LiveParams(it.hue, it.sat, it.bri, it.speed) }

    /** Fin naturelle d'un effet « une fois » : la couleur affichée devient la couleur choisie. */
    private fun finishOnce(last: Rgb?) {
        effectJob = null
        _state.update { s ->
            val base = s.copy(appEffect = null, customEffect = null)
            if (last == null) return@update base
            // Teinte et saturation de la dernière trame ; la luminosité reste celle du slider
            // (un coucher de soleil finit éteint : la couleur garde alors la teinte choisie).
            val hsv = ColorInput.rgbToHsv(last)
            if (hsv.v == 0f) base else base.copy(hue = hsv.h, sat = hsv.s)
        }
    }

    /**
     * Bouton Stop de l'accueil. Le protocole n'a pas de commande « arrêter l'effet » :
     * pour un effet du contrôleur, on renvoie la couleur choisie.
     */
    fun stopAnyEffect() {
        val s = _state.value
        when {
            s.effectRunning -> stopAppEffect()
            s.hwEffect != null -> applyColor()
        }
    }

    fun stopAppEffect() {
        effectJob?.cancel()
        effectJob = null
        _musicLevel.value = 0f
        _state.update { it.copy(appEffect = null, customEffect = null, music = null) }
    }

    // ---------- Scènes ----------

    /** Applique un état complet : ON/OFF, puis couleur ou effet, luminosité et vitesse. */
    fun applySceneState(s: SceneState) {
        stopAppEffect()
        if (!s.power) {
            // Rien d'autre que OFF n'est envoyé, mais l'état est retenu pour le prochain allumage.
            _state.update {
                when (val look = s.look) {
                    is Look.Color -> it.copy(hue = look.hue, sat = look.sat, hwEffect = null)
                    is Look.Hardware -> it.copy(hwEffect = HwEffect(look.family, look.id))
                    is Look.App -> it.copy(hwEffect = null)
                }.copy(bri = s.bri, speed = s.speed)
            }
            power(false)
            return
        }
        _state.update { it.copy(power = true, bri = s.bri, speed = s.speed, hwEffect = null) }
        link.send(KEY_POWER, BjProtocol.power(true))
        when (val look = s.look) {
            is Look.Color -> {
                _state.update { it.copy(hue = look.hue, sat = look.sat) }
                applyColor()
            }
            is Look.Hardware -> setHardwareEffect(look.family, look.id)
            is Look.App -> startAppEffect(look.effect)
        }
    }

    fun applyScene(scene: Scene) {
        applySceneState(scene.state)
        if (scene.id != 0L) scope.launch { scenes.markUsed(scene.id) }
    }

    /** Pour les widgets, la tuile et les intents (lot 4). */
    suspend fun applyScene(id: Long): Boolean {
        val scene = scenes.get(id) ?: return false
        applyScene(scene)
        return true
    }

    // ---------- Calibration ----------

    /** Enregistre la calibration du ruban courant ; elle s'applique aussitôt. */
    fun setCalibration(c: Calibration) {
        val address = _address.value
        if (address == null) {
            _state.update { it.copy(calibration = c) }
            return
        }
        scope.launch { devices.setCalibration(address, c) }
    }

    /** Identification : 3 flashs blancs, puis retour à la couleur choisie. */
    fun blink() {
        stopAppEffect()
        scope.launch {
            repeat(3) {
                link.send(KEY_COLOR, BjProtocol.color(255, 255, 255))
                kotlinx.coroutines.delay(BLINK_MS)
                link.send(KEY_COLOR, BjProtocol.color(0, 0, 0))
                kotlinx.coroutines.delay(BLINK_MS)
            }
            val s = _state.value
            when (val hw = s.hwEffect) {
                null -> sendRgb(s.rgb())
                else -> link.send(KEY_EFFECT, BjProtocol.effect(hw.family, hw.id, BjProtocol.speedByteFor(s.speed)))
            }
        }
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
        sendRgb(_state.value.rgb())
    }

    /** Toute couleur passe par la calibration du ruban (facteurs, gamma, ordre des canaux). */
    private fun sendRgb(c: Rgb) {
        val out = _state.value.calibration.apply(c)
        link.send(KEY_COLOR, BjProtocol.color(out.r, out.g, out.b))
    }

    companion object {
        const val KEY_POWER = "power"
        const val KEY_COLOR = "color"
        const val KEY_EFFECT = "effect"
        const val KEY_RAW = "raw"
        private const val SAVE_DEBOUNCE_MS = 300L
        private const val BLINK_MS = 250L
    }
}
