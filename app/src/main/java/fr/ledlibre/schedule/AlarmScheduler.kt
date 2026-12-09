package fr.ledlibre.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import fr.ledlibre.LedLibreApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZonedDateTime

/**
 * Pose une alarme par horaire exécuté par l'app, à son prochain déclenchement.
 * `setExactAndAllowWhileIdle` si l'app a le droit aux alarmes exactes (demandé avec explication),
 * sinon une alarme inexacte qui peut avoir quelques minutes de retard.
 */
class AlarmScheduler(private val ctx: Context, private val runner: ScheduleRunner) {
    private val alarms = ctx.getSystemService(AlarmManager::class.java)

    fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    /** Repose toutes les alarmes ; [rules] = tous les horaires connus. */
    suspend fun reschedule(rules: List<ScheduleRule>, now: ZonedDateTime = ZonedDateTime.now()) {
        for (rule in rules) {
            cancel(rule.id)
            if (rule.executor != Executor.APP) continue
            val next = runner.nextTrigger(rule, now) ?: continue
            set(rule.id, next.toInstant().toEpochMilli())
        }
    }

    fun cancel(id: Long) {
        alarms.cancel(pending(id))
    }

    /** Prochaine alarme « réveil » du téléphone (app Horloge…), en ms depuis l'époque ; null sans alarme. */
    fun nextAlarmMillis(): Long? = alarms.nextAlarmClock?.triggerTime

    /**
     * Pose (ou retire) le déclenchement du réveil calé sur l'alarme. Nos propres alarmes ne sont pas
     * des « alarmes réveil » (`setAlarmClock`) : elles ne modifient pas [nextAlarmMillis].
     */
    fun scheduleAlarmWake(s: AlarmWakeSettings, nowMillis: Long = System.currentTimeMillis()) {
        alarms.cancel(wakePending())
        if (!s.enabled) return
        AlarmWake.startAt(nextAlarmMillis(), s.minutes, nowMillis)?.let { set(wakePending(), it) }
    }

    private fun set(id: Long, atMillis: Long) = set(pending(id), atMillis)

    private fun set(pi: PendingIntent, atMillis: Long) {
        if (canScheduleExact()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        }
    }

    private fun pending(id: Long) = PendingIntent.getBroadcast(
        ctx, id.toInt(),
        Intent(ctx, ScheduleReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun wakePending() = PendingIntent.getBroadcast(
        ctx,
        WAKE_REQUEST_CODE,
        Intent(ctx, ScheduleReceiver::class.java).setAction(ACTION_ALARM_WAKE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    companion object {
        const val ACTION_FIRE = "fr.ledlibre.action.SCHEDULE_FIRE_INTERNAL"
        const val ACTION_ALARM_WAKE = "fr.ledlibre.action.ALARM_WAKE_INTERNAL"
        const val EXTRA_ID = "id"

        /** Code distinct de ceux des horaires (leurs identifiants sont positifs). */
        private const val WAKE_REQUEST_CODE = Int.MIN_VALUE
    }
}

/** Réception d'une alarme : exécute l'horaire (connexion BLE comprise), puis repose les alarmes. */
class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as LedLibreApp).container
        val run: suspend () -> Unit = when (intent.action) {
            AlarmScheduler.ACTION_FIRE -> {
                val id = intent.getLongExtra(AlarmScheduler.EXTRA_ID, 0L)
                suspend { container.scheduleRunner.fire(id) }
            }
            AlarmScheduler.ACTION_ALARM_WAKE -> {
                val alarm = container.alarms.nextAlarmMillis()
                suspend { container.scheduleRunner.fireAlarmWake(alarm, System.currentTimeMillis()) }
            }
            else -> return
        }
        runAsync(container.appScope) {
            // L'exécution continue dans la portée de l'app : le foreground service démarre
            // (exemption « alarme exacte ») et garde le processus en vie jusqu'à la fin.
            container.appScope.launch { run() }
            container.rescheduleAlarms()
        }
    }
}

/** Redémarrage du téléphone, changement d'heure ou de fuseau, mise à jour de l'app : on repose tout. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Exporté pour les diffusions système : on ignore toute autre action.
        if (intent.action !in HANDLED) return
        val container = (context.applicationContext as LedLibreApp).container
        runAsync(container.appScope) { container.rescheduleAlarms() }
    }
}

// La constante d'Android 12 est recopiée à la compilation ; avant, cette diffusion n'existe simplement pas.
@android.annotation.SuppressLint("InlinedApi")
private val HANDLED = setOf(
    Intent.ACTION_BOOT_COMPLETED,
    Intent.ACTION_TIME_CHANGED,
    Intent.ACTION_TIMEZONE_CHANGED,
    Intent.ACTION_MY_PACKAGE_REPLACED,
    AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
    // Alarme de l'app Horloge ajoutée, déplacée ou supprimée : le réveil lumineux la suit.
    AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED
)

/** goAsync() + quelques secondes au plus, comme l'exige un BroadcastReceiver. */
private fun BroadcastReceiver.runAsync(scope: CoroutineScope, block: suspend () -> Unit) {
    val pending = goAsync()
    scope.launch {
        try {
            withTimeoutOrNull(8_000) { block() }
        } finally {
            pending.finish()
        }
    }
}
