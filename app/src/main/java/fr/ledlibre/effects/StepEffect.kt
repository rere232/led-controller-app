package fr.ledlibre.effects

import fr.ledlibre.protocol.Rgb
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** Courbe d'une transition entre deux couleurs. */
@Serializable
enum class Curve {
    LINEAR,

    /** Démarre et finit en douceur (smoothstep). */
    EASE,

    /** Saut immédiat vers la couleur suivante. */
    STEP;

    fun apply(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return when (this) {
            LINEAR -> x
            EASE -> x * x * (3 - 2 * x)
            STEP -> if (x > 0f) 1f else 0f
        }
    }
}

/** Une étape : on va vers [color] en [transitionMs] selon [curve], puis on y reste [holdMs]. */
@Serializable
data class EffectStep(
    val color: Rgb,
    val transitionMs: Long = 1_000,
    val holdMs: Long = 0,
    val curve: Curve = Curve.LINEAR,
) {
    val durationMs get() = transitionMs.coerceAtLeast(0) + holdMs.coerceAtLeast(0)
}

/** Effet maison éditable : une liste d'étapes, lue en boucle ou une seule fois. */
@Serializable
data class StepEffect(
    val name: String,
    val steps: List<EffectStep>,
    val loop: Boolean = true,
) {
    val durationMs: Long get() = steps.sumOf { it.durationMs }

    /**
     * Couleur à l'instant [elapsedMs] depuis le début, ou null si un effet joué une seule fois est fini.
     * La première transition part de la dernière couleur en boucle, de la première sinon.
     * Pure : sert au ruban, à l'aperçu dans l'éditeur et aux tests.
     */
    fun frameAt(elapsedMs: Long): Rgb? {
        if (steps.isEmpty()) return null
        val total = durationMs
        if (total <= 0L) return if (loop || elapsedMs <= 0) steps.last().color else null
        if (!loop && elapsedMs >= total) return null
        var t = if (loop) Math.floorMod(elapsedMs, total) else elapsedMs.coerceAtLeast(0)
        for ((i, step) in steps.withIndex()) {
            val from = if (i > 0) steps[i - 1].color else if (loop) steps.last().color else step.color
            val trans = step.transitionMs.coerceAtLeast(0)
            if (t < trans) return lerp(from, step.color, step.curve.apply(t.toFloat() / trans))
            t -= trans
            if (t < step.holdMs.coerceAtLeast(0)) return step.color
            t -= step.holdMs.coerceAtLeast(0)
        }
        return steps.last().color
    }

    /** Dernière couleur (fin d'un effet joué une fois). */
    val lastColor: Rgb? get() = steps.lastOrNull()?.color

    companion object {
        fun lerp(a: Rgb, b: Rgb, t: Float) = Rgb(
            (a.r + (b.r - a.r) * t).roundToInt(),
            (a.g + (b.g - a.g) * t).roundToInt(),
            (a.b + (b.b - a.b) * t).roundToInt(),
        )
    }
}

/** Effets à étapes fournis d'origine. */
object BuiltInSteps {
    /** Rouge sombre → orange → blanc chaud, en [minutes] (5 à 60). */
    fun sunrise(minutes: Int): StepEffect {
        val total = minutes.coerceIn(MIN_SUN_MINUTES, MAX_SUN_MINUTES) * 60_000L
        return StepEffect(
            name = "sunrise",
            loop = false,
            steps = listOf(
                EffectStep(Rgb(8, 0, 0), transitionMs = 0),
                EffectStep(Rgb(120, 12, 0), transitionMs = total * 30 / 100, curve = Curve.EASE),
                EffectStep(Rgb(255, 90, 10), transitionMs = total * 35 / 100, curve = Curve.LINEAR),
                EffectStep(Rgb(255, 180, 107), transitionMs = total * 35 / 100, curve = Curve.EASE),
            ),
        )
    }

    /** L'inverse du lever : blanc chaud → orange → rouge sombre → éteint. */
    fun sunset(minutes: Int): StepEffect {
        val total = minutes.coerceIn(MIN_SUN_MINUTES, MAX_SUN_MINUTES) * 60_000L
        return StepEffect(
            name = "sunset",
            loop = false,
            steps = listOf(
                EffectStep(Rgb(255, 180, 107), transitionMs = 0),
                EffectStep(Rgb(255, 90, 10), transitionMs = total * 35 / 100, curve = Curve.EASE),
                EffectStep(Rgb(120, 12, 0), transitionMs = total * 35 / 100, curve = Curve.LINEAR),
                EffectStep(Rgb(0, 0, 0), transitionMs = total * 30 / 100, curve = Curve.EASE),
            ),
        )
    }

    /** Gyrophare : deux éclats rouges, deux éclats bleus. [flashMs] règle la cadence. */
    fun police(flashMs: Long): StepEffect {
        val red = Rgb(255, 0, 0)
        val blue = Rgb(0, 0, 255)
        val off = Rgb(0, 0, 0)
        fun flash(c: Rgb) = listOf(
            EffectStep(c, transitionMs = 0, holdMs = flashMs, curve = Curve.STEP),
            EffectStep(off, transitionMs = 0, holdMs = flashMs / 2, curve = Curve.STEP),
        )
        return StepEffect("police", flash(red) + flash(red) + flash(blue) + flash(blue), loop = true)
    }

    const val MIN_SUN_MINUTES = 5
    const val MAX_SUN_MINUTES = 60
}
