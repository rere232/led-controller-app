package fr.ledlibre.ble

import kotlinx.coroutines.delay

/**
 * Espace les écritures BLE d'au moins [minIntervalMs] : pas plus de 30 trames par seconde.
 * La file conflatée garde de toute façon la dernière couleur : on ne prend pas de retard.
 */
class FrameRateLimiter(
    private val minIntervalMs: Long = MIN_INTERVAL_MS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private var last: Long? = null

    /** Attend que le prochain envoi soit permis (sans le compter). */
    suspend fun awaitSlot() {
        last?.let { val wait = it + minIntervalMs - now(); if (wait > 0) delay(wait) }
    }

    /** À appeler juste après une écriture. */
    fun markSent() {
        last = now()
    }

    companion object {
        /** 34 ms ≈ 29,4 trames par seconde. */
        const val MIN_INTERVAL_MS = 34L
    }
}
