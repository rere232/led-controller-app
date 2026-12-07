package fr.ledlibre

import android.content.Context
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import fr.ledlibre.data.DeviceRepository
import fr.ledlibre.data.LedDatabase
import fr.ledlibre.data.SettingsRepository

private val Context.settingsStore by preferencesDataStore(
    name = "settings",
    produceMigrations = { listOf(SharedPreferencesMigration(it, SettingsRepository.LEGACY_PREFS)) },
)

/** Injection manuelle : une seule instance de chaque dépendance pour toute l'app. */
class AppContainer(ctx: Context) {
    private val app = ctx.applicationContext

    private val db = Room.databaseBuilder(app, LedDatabase::class.java, "ledlibre.db").build()

    val settings = SettingsRepository(app.settingsStore)
    val devices = DeviceRepository(db.devices(), settings)
}
