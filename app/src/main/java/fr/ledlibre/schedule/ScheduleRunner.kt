package fr.ledlibre.schedule

import fr.ledlibre.data.AutomationRepository
import fr.ledlibre.data.EffectRepository
import fr.ledlibre.data.ScheduleRepository
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.service.LedController
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Exécute les horaires et calcule leur prochain déclenchement. Sans API Android :
 * l'alarme elle-même est posée par [AlarmScheduler].
 */
class ScheduleRunner(
    private val controller: LedController,
    private val schedules: ScheduleRepository,
    private val effects: EffectRepository,
    private val automation: AutomationRepository,
) {
    /** Fonction « heure du coucher du soleil » pour la position saisie, ou null sans position. */
    suspend fun sunsetFn(zone: ZoneId = ZoneId.systemDefault()): (LocalDate) -> LocalTime? {
        val loc = automation.settings.first().location ?: return { null }
        return { date -> SunCalc.sunset(date, loc.latitude, loc.longitude, zone) }
    }

    suspend fun nextTrigger(rule: ScheduleRule, now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime? =
        NextTrigger.next(rule, now, sunsetFn(now.zone))

    /** Déclenchement d'un horaire exécuté par l'app. Un horaire « une fois » est ensuite désactivé. */
    suspend fun fire(id: Long) {
        val rule = schedules.get(id) ?: return
        if (!rule.enabled || rule.executor != Executor.APP) return
        run(rule)
        if (rule.daysMask == 0) schedules.save(rule.copy(enabled = false))
    }

    /**
     * Réveil calé sur l'alarme du téléphone : Lever de soleil sur la cible de la tuile et des widgets,
     * fini pile à l'alarme [nextAlarmMillis]. Rien si le réglage est coupé ou si l'alarme a bougé.
     */
    suspend fun fireAlarmWake(nextAlarmMillis: Long?, nowMillis: Long) {
        val s = automation.load()
        if (!s.alarmWake.enabled) return
        val minutes = AlarmWake.minutesAtFire(nextAlarmMillis, s.alarmWake.minutes, nowMillis) ?: return
        run(ScheduleRule(action = ScheduleAction.Wake(minutes), target = s.defaultTarget))
    }

    /** Exécute l'action de [rule] sur sa cible (connexion comprise). */
    suspend fun run(rule: ScheduleRule) {
        val custom = (rule.action as? ScheduleAction.CustomEffect)?.let { effects.get(it.id) }
        controller.runInBackground(rule.target) {
            when (val a = rule.action) {
                ScheduleAction.PowerOn -> controller.power(true)
                ScheduleAction.PowerOff -> controller.power(false)
                is ScheduleAction.Scene -> controller.applyScene(a.id)
                is ScheduleAction.Effect -> {
                    controller.power(true)
                    controller.startAppEffect(a.effect)
                }
                is ScheduleAction.CustomEffect -> custom?.let {
                    controller.power(true)
                    controller.startCustomEffect(it.id, it.effect)
                }
                is ScheduleAction.Wake -> {
                    controller.power(true)
                    controller.startAppEffect(AppEffect.SUNRISE, sunMinutes = a.minutes)
                }
            }
        }
    }

    /**
     * Horaire exécuté par le contrôleur : mise à l'heure puis envoi de la programmation.
     * Renvoie false si le ruban n'a pas pu être joint.
     */
    suspend fun sendToController(rule: ScheduleRule): Boolean {
        if (rule.executor != Executor.CONTROLLER || !rule.controllerCompatible) return false
        var sent = false
        controller.runInBackground(rule.target) {
            if (controller.targetAddresses().isNotEmpty()) {
                controller.sendControllerSchedule(
                    on = rule.action == ScheduleAction.PowerOn,
                    weekMask = if (rule.daysMask == 0) ScheduleRule.ALL_DAYS else rule.daysMask,
                    hour = rule.hour,
                    minute = rule.minute,
                    enabled = rule.enabled,
                )
                sent = true
            }
        }
        return sent
    }
}
