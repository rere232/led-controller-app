package fr.ledlibre.ui.navigation

import kotlinx.serialization.Serializable

/*
 * Routes typées de l'app. Chaque onglet est un sous-graphe : sa pile de pages est conservée
 * quand on passe d'un onglet à l'autre. Appareils et Réglages s'ouvrent depuis l'en-tête,
 * par-dessus l'onglet courant.
 */

// ----- Onglets (graphes) -----
@Serializable data object HomeGraph
@Serializable data object EffectsGraph
@Serializable data object ScenesGraph
@Serializable data object PlanningGraph

// ----- Accueil -----
@Serializable data object Home
@Serializable data object ColorAdvanced

// ----- Effets -----
@Serializable data object Effects

/** [id] = 0 : nouvel effet. */
@Serializable data class EffectEditor(val id: Long)

// ----- Scènes -----
@Serializable data object Scenes

/** [id] = 0 : nouvelle scène. Cible du lien interne `ledlibre://scene/{id}`. */
@Serializable data class SceneEditor(val id: Long)

// ----- Planning -----
@Serializable data object Planning

/** [id] = 0 : nouvel horaire. */
@Serializable data class ScheduleEditor(val id: Long)

// ----- Depuis l'en-tête -----
@Serializable data object Devices
@Serializable data class DeviceDetail(val address: String)
@Serializable data object Settings
@Serializable data object SettingsAppearance
@Serializable data object SettingsLanguage
@Serializable data object SettingsBehavior
@Serializable data object SettingsIntegrations
@Serializable data object SettingsBackup
@Serializable data object Diagnostic
@Serializable data object About

/**
 * Liens internes, utilisés par les widgets, la tuile et les raccourcis (lots suivants).
 * Aucun intent-filter ne les expose : on les envoie avec un intent explicite vers MainActivity.
 */
object DeepLinks {
    const val SCHEME = "ledlibre"
    const val SCENE_BASE = "$SCHEME://scene"
    const val EFFECTS = "$SCHEME://effects"

    fun scene(id: Long) = "$SCENE_BASE/$id"
}
