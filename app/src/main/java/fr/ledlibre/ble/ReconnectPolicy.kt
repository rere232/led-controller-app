package fr.ledlibre.ble

import fr.ledlibre.schedule.Backoff

/**
 * Que faire après l'échec ou la perte d'une connexion. Pur Kotlin, testé.
 *
 * - Erreur GATT 133 (fréquente sur Android) : fermer, attendre 600 ms, réessayer, jusqu'à 3 fois.
 * - Sinon, ou après ces 3 essais : reconnexion espacée (1 s, 2 s, 5 s, 10 s, puis toutes les 30 s).
 */
object ReconnectPolicy {
    const val GATT_ERROR_133 = 133
    const val QUICK_RETRY_MS = 600L
    const val MAX_QUICK_RETRIES = 3

    /** Codes qui, avec d'autres rubans déjà connectés, font penser à la limite de connexions du téléphone. */
    private val LIMIT_CODES = setOf(GATT_ERROR_133, 257, 0x3E, 0x08)

    data class Decision(val delayMs: Long, val quick: Boolean, val nextQuickRetries: Int, val nextAttempt: Int)

    fun after(statusCode: Int, quickRetries: Int, attempt: Int): Decision =
        if (statusCode == GATT_ERROR_133 && quickRetries < MAX_QUICK_RETRIES) {
            Decision(QUICK_RETRY_MS, quick = true, nextQuickRetries = quickRetries + 1, nextAttempt = attempt)
        } else {
            Decision(Backoff.delayFor(attempt), quick = false, nextQuickRetries = 0, nextAttempt = attempt + 1)
        }

    /** Nombre d'échecs de suite après lequel on suppose le ruban absent ou pris par une autre app. */
    const val UNREACHABLE_AFTER = 2

    /**
     * Ruban absent (éteint, hors de portée) ou déjà connecté à une autre app (MohuanLED…) ?
     * Le contrôleur n'accepte qu'une connexion : Android ne distingue pas les deux cas.
     */
    fun looksUnreachable(attempt: Int, othersConnected: Int) = othersConnected == 0 && attempt >= UNREACHABLE_AFTER

    /** L'échec ressemble-t-il à la limite de connexions simultanées ? */
    fun looksLikeConnectionLimit(statusCode: Int, othersConnected: Int) = othersConnected > 0 && statusCode in LIMIT_CODES
}
