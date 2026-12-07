package fr.ledlibre.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first

/** Réglages de l'écran principal, persistés entre deux lancements. */
data class LedSettings(
    val hue: Float = 0f,       // 0..1
    val sat: Float = 1f,       // 0..1
    val bri: Float = 1f,       // 0..1
    val speed: Int = 5,        // 1 lent .. 10 rapide
    val favorites: List<Favorite> = FavoritesCodec.DEFAULTS,
    /** Durée du lever et du coucher de soleil, en minutes (5 à 60). */
    val sunMinutes: Int = 20,
)

/**
 * Réglages dans DataStore. Les clés reprennent celles des SharedPreferences "ledlibre" de la v1,
 * pour que `SharedPreferencesMigration` les recopie telles quelles (voir [AppContainer]).
 */
class SettingsRepository(private val store: DataStore<Preferences>) {

    suspend fun load(): LedSettings {
        val p = store.data.first()
        val d = LedSettings()
        return LedSettings(
            hue = p[HUE] ?: d.hue,
            sat = p[SAT] ?: d.sat,
            bri = p[BRI] ?: d.bri,
            speed = (p[SPEED] ?: d.speed).coerceIn(1, 10),
            sunMinutes = (p[SUN_MINUTES] ?: d.sunMinutes).coerceIn(5, 60),
            favorites = p[FAVORITES_JSON]?.let(FavoritesCodec::decodeJson) ?: FavoritesCodec.decode(p[FAVORITES]),
        )
    }

    suspend fun save(s: LedSettings) {
        store.edit {
            it[HUE] = s.hue
            it[SAT] = s.sat
            it[BRI] = s.bri
            it[SPEED] = s.speed
            it[SUN_MINUTES] = s.sunMinutes
            it[FAVORITES_JSON] = FavoritesCodec.encodeJson(s.favorites)
            it.remove(FAVORITES) // format v1, remplacé par le JSON
        }
    }

    /** Dernier appareil de la v1 (clé "last"), retiré après lecture : il part ensuite dans Room. */
    suspend fun takeLegacyLastDevice(): String? {
        var last: String? = null
        store.edit {
            last = it[LEGACY_LAST]
            it.remove(LEGACY_LAST)
        }
        return last
    }

    companion object {
        /** Nom du fichier SharedPreferences de la v1, migré vers DataStore. */
        const val LEGACY_PREFS = "ledlibre"

        private val HUE = floatPreferencesKey("hue")
        private val SAT = floatPreferencesKey("sat")
        private val BRI = floatPreferencesKey("bri")
        private val SPEED = intPreferencesKey("speed")
        private val SUN_MINUTES = intPreferencesKey("sun_minutes")
        private val FAVORITES = stringPreferencesKey("favs")
        private val FAVORITES_JSON = stringPreferencesKey("favorites_json")
        private val LEGACY_LAST = stringPreferencesKey("last")
    }
}
