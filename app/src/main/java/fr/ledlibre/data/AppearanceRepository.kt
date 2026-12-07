package fr.ledlibre.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

/** MATERIAL_YOU retombe sur NEON avant Android 12 (pas de couleurs dynamiques). */
enum class PaletteChoice { MATERIAL_YOU, NEON, OCEAN, FOREST, SUNSET, MONOCHROME, CUSTOM }

enum class ContrastLevel { STANDARD, HIGH }

enum class UiDensity { COMFORTABLE, COMPACT }

/** Réglages > Apparence. Les valeurs par défaut suivent le système. */
data class AppearanceSettings(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val palette: PaletteChoice = PaletteChoice.MATERIAL_YOU,
    val customAccent: Int = DEFAULT_CUSTOM_ACCENT,
    val dynamicAccent: Boolean = false,
    val contrast: ContrastLevel = ContrastLevel.STANDARD,
    val textScale: Float = 1f,
    val density: UiDensity = UiDensity.COMFORTABLE,
    val reduceMotion: Boolean = false,
) {
    companion object {
        const val MIN_TEXT_SCALE = 0.85f
        const val MAX_TEXT_SCALE = 1.3f
        const val DEFAULT_CUSTOM_ACCENT = 0xFF6750A4.toInt()
    }
}

class AppearanceRepository(private val store: DataStore<Preferences>) {

    val settings: Flow<AppearanceSettings> = store.data.map(::read).distinctUntilChanged()

    suspend fun save(s: AppearanceSettings) {
        store.edit { write(it, s) }
    }

    /** Lecture-modification-écriture atomique : deux réglages changés coup sur coup ne s'écrasent pas. */
    suspend fun update(transform: (AppearanceSettings) -> AppearanceSettings) {
        store.edit { write(it, transform(read(it))) }
    }

    private fun read(p: Preferences): AppearanceSettings {
        val d = AppearanceSettings()
        return AppearanceSettings(
            mode = p[MODE].toEnum(d.mode),
            palette = p[PALETTE].toEnum(d.palette),
            customAccent = p[CUSTOM_ACCENT] ?: d.customAccent,
            dynamicAccent = p[DYNAMIC_ACCENT] ?: d.dynamicAccent,
            contrast = p[CONTRAST].toEnum(d.contrast),
            textScale = (p[TEXT_SCALE] ?: d.textScale)
                .coerceIn(AppearanceSettings.MIN_TEXT_SCALE, AppearanceSettings.MAX_TEXT_SCALE),
            density = p[DENSITY].toEnum(d.density),
            reduceMotion = p[REDUCE_MOTION] ?: d.reduceMotion,
        )
    }

    private fun write(p: MutablePreferences, s: AppearanceSettings) {
        p[MODE] = s.mode.name
        p[PALETTE] = s.palette.name
        p[CUSTOM_ACCENT] = s.customAccent
        p[DYNAMIC_ACCENT] = s.dynamicAccent
        p[CONTRAST] = s.contrast.name
        p[TEXT_SCALE] = s.textScale
        p[DENSITY] = s.density.name
        p[REDUCE_MOTION] = s.reduceMotion
    }

    private companion object {
        val MODE = stringPreferencesKey("appearance_mode")
        val PALETTE = stringPreferencesKey("appearance_palette")
        val CUSTOM_ACCENT = intPreferencesKey("appearance_custom_accent")
        val DYNAMIC_ACCENT = booleanPreferencesKey("appearance_dynamic_accent")
        val CONTRAST = stringPreferencesKey("appearance_contrast")
        val TEXT_SCALE = floatPreferencesKey("appearance_text_scale")
        val DENSITY = stringPreferencesKey("appearance_density")
        val REDUCE_MOTION = booleanPreferencesKey("appearance_reduce_motion")

        /** Une valeur inconnue (version future, fichier abîmé) retombe sur la valeur par défaut. */
        inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
            enumValues<E>().firstOrNull { it.name == this } ?: default
    }
}
