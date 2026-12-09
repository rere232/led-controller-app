package fr.ledlibre.schedule

/** « Réveil avec mon alarme » : le Lever de soleil se cale sur la prochaine alarme de l'app Horloge. */
data class AlarmWakeSettings(val enabled: Boolean = false, val minutes: Int = DEFAULT_MINUTES) {
    companion object {
        const val DEFAULT_MINUTES = 20
        const val MIN_MINUTES = 5
        const val MAX_MINUTES = 60
    }
}

/**
 * Calculs du réveil calé sur l'alarme, sans API Android (testés). L'alarme vient de
 * `AlarmManager.getNextAlarmClock()` : la prochaine alarme « réveil » posée par n'importe quelle app.
 */
object AlarmWake {
    private const val MINUTE_MS = 60_000L

    /** Marge à la réception : une alarme Android peut partir avec un peu de retard. */
    private const val LATE_MARGIN_MINUTES = 2

    /**
     * Début du Lever de soleil pour l'alarme [nextAlarmMillis] : [minutes] avant elle. Null s'il n'y a
     * pas d'alarme, ou si ce début est déjà passé (alarme trop proche, ou réveil déjà lancé pour elle).
     */
    fun startAt(nextAlarmMillis: Long?, minutes: Int, nowMillis: Long): Long? {
        val alarm = nextAlarmMillis ?: return null
        return (alarm - minutes * MINUTE_MS).takeIf { it > nowMillis }
    }

    /**
     * Au déclenchement : durée du Lever de soleil pour finir pile à l'alarme, ou null si l'alarme a
     * disparu ou n'est plus dans la fenêtre (supprimée ou déplacée entre-temps).
     */
    fun minutesAtFire(nextAlarmMillis: Long?, minutes: Int, nowMillis: Long): Int? {
        val alarm = nextAlarmMillis ?: return null
        val remaining = ((alarm - nowMillis + MINUTE_MS - 1) / MINUTE_MS).toInt()
        return if (remaining in 1..minutes + LATE_MARGIN_MINUTES) remaining.coerceAtMost(minutes) else null
    }
}
