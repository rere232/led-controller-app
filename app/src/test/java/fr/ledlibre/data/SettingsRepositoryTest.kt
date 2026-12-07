package fr.ledlibre.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val store by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("settings.preferences_pb") }
    }
    private val repo by lazy { SettingsRepository(store) }

    @After fun tearDown() = scope.cancel()

    @Test fun empty_store_gives_defaults() = runBlocking {
        assertEquals(LedSettings(), repo.load())
    }

    @Test fun save_then_load() = runBlocking {
        val s = LedSettings(hue = 0.3f, sat = 0.4f, bri = 0.5f, speed = 9, favorites = listOf(Favorite(0.7f, 1f)))
        repo.save(s)
        assertEquals(s, repo.load())
    }

    @Test fun reads_keys_written_by_v1_migration() = runBlocking {
        // SharedPreferencesMigration recopie les clés v1 telles quelles.
        store.edit {
            it[floatPreferencesKey("hue")] = 0.6f
            it[stringPreferencesKey("favs")] = "0.1,1.0"
        }
        val s = repo.load()
        assertEquals(0.6f, s.hue)
        assertEquals(listOf(Favorite(0.1f, 1f)), s.favorites)
    }

    @Test fun legacy_last_device_is_taken_once() = runBlocking {
        store.edit { it[stringPreferencesKey("last")] = "FF:FF:00:11:22:33" }
        assertEquals("FF:FF:00:11:22:33", repo.takeLegacyLastDevice())
        assertNull(repo.takeLegacyLastDevice())
    }
}
