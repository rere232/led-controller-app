package fr.ledlibre.schedule

import fr.ledlibre.effects.AppEffect
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Qui reçoit la commande : le ruban courant, un ruban précis, ou un groupe. */
@Serializable
sealed interface TargetRef {
    @Serializable @SerialName("current")
    data object Current : TargetRef

    @Serializable @SerialName("device")
    data class Device(val address: String) : TargetRef

    @Serializable @SerialName("group")
    data class Group(val id: Long) : TargetRef
}

/** Ce que fait un horaire. */
@Serializable
sealed interface ScheduleAction {
    @Serializable @SerialName("on")
    data object PowerOn : ScheduleAction

    @Serializable @SerialName("off")
    data object PowerOff : ScheduleAction

    @Serializable @SerialName("scene")
    data class Scene(val id: Long) : ScheduleAction

    @Serializable @SerialName("effect")
    data class Effect(val effect: AppEffect) : ScheduleAction

    @Serializable @SerialName("custom")
    data class CustomEffect(val id: Long) : ScheduleAction

    /** Réveil lumineux : le Lever de soleil commence [minutes] avant l'heure, pour finir à l'heure. */
    @Serializable @SerialName("wake")
    data class Wake(val minutes: Int) : ScheduleAction
}

/** Exécuté par l'app (tout est possible) ou par le contrôleur lui-même (ON/OFF, fonctionne téléphone éteint). */
@Serializable
enum class Executor { APP, CONTROLLER }

/**
 * Horaire : heure + jours + action. [daysMask] : lundi = bit 0 … dimanche = bit 6 ; 0 = une seule fois.
 * [atSunset] : l'heure est celle du coucher du soleil (+ [offsetMinutes]), calculée localement.
 */
@Serializable
data class ScheduleRule(
    val id: Long = 0,
    val enabled: Boolean = true,
    val hour: Int = 7,
    val minute: Int = 0,
    val daysMask: Int = ALL_DAYS,
    val action: ScheduleAction = ScheduleAction.PowerOn,
    val target: TargetRef = TargetRef.Current,
    val executor: Executor = Executor.APP,
    val atSunset: Boolean = false,
    val offsetMinutes: Int = 0,
) {
    fun runsOn(day: DayOfWeek) = daysMask == 0 || daysMask and (1 shl (day.value - 1)) != 0

    /** Le contrôleur ne sait faire que ON/OFF à heure fixe. */
    val controllerCompatible get() =
        (action == ScheduleAction.PowerOn || action == ScheduleAction.PowerOff) && !atSunset

    companion object {
        const val ALL_DAYS = 0x7F
        const val WEEKDAYS = 0x1F
    }
}

object NextTrigger {
    /**
     * Prochain déclenchement strictement après [now], ou null (horaire désactivé, pas de coucher de soleil
     * calculable, horaire unique déjà passé). Le réveil lumineux déclenche [ScheduleAction.Wake.minutes] plus tôt.
     */
    fun next(rule: ScheduleRule, now: ZonedDateTime, sunset: (LocalDate) -> LocalTime? = { null }): ZonedDateTime? {
        if (!rule.enabled) return null
        val before = (rule.action as? ScheduleAction.Wake)?.minutes?.toLong() ?: 0L
        for (d in 0..8L) {
            val date = now.toLocalDate().plusDays(d)
            if (!rule.runsOn(date.dayOfWeek)) continue
            val time = if (rule.atSunset) sunset(date)?.plusMinutes(rule.offsetMinutes.toLong()) ?: continue
            else LocalTime.of(rule.hour, rule.minute)
            val trigger = date.atTime(time).atZone(now.zone).minusMinutes(before)
            if (trigger.isAfter(now)) return trigger
        }
        return null
    }
}

/** Délais de reconnexion : 1 s, 2 s, 5 s, 10 s, puis toutes les 30 s. */
object Backoff {
    private val steps = longArrayOf(1_000, 2_000, 5_000, 10_000)
    const val STEADY_MS = 30_000L

    fun delayFor(attempt: Int): Long = steps.getOrElse(attempt) { STEADY_MS }
}

/**
 * Lever et coucher du soleil, calculés localement (algorithme de la NOAA, précis à 1–2 min),
 * à partir d'une position saisie à la main. Jamais de GPS.
 */
object SunCalc {
    /** Minutes UTC depuis minuit, ou null (jour ou nuit polaire). [rising] : lever, sinon coucher. */
    fun utcMinutes(date: LocalDate, latitude: Double, longitude: Double, rising: Boolean): Double? {
        val n = date.dayOfYear
        val g = 2 * PI / (if (date.isLeapYear) 366 else 365) * (n - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) +
            0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val lat = Math.toRadians(latitude)
        val x = cos(Math.toRadians(90.833)) / (cos(lat) * cos(decl)) - tan(lat) * tan(decl)
        if (x < -1 || x > 1) return null
        val ha = Math.toDegrees(acos(x))
        return 720 - 4 * (longitude + if (rising) ha else -ha) - eqTime
    }

    /** Heure locale du coucher du soleil à [date], dans le fuseau [zone]. */
    fun sunset(date: LocalDate, latitude: Double, longitude: Double, zone: java.time.ZoneId): LocalTime? {
        val m = utcMinutes(date, latitude, longitude, rising = false) ?: return null
        val utc = date.atStartOfDay(java.time.ZoneOffset.UTC).plusSeconds((m * 60).toLong())
        return utc.withZoneSameInstant(zone).toLocalTime()
    }
}
