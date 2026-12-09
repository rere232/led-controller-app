package fr.ledlibre

import android.content.Context
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import fr.ledlibre.data.AppearanceRepository
import fr.ledlibre.data.AutomationRepository
import fr.ledlibre.data.DeviceRepository
import fr.ledlibre.data.GroupRepository
import fr.ledlibre.data.ScheduleRepository
import fr.ledlibre.data.EffectRepository
import fr.ledlibre.data.LedDatabase
import fr.ledlibre.data.OnboardingRepository
import fr.ledlibre.data.SceneRepository
import fr.ledlibre.data.SettingsRepository
import fr.ledlibre.ble.LedBle
import fr.ledlibre.service.LedController
import fr.ledlibre.service.LedService
import fr.ledlibre.quick.SceneShortcuts
import fr.ledlibre.widgets.updateAllWidgets
import kotlinx.coroutines.flow.debounce
import fr.ledlibre.schedule.AlarmScheduler
import fr.ledlibre.schedule.ScheduleRunner
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import fr.ledlibre.music.AudioFrames
import fr.ledlibre.music.MicFrames
import fr.ledlibre.music.MusicSource
import fr.ledlibre.music.OutputFrames
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private val Context.settingsStore by preferencesDataStore(
    name = "settings",
    produceMigrations = { listOf(SharedPreferencesMigration(it, SettingsRepository.LEGACY_PREFS)) },
)

/** Injection manuelle : une seule instance de chaque dépendance pour toute l'app. */
@OptIn(kotlinx.coroutines.FlowPreview::class)
class AppContainer(ctx: Context) {
    private val app = ctx.applicationContext

    private val db = Room.databaseBuilder(app, LedDatabase::class.java, "ledlibre.db").build()

    val settings = SettingsRepository(app.settingsStore)
    val appearance = AppearanceRepository(app.settingsStore)
    val devices = DeviceRepository(db.devices(), settings)
    val scenes = SceneRepository(db.scenes())
    val effects = EffectRepository(db.effects())
    val groups = GroupRepository(db.groups())
    val schedules = ScheduleRepository(db.schedules())
    val automation = AutomationRepository(app.settingsStore)
    val onboarding = OnboardingRepository(app.settingsStore) { devices.lastAddress() != null }

    /** Portée de l'application : la connexion et les effets survivent aux changements d'écran. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val controller = LedController(
        LedBle(app, appScope), settings, devices, scenes, appScope,
        groups = groups, automation = automation,
    )

    /** Sources audio du mode musique (Android). */
    fun audio(source: MusicSource): AudioFrames = when (source) {
        MusicSource.MIC -> MicFrames()
        MusicSource.OUTPUT -> OutputFrames()
    }

    val scheduleRunner = ScheduleRunner(controller, schedules, effects, automation)
    val alarms = AlarmScheduler(app, scheduleRunner)

    /** Repose les alarmes de tous les horaires (au démarrage, après chaque modification, après un redémarrage). */
    suspend fun rescheduleAlarms() {
        alarms.reschedule(schedules.all())
        alarms.scheduleAlarmWake(automation.load().alarmWake)
    }

    init {
        // Horaires ou position modifiés : on repose les alarmes.
        appScope.launch {
            combine(schedules.rules, automation.settings.map { it.location to it.alarmWake }.distinctUntilChanged()) { r, a ->
                r to a.second
            }.collect { (rules, wake) ->
                alarms.reschedule(rules)
                alarms.scheduleAlarmWake(wake)
            }
        }
        // Widgets : redessinés quand l'état affiché change (ON/OFF, favoris, scènes).
        appScope.launch {
            combine(
                controller.state.map { it.power to it.favorites }.distinctUntilChanged(),
                scenes.scenes,
            ) { a, b -> a to b }
                .debounce(1_000)
                .collect { updateAllWidgets(app) }
        }
        // Raccourcis d'app : les 3 scènes les plus utilisées.
        appScope.launch { scenes.mostUsed.collect { SceneShortcuts.update(app, it) } }
        // Un effet démarre : le foreground service prend le relais (il s'arrête seul ensuite).
        appScope.launch {
            controller.backgroundActive.collect { active -> if (active) LedService.start(app) }
        }
    }
}
