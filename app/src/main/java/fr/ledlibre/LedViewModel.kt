package fr.ledlibre

import fr.ledlibre.ble.LedBle
import fr.ledlibre.data.Favorite
import fr.ledlibre.data.LedSettings
import fr.ledlibre.ble.LinkStatus
import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.ColorMath

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Effets calculés par l'app (l'app doit rester ouverte). */
enum class AppEffect { RAINBOW, FAVORITES, CANDLE, BREATHE }

class LedViewModel(app: Application) : AndroidViewModel(app) {

    val ble = LedBle(app, viewModelScope)
    private val container = (app as LedLibreApp).container

    var hue by mutableFloatStateOf(0f); private set          // 0..1
    var sat by mutableFloatStateOf(1f); private set          // 0..1
    var bri by mutableFloatStateOf(1f); private set          // 0..1
    var speed by mutableIntStateOf(5); private set           // 1 lent .. 10 rapide
    var hwEffect by mutableStateOf<Int?>(null); private set
    var appEffect by mutableStateOf<AppEffect?>(null); private set

    val favorites = mutableStateListOf<Favorite>()

    private var job: Job? = null
    private val loaded = viewModelScope.launch {
        val s = container.settings.load()
        hue = s.hue; sat = s.sat; bri = s.bri; speed = s.speed
        favorites.addAll(s.favorites)
    }

    // ---------- Connexion ----------

    fun autoConnect() {
        viewModelScope.launch {
            val last = container.devices.lastAddress()
            if (last != null && ble.status.value == LinkStatus.IDLE) ble.connect(last)
        }
    }

    fun connect(address: String) {
        val name = ble.devices.value.firstOrNull { it.address == address }?.name
        viewModelScope.launch { container.devices.remember(address, name) }
        ble.connect(address)
    }

    fun disconnect() {
        stopAppEffect()
        ble.disconnect()
    }

    // ---------- Commandes ----------

    fun power(on: Boolean) {
        stopAppEffect()
        ble.send("power", BjProtocol.power(on))
    }

    fun updateHue(v: Float) { hue = v; applyColor() }
    fun updateSat(v: Float) { sat = v; applyColor() }

    fun updateBri(v: Float) {
        bri = v
        save()
        // Pendant un effet de l'app, la luminosité est prise en compte en direct.
        if (appEffect == null) applyColor()
    }

    fun applyFavorite(f: Favorite) {
        hue = f.hue; sat = f.sat
        applyColor()
    }

    fun addFavorite() {
        favorites.add(Favorite(hue, sat))
        save()
    }

    fun removeFavorite(index: Int) {
        if (index in favorites.indices) favorites.removeAt(index)
        save()
    }

    fun setHardwareEffect(id: Int) {
        stopAppEffect()
        hwEffect = id
        ble.send("effect", BjProtocol.effect(id, BjProtocol.speedByteFor(speed)))
    }

    fun updateSpeed(v: Int) {
        if (v == speed) return
        speed = v
        save()
        hwEffect?.let { ble.send("effect", BjProtocol.effect(it, BjProtocol.speedByteFor(speed))) }
    }

    fun startAppEffect(e: AppEffect) {
        stopAppEffect()
        hwEffect = null
        appEffect = e
        job = viewModelScope.launch {
            when (e) {
                AppEffect.RAINBOW -> {
                    var h = hue
                    while (isActive) {
                        // un tour complet en 60 s (lent) à 4 s (rapide)
                        val period = 60f - (speed - 1) * (56f / 9f)
                        h = (h + 0.04f / period) % 1f
                        sendHsv(h, 1f, bri)
                        delay(40)
                    }
                }
                AppEffect.FAVORITES -> {
                    val cols = favorites.toList().ifEmpty { listOf(Favorite(0f, 1f), Favorite(0.33f, 1f), Favorite(0.66f, 1f)) }
                    var i = 0
                    while (isActive) {
                        val a = rgbOf(cols[i % cols.size].hue, cols[i % cols.size].sat, 1f)
                        val b = rgbOf(cols[(i + 1) % cols.size].hue, cols[(i + 1) % cols.size].sat, 1f)
                        val duration = 11_000L - speed * 1_000L       // 10 s .. 1 s par transition
                        val steps = (duration / 40).toInt().coerceAtLeast(1)
                        for (s in 0..steps) {
                            val t = s.toFloat() / steps
                            sendRgb(
                                ColorMath.lerp(a[0], b[0], t) * bri,
                                ColorMath.lerp(a[1], b[1], t) * bri,
                                ColorMath.lerp(a[2], b[2], t) * bri,
                            )
                            delay(40)
                        }
                        delay(300)
                        i++
                    }
                }
                AppEffect.CANDLE -> {
                    var level = 0.8f
                    while (isActive) {
                        val target = 0.45f + Random.nextFloat() * 0.55f
                        level += (target - level) * 0.5f
                        val v = level * bri
                        sendRgb(255f * v, 85f * v, 10f * v)
                        delay(50L + Random.nextLong(90L + (10 - speed) * 15L))
                    }
                }
                AppEffect.BREATHE -> {
                    var t = 0f
                    while (isActive) {
                        val period = 10f - (speed - 1) * (8f / 9f)        // 10 s .. 2 s
                        t = (t + 0.04f / period) % 1f
                        val v = 0.05f + 0.95f * (0.5f - 0.5f * kotlin.math.cos(t * 2f * Math.PI.toFloat()))
                        sendHsv(hue, sat, v * bri)
                        delay(40)
                    }
                }
            }
        }
    }

    fun stopAppEffect() {
        job?.cancel()
        job = null
        appEffect = null
    }

    // ---------- Interne ----------

    private fun applyColor() {
        stopAppEffect()
        hwEffect = null
        sendHsv(hue, sat, bri)
        save()
    }

    private fun sendHsv(h: Float, s: Float, v: Float) {
        val c = rgbOf(h, s, v)
        sendRgb(c[0], c[1], c[2])
    }

    private fun sendRgb(r: Float, g: Float, b: Float) {
        ble.send("color", BjProtocol.color(r.toInt(), g.toInt(), b.toInt()))
    }

    private fun rgbOf(h: Float, s: Float, v: Float): FloatArray {
        val c = ColorMath.hsvToRgb(h, s, v)
        return floatArrayOf(c.r.toFloat(), c.g.toFloat(), c.b.toFloat())
    }

    private fun save() {
        if (!loaded.isCompleted) return // ne pas écraser les réglages avant de les avoir lus
        val s = LedSettings(hue, sat, bri, speed, favorites.toList())
        viewModelScope.launch { container.settings.save(s) }
    }

    override fun onCleared() {
        ble.disconnect()
    }
}
