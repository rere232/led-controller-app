package fr.ledlibre.service

import fr.ledlibre.ble.ConnectionPhase
import fr.ledlibre.ble.ConnectionState
import fr.ledlibre.ble.FoundDevice
import fr.ledlibre.data.AutomationRepository
import fr.ledlibre.data.GroupRepository
import fr.ledlibre.schedule.TargetRef
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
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
import fr.ledlibre.protocol.drivers.Capabilities
import fr.ledlibre.protocol.drivers.Drivers
import fr.ledlibre.protocol.drivers.LedCommand
import fr.ledlibre.protocol.drivers.LedDriver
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
import fr.ledlibre.music.SilenceDetector
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
    /** Le ruban suit les couleurs de l'écran. */
    val screenSync: Boolean = false,
    val musicSettings: MusicSettings = MusicSettings(),
    /** Qui reçoit les commandes : ruban courant, ruban précis ou groupe. */
    val target: TargetRef = TargetRef.Current,
    /** Minuteur de sommeil : heure de fin (horloge murale), null s'il ne tourne pas. */
    val sleepEndsAt: Long? = null,
) {
    fun toSettings() = LedSettings(hue, sat, bri, speed, favorites, sunMinutes, musicSettings)

    /** Un effet calculé par l'app tourne : la connexion doit survivre à l'écran (foreground service). */
    val effectRunning: Boolean get() = appEffect != null || customEffect != null || music != null || screenSync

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
    private val groups: GroupRepository? = null,
    private val automation: AutomationRepository? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(LedState())
    val state: StateFlow<LedState> = _state.asStateFlow()

    val status: StateFlow<LinkStatus> get() = link.status
    val foundDevices: StateFlow<List<FoundDevice>> get() = link.devices
    val message: StateFlow<LinkMessage?> get() = link.message
    val sentLog: StateFlow<List<SentFrame>> get() = link.sentLog
    val services: StateFlow<List<GattServiceInfo>> get() = link.services
    val rssi: StateFlow<Int?> get() = link.rssi

    /** État de chaque connexion, par adresse (statut par ruban). */
    val connections: StateFlow<Map<String, ConnectionState>> get() = link.connections

    /** Membres de chaque groupe, tenus à jour depuis la base. */
    private val groupMembers = MutableStateFlow<Map<Long, Set<String>>>(emptyMap())

    /** Calibration de chaque ruban mémorisé. */
    private val _calibrations = MutableStateFlow<Map<String, Calibration>>(emptyMap())
    val calibrations: StateFlow<Map<String, Calibration>> = _calibrations.asStateFlow()

    /** Commandes en cours hors de l'écran (horaire, tuile, intent) : le service doit rester actif. */
    private val busy = MutableStateFlow(0)

    /**
     * Pilote de chaque ruban mémorisé (choix manuel, sinon détection par le nom).
     * Déclaré avant les blocs init, qui le remplissent depuis une coroutine.
     */
    private val _drivers = MutableStateFlow<Map<String, LedDriver>>(emptyMap())
    val drivers: StateFlow<Map<String, LedDriver>> = _drivers.asStateFlow()

    init {
        // La couche BLE se connecte selon le pilote de chaque ruban (caractéristique, écriture, notifications).
        link.setDriverResolver(::driverFor)
    }

    private val _address = MutableStateFlow<String?>(null)

    /** Adresse du ruban visé (dernier connecté ou en cours de connexion). */
    val currentAddress: StateFlow<String?> = _address.asStateFlow()

    private var effectJob: Job? = null

    /** Vrai tant qu'un travail doit continuer écran éteint (effet maison, plus tard musique et groupes). */
    val backgroundActive: StateFlow<Boolean> =
        combine(_state, busy) { s, b -> s.effectRunning || s.sleepEndsAt != null || b > 0 }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, false)

    private val loaded = CompletableDeferred<Unit>()

    /**
     * Première lecture des appareils faite : pilotes et calibrations connus avant le premier envoi.
     * Déclaré AVANT les blocs init : les propriétés s'initialisent dans l'ordre du fichier, et une
     * coroutine lancée plus haut verrait sinon un champ encore vide (blocage au démarrage).
     */
    private val devicesLoaded = CompletableDeferred<Unit>()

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

    init {
        groups?.let { repo ->
            scope.launch { repo.groups.collect { list -> groupMembers.value = list.associate { it.id to it.members } } }
        }
        scope.launch {
            devices.all.collect { list ->
                _calibrations.value = list.associate { it.address to it.calibration() }
                _drivers.value = list.associate { it.address to Drivers.resolve(it.driver, it.name) }
                devicesLoaded.complete(Unit)
            }
        }
    }

    suspend fun awaitLoaded() {
        loaded.await()
        devicesLoaded.await()
    }

    // ---------- Cible ----------

    /** Adresses visées par les commandes. */
    fun targetAddresses(t: TargetRef = _state.value.target): List<String> = when (t) {
        TargetRef.Current -> listOfNotNull(_address.value)
        is TargetRef.Device -> listOf(t.address)
        is TargetRef.Group -> groupMembers.value[t.id].orEmpty().toList()
    }

    /** Change de cible : connecte ses rubans, libère les autres (les connexions BLE sont limitées). */
    fun setTarget(t: TargetRef, persist: Boolean = true) {
        if (t is TargetRef.Device) _address.value = t.address
        _state.update { it.copy(target = t) }
        syncConnections()
        if (persist) targetToSave.value = t
    }

    /**
     * Cible à mémoriser. Un seul collecteur, dans l'ordre : deux changements rapides ne peuvent pas
     * finir enregistrés à l'envers (une sauvegarde lancée par changement le permettait).
     */
    private val targetToSave = MutableStateFlow<TargetRef?>(null)

    init {
        automation?.let { a ->
            scope.launch {
                targetToSave.collect { t -> if (t != null) a.update { it.copy(currentTarget = t) } }
            }
        }
    }

    private fun syncConnections() {
        val wanted = targetAddresses().toSet()
        wanted.forEach(link::connect)
        (link.connections.value.keys - wanted).forEach(link::disconnect)
    }

    /**
     * Envoie [command] à chaque ruban de la cible, traduite par SON pilote (en parallèle : une file
     * par ruban). Un pilote qui ne sait pas faire (aucune trame) ne reçoit rien.
     */
    private fun broadcast(key: String, command: LedCommand) {
        val addresses = targetAddresses()
        if (addresses.isEmpty()) {
            sendFrames(null, key, Drivers.default.encode(command))
        } else {
            addresses.forEach { a -> send(a, key, command) }
        }
    }

    /** Envoie [command] à un seul ruban, traduite par son pilote. */
    private fun send(address: String, key: String, command: LedCommand) = sendFrames(address, key, driverFor(address).encode(command))

    /**
     * Met en file les trames d'une commande ; [address] null = tous les rubans connectés. Une commande
     * en plusieurs trames garde son ordre : clés `key`, `key.1`, `key.2`… (chacune remplace sa devancière).
     */
    private fun sendFrames(address: String?, key: String, frames: List<ByteArray>) {
        frames.forEachIndexed { i, f ->
            val k = if (i == 0) key else "$key.$i"
            if (address == null) link.send(k, f) else link.send(address, k, f)
        }
    }

    // ---------- Pilotes ----------

    /** Pilote d'un ruban : connu, sinon détecté d'après le nom vu au scan, sinon le pilote par défaut. */
    fun driverFor(address: String): LedDriver = _drivers.value[address]
        ?: Drivers.detect(link.devices.value.firstOrNull { it.address == address }?.name)
        ?: Drivers.default

    /** Ce que la cible actuelle sait faire (union : il suffit qu'un ruban sache). */
    fun targetCapabilities(t: TargetRef = _state.value.target): Capabilities {
        val ds = targetAddresses(t).map(::driverFor).ifEmpty { listOf(Drivers.default) }
        return Capabilities.union(ds.map { it.capabilities })
    }

    /** Choix manuel du pilote d'un ruban ; null = automatique. */
    fun setDriver(address: String, driverId: String?) {
        scope.launch { devices.setDriver(address, driverId) }
    }

    // ---------- Commandes hors de l'écran ----------

    /**
     * Pour les horaires, la tuile, les widgets et les intents : se connecte à [target] (si besoin
     * en reprenant le dernier ruban), attend la connexion ([timeoutMs] au plus), exécute [block],
     * laisse le temps aux trames de partir. Le service reste actif pendant ce temps.
     */
    suspend fun runInBackground(target: TargetRef? = null, timeoutMs: Long = 20_000, block: suspend () -> Unit) {
        busy.update { it + 1 }
        try {
            awaitLoaded()
            if (_address.value == null) _address.value = devices.lastAddress()
            if (target != null && target != _state.value.target) setTarget(target, persist = false) else syncConnections()
            // Aucun ruban connu : rien à attendre.
            if (targetAddresses().isNotEmpty()) {
                withTimeoutOrNull(timeoutMs) {
                    link.connections.first { m -> targetAddresses().any { m[it]?.phase == ConnectionPhase.CONNECTED } }
                }
            }
            block()
            delay(FLUSH_MS)
        } finally {
            busy.update { it - 1 }
        }
    }

    /** Met le contrôleur à l'heure locale (trame d'horloge, à valider sur le vrai ruban). */
    fun syncClock(nowMillis: Long = clock()) = broadcast(KEY_CLOCK, clockCommand(nowMillis))

    /** Heure UTC + décalage horaire en heures (comme MohuanLED). Ignorée par les pilotes sans horloge. */
    private fun clockCommand(nowMillis: Long): LedCommand {
        val offsetHours = java.util.TimeZone.getDefault().getOffset(nowMillis) / 3_600_000
        return LedCommand.SetClock(nowMillis / 1000, offsetHours)
    }

    /** Envoie une programmation exécutée par le contrôleur lui-même (ON/OFF à heure fixe). */
    fun sendControllerSchedule(on: Boolean, weekMask: Int, hour: Int, minute: Int, enabled: Boolean = true) {
        syncClock()
        broadcast(KEY_SCHEDULE, LedCommand.Schedule(on, weekMask, hour, minute, enabled))
    }

    // ---------- Minuteur de sommeil ----------

    private var sleepJob: Job? = null
    private var sleepStartBri = 1f

    fun startSleepTimer(minutes: Int) = startSleepTimerMs(minutes.coerceIn(SLEEP_MIN, SLEEP_MAX) * 60_000L)

    /** Extinction progressive : la luminosité descend jusqu'à 0, puis OFF ; la luminosité choisie est rétablie. */
    fun startSleepTimerMs(durationMs: Long) {
        cancelSleepTimer()
        sleepStartBri = _state.value.bri
        _state.update { it.copy(sleepEndsAt = clock() + durationMs) }
        sleepJob = scope.launch {
            val steps = (durationMs / SLEEP_STEP_MS).coerceAtLeast(1)
            val stepMs = durationMs / steps
            for (i in 1..steps) {
                delay(stepMs)
                val b = sleepStartBri * (1f - i.toFloat() / steps)
                _state.update { it.copy(bri = b) }
                val s = _state.value
                // Couleur fixe : on l'envoie ; effet maison : la luminosité est lue en direct.
                // Effet du contrôleur : pas de commande de luminosité, il s'éteindra à la fin.
                if (!s.effectRunning && s.hwEffect == null && s.power != false) sendRgb(s.rgb())
            }
            power(false)
            _state.update { it.copy(bri = sleepStartBri, sleepEndsAt = null) }
            sleepJob = null
        }
    }

    fun cancelSleepTimer() {
        val job = sleepJob ?: return
        job.cancel()
        sleepJob = null
        _state.update { it.copy(bri = sleepStartBri, sleepEndsAt = null) }
        val s = _state.value
        if (!s.effectRunning && s.hwEffect == null && s.power != false) sendRgb(s.rgb())
    }

    // ---------- Connexion ----------

    fun startScan() = link.startScan()
    fun stopScan() = link.stopScan()

    fun autoConnect() {
        scope.launch {
            awaitLoaded()
            if (link.status.value != LinkStatus.IDLE) return@launch
            _address.value = _address.value ?: devices.lastAddress()
            val saved = automation?.load()?.currentTarget ?: TargetRef.Current
            setTarget(saved, persist = false)
        }
    }

    /** Connexion à un ruban depuis la liste : il devient la cible (les autres rubans sont libérés). */
    fun connect(address: String) {
        val name = link.devices.value.firstOrNull { it.address == address }?.name
        scope.launch { devices.remember(address, name) }
        _address.value = address
        setTarget(TargetRef.Current)
    }

    /** Un ruban de la cible vient de se connecter : on le note comme vu. */
    fun rememberConnected(address: String) {
        scope.launch { devices.remember(address, link.devices.value.firstOrNull { it.address == address }?.name) }
    }

    fun disconnect() {
        stopAppEffect()
        link.disconnect()
    }

    /** L'écran se ferme : on libère le ruban, sauf si un effet doit continuer en arrière-plan. */
    fun onUiClosed() {
        if (!backgroundActive.value) disconnect()
    }

    /** Notification, tuile : ON/OFF selon la dernière commande envoyée (inconnue : on allume). */
    fun togglePower() = power(_state.value.power != true)

    // ---------- Commandes ----------

    fun power(on: Boolean) {
        stopAppEffect()
        _state.update { it.copy(power = on) }
        broadcast(KEY_POWER, LedCommand.Power(on))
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
        broadcast(KEY_EFFECT, LedCommand.Effect(family, id, _state.value.speed))
    }

    fun setSpeed(v: Int) {
        if (v == _state.value.speed) return
        _state.update { it.copy(speed = v) }
        _state.value.hwEffect?.let { hw -> broadcast(KEY_EFFECT, LedCommand.Effect(hw.family, hw.id, v)) }
    }

    /** [sunMinutes] : durée du lever/coucher pour cette fois (réveil lumineux), sinon le réglage. */
    fun startAppEffect(e: AppEffect, sunMinutes: Int? = null) {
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
                sunMinutes = sunMinutes ?: _state.value.sunMinutes,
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
    private val _musicSilent = MutableStateFlow(false)

    /** La source ne renvoie que du silence depuis plusieurs secondes (capture bloquée ?). */
    val musicSilent: StateFlow<Boolean> = _musicSilent.asStateFlow()

    fun startMusic(source: MusicSource, audio: AudioFrames) {
        stopAppEffect()
        _musicFailed.value = false
        _musicError.value = null
        _musicSilent.value = false
        _state.update { it.copy(hwEffect = null, music = source) }
        effectJob = scope.launch {
            // Créés à la première trame : la fréquence réelle n'est connue qu'une fois la source ouverte.
            var analyzer: MusicAnalyzer? = null
            var silence: SilenceDetector? = null
            try {
                audio.frames().collect { frame ->
                    val analyzer = analyzer ?: MusicAnalyzer(audio.sampleRate).also { analyzer = it }
                    val silence = silence ?: SilenceDetector(audio.sampleRate).also { silence = it }
                    val silent = silence.feed(frame)
                    if (silent != _musicSilent.value) _musicSilent.value = silent
                    val s = _state.value
                    sendRgb(analyzer.process(frame, s.musicSettings, s.bri))
                    _musicLevel.value = analyzer.currentLevel
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                reportMusicFailure(e)
            }
            ensureActive()
            effectJob = null
            _musicLevel.value = 0f
            _musicSilent.value = false
            _state.update { it.copy(music = null) }
        }
    }

    private val _musicError = MutableStateFlow<String?>(null)

    /** Détail technique de la dernière panne de source audio (affiché pour le diagnostic). */
    val musicError: StateFlow<String?> = _musicError.asStateFlow()

    /** La capture n'a pas pu démarrer (autorisation refusée, source indisponible). */
    fun reportMusicFailure(e: Throwable? = null) {
        _musicError.value = e?.let { "${it::class.java.simpleName}: ${it.message}" }
        _musicFailed.value = true
    }

    fun setMusicSettings(m: MusicSettings) = _state.update { it.copy(musicSettings = m) }

    // ---------- Suivre l'écran ----------

    private val _screenFailed = MutableStateFlow(false)

    /** La capture de l'écran n'a pas pu démarrer ou s'est interrompue sur une erreur. */
    val screenFailed: StateFlow<Boolean> = _screenFailed.asStateFlow()

    /** Le ruban prend la couleur dominante de l'écran, lissée, à la luminosité choisie. */
    fun startScreenSync(colors: kotlinx.coroutines.flow.Flow<Rgb>) {
        stopAppEffect()
        _screenFailed.value = false
        _state.update { it.copy(hwEffect = null, screenSync = true) }
        effectJob = scope.launch {
            val smoother = fr.ledlibre.screen.ColorSmoother(SCREEN_SMOOTHING)
            try {
                colors.collect { c ->
                    val bri = _state.value.bri
                    val s = smoother.next(c)
                    sendRgb(Rgb((s.r * bri).roundToInt(), (s.g * bri).roundToInt(), (s.b * bri).roundToInt()))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                reportScreenFailure(e)
            }
            ensureActive()
            effectJob = null
            _state.update { it.copy(screenSync = false) }
        }
    }

    private val _screenError = MutableStateFlow<String?>(null)

    /** Détail technique de la dernière panne de capture de l'écran. */
    val screenError: StateFlow<String?> = _screenError.asStateFlow()

    fun reportScreenFailure(e: Throwable? = null) {
        _screenError.value = e?.let { "${it::class.java.simpleName}: ${it.message}" }
        _screenFailed.value = true
    }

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
        _musicSilent.value = false
        _state.update { it.copy(appEffect = null, customEffect = null, music = null, screenSync = false) }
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
        broadcast(KEY_POWER, LedCommand.Power(true))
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

    /** Calibration d'un ruban précis (écran de détail). */
    fun calibrationOf(address: String): Calibration = calibrations.value[address] ?: Calibration()

    fun setCalibration(address: String, c: Calibration) {
        _calibrations.update { it + (address to c) }
        if (address == _address.value) _state.update { it.copy(calibration = c) }
        scope.launch { devices.setCalibration(address, c) }
        val s = _state.value
        if (address in targetAddresses() && !s.effectRunning && s.hwEffect == null && s.power != false) {
            val out = c.apply(s.rgb())
            send(address, KEY_COLOR, LedCommand.Color(out.r, out.g, out.b))
        }
    }

    /** Enregistre la calibration du ruban courant ; elle s'applique aussitôt. */
    fun setCalibration(c: Calibration) {
        val address = _address.value
        if (address == null) {
            _state.update { it.copy(calibration = c) }
            return
        }
        scope.launch { devices.setCalibration(address, c) }
    }

    /** Oublier un ruban : déconnecté, retiré de la liste et des groupes. */
    fun forget(address: String) {
        link.disconnect(address)
        if (_address.value == address) _address.value = null
        scope.launch {
            devices.forget(address)
            groups?.removeDevice(address)
        }
    }

    /** Identification d'un seul ruban : 3 flashs blancs, puis retour à la couleur choisie. */
    fun blink(address: String) {
        scope.launch {
            repeat(3) {
                send(address, KEY_COLOR, LedCommand.Color(255, 255, 255))
                delay(BLINK_MS)
                send(address, KEY_COLOR, LedCommand.Color(0, 0, 0))
                delay(BLINK_MS)
            }
            val out = calibrationOf(address).apply(_state.value.rgb())
            send(address, KEY_COLOR, LedCommand.Color(out.r, out.g, out.b))
        }
    }

    /** Met un seul ruban à l'heure. */
    fun syncClock(address: String) {
        send(address, KEY_CLOCK, clockCommand(clock()))
    }

    /** Identification : 3 flashs blancs, puis retour à la couleur choisie. */
    fun blink() {
        stopAppEffect()
        scope.launch {
            repeat(3) {
                broadcast(KEY_COLOR, LedCommand.Color(255, 255, 255))
                kotlinx.coroutines.delay(BLINK_MS)
                broadcast(KEY_COLOR, LedCommand.Color(0, 0, 0))
                kotlinx.coroutines.delay(BLINK_MS)
            }
            val s = _state.value
            when (val hw = s.hwEffect) {
                null -> sendRgb(s.rgb())
                else -> broadcast(KEY_EFFECT, LedCommand.Effect(hw.family, hw.id, s.speed))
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

    /** Toute couleur passe par la calibration de chaque ruban (facteurs, gamma, ordre des canaux). */
    private fun sendRgb(c: Rgb) {
        val addresses = targetAddresses()
        if (addresses.isEmpty()) {
            val out = _state.value.calibration.apply(c)
            sendFrames(null, KEY_COLOR, Drivers.default.encode(LedCommand.Color(out.r, out.g, out.b)))
            return
        }
        for (a in addresses) {
            val cal = if (a == _address.value) _state.value.calibration else calibrations.value[a] ?: Calibration()
            val out = cal.apply(c)
            send(a, KEY_COLOR, LedCommand.Color(out.r, out.g, out.b))
        }
    }

    companion object {
        /** Lissage du mode « suivre l'écran » : doux, sans retard gênant. */
        private const val SCREEN_SMOOTHING = 0.6f
        const val KEY_POWER = "power"
        const val KEY_COLOR = "color"
        const val KEY_EFFECT = "effect"
        const val KEY_RAW = "raw"
        const val KEY_CLOCK = "clock"
        const val KEY_SCHEDULE = "schedule"
        const val SLEEP_MIN = 5
        const val SLEEP_MAX = 60
        private const val SLEEP_STEP_MS = 2_000L
        private const val FLUSH_MS = 1_500L
        private const val SAVE_DEBOUNCE_MS = 300L
        private const val BLINK_MS = 250L
    }
}
