package fr.ledlibre.music

import kotlin.math.abs

/**
 * Repère une source audio qui ne renvoie que du silence (Visualizer désactivé par le fabricant,
 * app de musique qui interdit la capture…), pour l'expliquer à l'utilisateur. Pur Kotlin, testé.
 *
 * [feed] renvoie true tant que le signal est resté plat depuis au moins [silentSeconds].
 */
class SilenceDetector(private val sampleRate: Int, private val silentSeconds: Float = 4f) {
    private var silentSamples = 0L

    fun feed(frame: FloatArray): Boolean {
        val peak = frame.maxOfOrNull { abs(it) } ?: 0f
        silentSamples = if (peak < THRESHOLD) silentSamples + frame.size else 0
        return silentSamples >= (sampleRate * silentSeconds).toLong()
    }

    companion object {
        /** En dessous : silence numérique ou bruit de quantification (8 bits pour le Visualizer). */
        const val THRESHOLD = 0.01f
    }
}
