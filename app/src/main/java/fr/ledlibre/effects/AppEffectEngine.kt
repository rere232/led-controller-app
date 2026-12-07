package fr.ledlibre.effects

import fr.ledlibre.protocol.ColorMath
import fr.ledlibre.protocol.Rgb
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Effets calculés par l'app, envoyés trame par trame. Les 4 premiers viennent de la v1. */
enum class AppEffect {
    RAINBOW, FAVORITES, CANDLE, BREATHE,
    POLICE, FIREPLACE, AURORA,

    /** Joués une seule fois, sur une durée réglable (5 à 60 min). */
    SUNRISE, SUNSET;

    val playsOnce get() = this == SUNRISE || this == SUNSET
}

/** Réglages lus à chaque pas : la luminosité et la vitesse s'appliquent en direct. */
data class LiveParams(val hue: Float, val sat: Float, val bri: Float, val speed: Int)

/**
 * Moteur des effets maison, en pur Kotlin : le temps passe par `delay`, donc il se teste
 * avec une horloge simulée (kotlinx-coroutines-test). Comportement identique à la v1.
 */
class AppEffectEngine(private val random: Random = Random.Default) {

    /**
     * Tourne jusqu'à l'annulation de la coroutine.
     * @param favoriteColors couleurs (pleine luminosité) pour l'effet FAVORITES
     * @param emit reçoit chaque couleur à envoyer
     */
    suspend fun run(
        effect: AppEffect,
        favoriteColors: List<Rgb>,
        live: () -> LiveParams,
        emit: (Rgb) -> Unit,
        sunMinutes: Int = DEFAULT_SUN_MINUTES,
    ) {
        when (effect) {
            AppEffect.RAINBOW -> rainbow(live, emit)
            AppEffect.FAVORITES -> favorites(favoriteColors.ifEmpty { DEFAULT_CYCLE }, live, emit)
            AppEffect.CANDLE -> candle(live, emit)
            AppEffect.BREATHE -> breathe(live, emit)
            AppEffect.POLICE -> police(live, emit)
            AppEffect.FIREPLACE -> fireplace(live, emit)
            AppEffect.AURORA -> aurora(live, emit)
            AppEffect.SUNRISE -> runSteps(BuiltInSteps.sunrise(sunMinutes), live, emit)
            AppEffect.SUNSET -> runSteps(BuiltInSteps.sunset(sunMinutes), live, emit)
        }
    }

    /**
     * Joue un effet à étapes (éditeur ou effet fourni), la luminosité appliquée en direct.
     * Revient quand un effet « une fois » est fini, après avoir envoyé sa dernière couleur.
     */
    suspend fun runSteps(effect: StepEffect, live: () -> LiveParams, emit: (Rgb) -> Unit) {
        if (effect.steps.isEmpty()) return
        var elapsed = 0L
        while (currentCoroutineContext().isActive) {
            val c = effect.frameAt(elapsed)
            if (c == null) {
                effect.lastColor?.let { emit(scaled(it, live().bri)) }
                return
            }
            emit(scaled(c, live().bri))
            delay(STEP_MS)
            elapsed += STEP_MS
        }
    }

    private suspend fun police(live: () -> LiveParams, emit: (Rgb) -> Unit) {
        // La cadence suit la vitesse : éclats de 200 ms (lent) à 65 ms (rapide).
        var speed = live().speed
        var effect = BuiltInSteps.police(policeFlashMs(speed))
        var elapsed = 0L
        while (currentCoroutineContext().isActive) {
            val p = live()
            if (p.speed != speed) {
                speed = p.speed
                effect = BuiltInSteps.police(policeFlashMs(speed))
            }
            emit(scaled(effect.frameAt(elapsed) ?: Rgb(0, 0, 0), p.bri))
            delay(POLICE_STEP_MS)
            elapsed += POLICE_STEP_MS
        }
    }

    private suspend fun fireplace(live: () -> LiveParams, emit: (Rgb) -> Unit) {
        // Deux niveaux : une braise qui varie lentement, des flammes qui vacillent vite.
        var ember = 0.7f
        var hue = 0.045f
        while (currentCoroutineContext().isActive) {
            val p = live()
            ember += (0.45f + random.nextFloat() * 0.5f - ember) * 0.08f
            val flame = 0.75f + random.nextFloat() * 0.25f
            hue += (0.02f + random.nextFloat() * 0.05f - hue) * 0.2f
            val v = (ember * flame).coerceIn(0.3f, 1f)
            emit(ColorMath.hsvToRgb(hue, 1f, v * p.bri))
            delay(60L + random.nextLong(40L + (10 - p.speed) * 10L))
        }
    }

