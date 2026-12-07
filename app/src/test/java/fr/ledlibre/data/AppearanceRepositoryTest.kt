package fr.ledlibre.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppearanceRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val store by lazy { PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("a.preferences_pb") } }
    private val repo by lazy { AppearanceRepository(store) }

    @After fun tearDown() = scope.cancel()

    @Test fun defaults_follow_system() = runBlocking {
        val s = repo.settings.first()
        assertEquals(ThemeMode.SYSTEM, s.mode)
        assertEquals(PaletteChoice.MATERIAL_YOU, s.palette)
        assertEquals(1f, s.textScale)
    }

    @Test fun save_then_read() = runBlocking {
        val s = AppearanceSettings(
            mode = ThemeMode.AMOLED, palette = PaletteChoice.CUSTOM, customAccent = 0xFF112233.toInt(),
            dynamicAccent = true, contrast = ContrastLevel.HIGH, textScale = 1.2f,
            density = UiDensity.COMPACT, reduceMotion = true,
        )
        repo.save(s)
        assertEquals(s, repo.settings.first())
    }

    @Test fun update_changes_only_one_field() = runBlocking {
        repo.update { it.copy(mode = ThemeMode.DARK) }
        repo.update { it.copy(reduceMotion = true) }
        val s = repo.settings.first()
        assertEquals(ThemeMode.DARK, s.mode)
        assertEquals(true, s.reduceMotion)
    }

    @Test fun unknown_values_fall_back_to_defaults() = runBlocking {
        store.edit {
            it[stringPreferencesKey("appearance_mode")] = "SEPIA"
            it[floatPreferencesKey("appearance_text_scale")] = 9f
        }
        val s = repo.settings.first()
        assertEquals(ThemeMode.SYSTEM, s.mode)
        assertEquals(AppearanceSettings.MAX_TEXT_SCALE, s.textScale)
    }
}
