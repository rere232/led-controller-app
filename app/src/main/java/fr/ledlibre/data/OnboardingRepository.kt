package fr.ledlibre.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Présentation de l'app au premier lancement. Montrée une seule fois : terminée ou passée, elle ne
 * revient que si l'utilisateur la redemande (Réglages). Une installation qui connaît déjà un ruban
 * (mise à jour depuis une version sans présentation) ne la voit pas.
 */
class OnboardingRepository(
    private val store: DataStore<Preferences>,
    private val hasKnownDevice: suspend () -> Boolean
) {
    /** true : afficher la présentation. */
    val needed: Flow<Boolean> = store.data
        .map { p ->
            when (p[DONE]) {
                true -> false
                false -> true // redemandée depuis les réglages
                null -> !hasKnownDevice()
            }
        }
        .distinctUntilChanged()

    /** Présentation terminée ou passée. */
    suspend fun finish() {
        store.edit { it[DONE] = true }
    }

    /** « Revoir la présentation » (Réglages). */
    suspend fun replay() {
        store.edit { it[DONE] = false }
    }

    private companion object {
        val DONE = booleanPreferencesKey("onboarding_done")
    }
}
