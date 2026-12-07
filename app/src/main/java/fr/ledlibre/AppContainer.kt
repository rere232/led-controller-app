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
import fr.ledlibre.data.SceneRepository
import fr.ledlibre.data.SettingsRepository
import fr.ledlibre.ble.LedBle
import fr.ledlibre.service.LedController
import fr.ledlibre.service.LedService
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

    /** Portée de l'application : la connexion et les effets survivent aux changements d'écran. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val controller = LedController(
        LedBle(app, appScope), settings, devices, scenes, appScope,
        groups = groups, automation = automation,
    )

    /** Sources audio du mode musique (Android). */
    fun audio(source: MusicSource): AudioFrames = when (source) {
        MusicSource.MIC -> MicFrames()
        MusicSource.OUTPUT -> OutputFrames()
    }

    init {
        // Un effet démarre : le foreground service prend le relais (il s'arrête seul ensuite).
        appScope.launch {
            controller.backgroundActive.collect { active -> if (active) LedService.start(app) }
        }
    }
}
