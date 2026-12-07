package fr.ledlibre.effects

import fr.ledlibre.protocol.BjProtocol
import fr.ledlibre.protocol.EffectFamily
import fr.ledlibre.protocol.Rgb

/**
 * Simulation, dans l'UI, des effets intégrés au contrôleur (le ruban ne renvoie rien :
 * c'est une approximation d'après leurs noms). La famille B, encore inconnue, pulse en gris.
 */
object HardwarePreview {
    private val R = Rgb(255, 0, 0)
    private val G = Rgb(0, 255, 0)
    private val B = Rgb(0, 0, 255)
    private val Y = Rgb(255, 255, 0)
    private val C = Rgb(0, 255, 255)
    private val M = Rgb(255, 0, 255)
    private val W = Rgb(255, 255, 255)
    private val OFF = Rgb(0, 0, 0)
    private val RAINBOW = listOf(R, Y, G, C, B, M, W)
    private val SINGLE = listOf(R, G, B, Y, C, M, W)

    /** [speed] : vitesse de l'UI, 1 = lent … 10 = rapide. */
    fun of(family: EffectFamily, id: Int, speed: Int): StepEffect {
        // Le contrôleur va de 0x01 (rapide) à 0x0A (lent) : même échelle, en millisecondes par étape.
        val unit = BjProtocol.speedByteFor(speed) * 120L
        if (family == EffectFamily.B) return fade(listOf(Rgb(60, 60, 60), Rgb(200, 200, 200)), unit * 2)
        return when (id) {
            0 -> fade(RAINBOW, unit * 2)
            in 1..7 -> fade(listOf(SINGLE[id - 1], OFF), unit * 2)
            8 -> fade(listOf(R, G), unit * 2)
            9 -> fade(listOf(R, B), unit * 2)
            10 -> fade(listOf(G, B), unit * 2)
            11 -> fade(RAINBOW, unit)
            12 -> strobe(RAINBOW, unit / 2)
            in 13..19 -> strobe(listOf(SINGLE[id - 13]), unit / 2)
            20 -> jump(RAINBOW, unit * 2)
            else -> jump(listOf(R, G, B), unit * 2)
        }
    }

    private fun fade(colors: List<Rgb>, ms: Long) =
        StepEffect("preview", colors.map { EffectStep(it, transitionMs = ms, holdMs = ms / 4, curve = Curve.EASE) })

    private fun jump(colors: List<Rgb>, ms: Long) =
        StepEffect("preview", colors.map { EffectStep(it, transitionMs = 0, holdMs = ms, curve = Curve.STEP) })

    private fun strobe(colors: List<Rgb>, ms: Long) = StepEffect(
        "preview",
        colors.flatMap {
            listOf(EffectStep(it, 0, ms, Curve.STEP), EffectStep(OFF, 0, ms, Curve.STEP))
        },
    )
}