    private suspend fun aurora(live: () -> LiveParams, emit: (Rgb) -> Unit) {
        var t = 0f
        while (currentCoroutineContext().isActive) {
            val p = live()
            val period = 40f - (p.speed - 1) * (32f / 9f) // 40 s .. 8 s
            t += STEP_S
            val a = 2f * PI.toFloat() * t / period
            // Teinte entre le vert (0,33) et le violet (0,8), avec une ondulation plus rapide.
            val h = 0.55f + 0.2f * sin(a) + 0.05f * sin(a * 2.7f)
            val v = 0.55f + 0.45f * (0.5f + 0.5f * sin(a * 1.6f + 1f))
            emit(ColorMath.hsvToRgb(h, 0.85f, v * p.bri))
            delay(STEP_MS)
        }
    }

    private fun scaled(c: Rgb, bri: Float) = truncated(c.r * bri, c.g * bri, c.b * bri)

    private suspend fun rainbow(live: () -> LiveParams, emit: (Rgb) -> Unit) {
        var h = live().hue
        while (currentCoroutineContext().isActive) {
            val p = live()
            // un tour complet en 60 s (lent) à 4 s (rapide)
            val period = 60f - (p.speed - 1) * (56f / 9f)
            h = (h + STEP_S / period) % 1f
            emit(ColorMath.hsvToRgb(h, 1f, p.bri))
            delay(STEP_MS)
        }
    }

    private suspend fun favorites(cols: List<Rgb>, live: () -> LiveParams, emit: (Rgb) -> Unit) {
        var i = 0
        while (currentCoroutineContext().isActive) {
            val a = cols[i % cols.size]
            val b = cols[(i + 1) % cols.size]
            val duration = 11_000L - live().speed * 1_000L // 10 s .. 1 s par transition
            val steps = (duration / STEP_MS).toInt().coerceAtLeast(1)
            for (s in 0..steps) {
                val t = s.toFloat() / steps
                val bri = live().bri
                emit(
                    truncated(
                        ColorMath.lerp(a.r.toFloat(), b.r.toFloat(), t) * bri,
                        ColorMath.lerp(a.g.toFloat(), b.g.toFloat(), t) * bri,
                        ColorMath.lerp(a.b.toFloat(), b.b.toFloat(), t) * bri,
                    )
                )
                delay(STEP_MS)
            }
            delay(300)
            i++
        }
    }

    private suspend fun candle(live: () -> LiveParams, emit: (Rgb) -> Unit) {
        var level = 0.8f
        while (currentCoroutineContext().isActive) {
            val p = live()
            val target = 0.45f + random.nextFloat() * 0.55f
            level += (target - level) * 0.5f
            val v = level * p.bri
            emit(truncated(255f * v, 85f * v, 10f * v))
            delay(50L + random.nextLong(90L + (10 - p.speed) * 15L))
        }
    }

    private suspend fun breathe(live: () -> LiveParams, emit: (Rgb) -> Unit) {
        var t = 0f
        while (currentCoroutineContext().isActive) {
            val p = live()
            val period = 10f - (p.speed - 1) * (8f / 9f) // 10 s .. 2 s
            t = (t + STEP_S / period) % 1f
            val v = 0.05f + 0.95f * (0.5f - 0.5f * cos(t * 2f * PI.toFloat()))
            emit(ColorMath.hsvToRgb(p.hue, p.sat, v * p.bri))
            delay(STEP_MS)
        }
    }

    /** Comme la v1 : les flottants sont tronqués (pas arrondis) avant l'envoi. */
    private fun truncated(r: Float, g: Float, b: Float) = Rgb(r.toInt(), g.toInt(), b.toInt())

    companion object {
        const val STEP_MS = 40L
        const val DEFAULT_SUN_MINUTES = 20
        private const val POLICE_STEP_MS = 20L
        fun policeFlashMs(speed: Int) = 200L - (speed.coerceIn(1, 10) - 1) * 15L
        private const val STEP_S = STEP_MS / 1000f
        private val DEFAULT_CYCLE = listOf(
            ColorMath.hsvToRgb(0f, 1f, 1f),
            ColorMath.hsvToRgb(0.33f, 1f, 1f),
            ColorMath.hsvToRgb(0.66f, 1f, 1f),
        )
    }
}
