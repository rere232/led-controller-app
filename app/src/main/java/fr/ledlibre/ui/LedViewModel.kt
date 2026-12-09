package fr.ledlibre.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import fr.ledlibre.LedLibreApp
import fr.ledlibre.data.Favorite
import fr.ledlibre.data.Scene
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import fr.ledlibre.protocol.Calibration
import fr.ledlibre.protocol.EffectFamily
import fr.ledlibre.protocol.Rgb
import fr.ledlibre.effects.AppEffect

/**
 * Adaptateur entre l'écran et [fr.ledlibre.service.LedController] : aucune logique ici,
 * la connexion et les effets vivent dans le contrôleur, partagé par toute l'app.
 */
class LedViewModel(app: Application) : AndroidViewModel(app) {
    private val controller = (app as LedLibreApp).container.controller

    val state = controller.state
    val status = controller.status
    val devices = controller.foundDevices
    val message = controller.message
    val currentAddress = controller.currentAddress
    val sentLog = controller.sentLog
    val services = controller.services
    val rssi = controller.rssi

    val scenes: StateFlow<List<Scene>> = (app as LedLibreApp).container.scenes.scenes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun startScan() = controller.startScan()
    fun stopScan() = controller.stopScan()
    fun autoConnect() = controller.autoConnect()
    fun connect(address: String) = controller.connect(address)
    fun disconnect() = controller.disconnect()

    fun power(on: Boolean) = controller.power(on)
    fun updateHue(v: Float) = controller.setHue(v)
    fun updateSat(v: Float) = controller.setSat(v)
    fun updateBri(v: Float) = controller.setBri(v)
    fun applyFavorite(f: Favorite) = controller.applyFavorite(f)
    fun addFavorite() = controller.addFavorite()
    fun removeFavorite(index: Int) = controller.removeFavorite(index)
    fun setHardwareEffect(id: Int) = controller.setHardwareEffect(id)
    fun setHardwareEffect(family: EffectFamily, id: Int) = controller.setHardwareEffect(family, id)
    fun setHueSat(h: Float, s: Float) = controller.setHueSat(h, s)
    fun setRgb(c: Rgb) = controller.setRgb(c)
    fun setKelvin(k: Int) = controller.setKelvin(k)
    fun addFavorite(name: String?) = controller.addFavorite(name)
    fun renameFavorite(index: Int, name: String?) = controller.renameFavorite(index, name)
    fun moveFavorite(from: Int, to: Int) = controller.moveFavorite(from, to)
    fun applyScene(scene: Scene) = controller.applyScene(scene)
    fun setCalibration(c: Calibration) = controller.setCalibration(c)
    fun blink() = controller.blink()
    fun startCustomEffect(id: Long, effect: fr.ledlibre.effects.StepEffect) = controller.startCustomEffect(id, effect)
    fun setSunMinutes(m: Int) = controller.setSunMinutes(m)

    // ----- Plusieurs rubans -----
    val connections = controller.connections
    val calibrations = controller.calibrations
    val knownDevices: StateFlow<List<fr.ledlibre.data.DeviceEntity>> = (app as LedLibreApp).container.devices.all
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val groups: StateFlow<List<fr.ledlibre.data.LedGroup>> = (app as LedLibreApp).container.groups.groups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun setTarget(t: fr.ledlibre.schedule.TargetRef) = controller.setTarget(t)
    val drivers = controller.drivers
    fun driverFor(address: String) = controller.driverFor(address)
    fun targetCapabilities(t: fr.ledlibre.schedule.TargetRef = controller.state.value.target) = controller.targetCapabilities(t)
    fun setDriver(address: String, driverId: String?) = controller.setDriver(address, driverId)
    fun forget(address: String) = controller.forget(address)
    fun blink(address: String) = controller.blink(address)
    fun syncClock(address: String) = controller.syncClock(address)
    fun setCalibration(address: String, c: Calibration) = controller.setCalibration(address, c)
    fun setLabel(address: String, nickname: String?, icon: fr.ledlibre.data.SceneIcon) =
        viewModelScope.launch { (getApplication<Application>() as LedLibreApp).container.devices.setLabel(address, nickname, icon) }
    fun saveGroup(g: fr.ledlibre.data.LedGroup) =
        viewModelScope.launch { (getApplication<Application>() as LedLibreApp).container.groups.save(g) }
    fun deleteGroup(id: Long) = viewModelScope.launch {
        val c = (getApplication<Application>() as LedLibreApp).container
        c.groups.delete(id)
        if (controller.state.value.target == fr.ledlibre.schedule.TargetRef.Group(id)) controller.setTarget(fr.ledlibre.schedule.TargetRef.Current)
    }

    // ----- Minuteur de sommeil -----
    fun startSleepTimer(minutes: Int) = controller.startSleepTimer(minutes)
    fun cancelSleepTimer() = controller.cancelSleepTimer()

    val musicLevel = controller.musicLevel
    val musicFailed = controller.musicFailed
    val musicSilent = controller.musicSilent
    val musicError = controller.musicError
    val screenFailed = controller.screenFailed
    val screenError = controller.screenError
    private val container = (app as LedLibreApp).container
    fun startMusic(source: fr.ledlibre.music.MusicSource) = controller.startMusic(source, container.audio(source))
    fun setMusicSettings(m: fr.ledlibre.music.MusicSettings) = controller.setMusicSettings(m)
    fun updateSpeed(v: Int) = controller.setSpeed(v)
    fun startAppEffect(e: AppEffect) = controller.startAppEffect(e)
    fun stopAppEffect() = controller.stopAppEffect()
    fun stopAnyEffect() = controller.stopAnyEffect()
    fun sendRaw(bytes: ByteArray) = controller.sendRaw(bytes)
    fun readRssi() = controller.readRssi()
    fun clearLog() = controller.clearLog()

    /**
     * Quitter l'écran (pas une rotation) libère le ruban pour les autres apps, comme en v1,
     * sauf si un effet tourne : il continue dans le foreground service.
     */
    override fun onCleared() = controller.onUiClosed()
}
