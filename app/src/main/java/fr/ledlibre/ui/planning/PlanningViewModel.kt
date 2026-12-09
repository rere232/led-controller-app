package fr.ledlibre.ui.planning

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fr.ledlibre.LedLibreApp
import fr.ledlibre.data.AutomationSettings
import fr.ledlibre.data.ManualLocation
import fr.ledlibre.data.SavedEffect
import fr.ledlibre.data.Scene
import fr.ledlibre.schedule.AlarmWakeSettings
import fr.ledlibre.schedule.Executor
import fr.ledlibre.schedule.ScheduleRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

class PlanningViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as LedLibreApp).container

    val rules: StateFlow<List<ScheduleRule>> = c.schedules.rules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Prochain déclenchement de chaque horaire (par identifiant). */
    val next: StateFlow<Map<Long, ZonedDateTime?>> = c.schedules.rules
        .map { list -> list.associate { it.id to c.scheduleRunner.nextTrigger(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val automation: StateFlow<AutomationSettings> = c.automation.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AutomationSettings())

    val scenes: StateFlow<List<Scene>> = c.scenes.scenes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val effects: StateFlow<List<SavedEffect>> = c.effects.effects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Résultat du dernier envoi au contrôleur (true = envoyé), affiché dans l'éditeur. */
    private val _sent = MutableStateFlow<Boolean?>(null)
    val sent: StateFlow<Boolean?> = _sent

    fun canScheduleExact() = c.alarms.canScheduleExact()

    /** Prochaine alarme de l'app Horloge (ms), relue à l'affichage. */
    fun nextAlarmMillis(): Long? = c.alarms.nextAlarmMillis()

    fun setAlarmWake(transform: (AlarmWakeSettings) -> AlarmWakeSettings) =
        viewModelScope.launch { c.automation.update { it.copy(alarmWake = transform(it.alarmWake)) } }

    suspend fun load(id: Long): ScheduleRule? = c.schedules.get(id)

    fun setEnabled(rule: ScheduleRule, enabled: Boolean) = viewModelScope.launch {
        val r = rule.copy(enabled = enabled)
        c.schedules.save(r)
        if (r.executor == Executor.CONTROLLER) c.scheduleRunner.sendToController(r)
    }

    /** Enregistre ; un horaire « contrôleur » est aussi envoyé au ruban s'il est joignable. */
    fun save(rule: ScheduleRule, done: () -> Unit) = viewModelScope.launch {
        val id = c.schedules.save(rule)
        done()
        if (rule.executor == Executor.CONTROLLER) _sent.value = c.scheduleRunner.sendToController(rule.copy(id = id))
    }

    fun sendNow(rule: ScheduleRule) = viewModelScope.launch {
        _sent.value = null
        _sent.value = c.scheduleRunner.sendToController(rule)
    }

    fun delete(rule: ScheduleRule, done: () -> Unit) = viewModelScope.launch {
        c.alarms.cancel(rule.id)
        // Côté contrôleur : on envoie la programmation désactivée.
        if (rule.executor == Executor.CONTROLLER) c.scheduleRunner.sendToController(rule.copy(enabled = false))
        c.schedules.delete(rule.id)
        done()
    }

    fun updateAutomation(transform: (AutomationSettings) -> AutomationSettings) =
        viewModelScope.launch { c.automation.update(transform) }

    fun setLocation(loc: ManualLocation?) = viewModelScope.launch { c.automation.update { it.copy(location = loc) } }
}
