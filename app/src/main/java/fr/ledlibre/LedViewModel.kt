package fr.ledlibre

import android.app.Application
import android.content.Context
import android.graphics.Color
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
enum class AppEffect(val label: String) {
    RAINBOW("Arc-en-ciel doux"),
    FAVORITES("Cycle des favoris"),
    CANDLE("Bougie"),
    BREATHE("Respiration"),
}

class LedViewModel(app: Application) : AndroidViewModel(app) {

    val ble = LedBle(app, viewModelScope)
    private val prefs = app.getSharedPreferences("ledlibre", Context.MODE_PRIVATE)

    var hue by mutableFloatStateOf(prefs.getFloat("hue", 0f)); private set          // 0..1
    var sat by mutableFloatStateOf(prefs.getFloat("sat", 1f)); private set          // 0..1
    var bri by mutableFloatStateOf(prefs.getFloat("bri", 1f)); private set          // 0..1
    var speed by mutableIntStateOf(prefs.getInt("speed", 5)); private set           // 1 lent .. 10 rapide
    var hwEffect by mutableStateOf<Int?>(null); private set
    var appEffect by mutableStateOf<AppEffect?>(null); private set

    val favorites = mutableStateListOf<Pair<Float, Float>>().apply {
        prefs.getString("favs", null)?.split(";")?.forEach { e ->
            val p = e.split(",")
            if (p.size == 2) {
                val h = p[0].toFloatOrNull(); val s = p[1].toFloatOrNull()
                if (h != null && s != null) add(h to s)
            }
        }
        if (isEmpty()) addAll(listOf(0f to 1f, 0.08f to 1f, 0.33f to 1f, 0.6f to 1f, 0.8f to 1f, 0f to 0f))
    }

    private var job: Job? = null

    // ---------- Connexion ----------

    fun autoConnect() {
        val last = prefs.getString("last", null)
        if (last != null && ble.status.value == LedBle.Status.IDLE) ble.connect(last)
    }

    fun connect(address: String) {
        prefs.edit().putString("last", address).apply()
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

    fun applyFavorite(f: Pair<Float, Float>) {
        hue = f.first; sat = f.second
        applyColor()
    }

    fun addFavorite() {
        favorites.add(hue to sat)
        saveFavs()
    }

    fun removeFavorite(index: Int) {
        if (index in favorites.indices) favorites.removeAt(index)
        saveFavs()
    }

    fun setHardwareEffect(id: Int) {
        stopAppEffect()
        hwEffect = id
        ble.send("effect", BjProtocol.effect(id, 11 - speed))
    }

    fun updateSpeed(v: Int) {
        if (v == speed) return
        speed = v
        save()
        hwEffect?.let { ble.send("effect", BjProtocol.effect(it, 11 - speed)) }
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
                    val cols = favorites.toList().ifEmpty { listOf(0f to 1f, 0.33f to 1f, 0.66f to 1f) }
                    var i = 0
                    while (isActive) {
                        val a = rgbOf(cols[i % cols.size].first, cols[i % cols.size].second, 1f)
                        val b = rgbOf(cols[(i + 1) % cols.size].first, cols[(i + 1) % cols.size].second, 1f)
                        val duration = 11_000L - speed * 1_000L       // 10 s .. 1 s par transition
                        val steps = (duration / 40).toInt().coerceAtLeast(1)
                        for (s in 0..steps) {
                            val t = s.toFloat() / steps
                            sendRgb(
                                lerp(a[0], b[0], t) * bri,
                                lerp(a[1], b[1], t) * bri,
                                lerp(a[2], b[2], t) * bri,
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
        val c = Color.HSVToColor(floatArrayOf((h * 360f).coerceIn(0f, 359.99f), s, v))
        return floatArrayOf(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat())
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun save() {
        prefs.edit()
            .putFloat("hue", hue).putFloat("sat", sat).putFloat("bri", bri)
            .putInt("speed", speed)
            .apply()
    }

    private fun saveFavs() {
        prefs.edit().putString("favs", favorites.joinToString(";") { "${it.first},${it.second}" }).apply()
    }

    override fun onCleared() {
        ble.disconnect()
    }
}
