package fr.ledlibre.ui.navigation

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import fr.ledlibre.LedLibreApp
import fr.ledlibre.R
import fr.ledlibre.data.AppearanceSettings
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.theme.LedTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Critère du lot 1 : toutes les pages s'ouvrent. Parcourt chaque onglet, chaque sous-page
 * et chaque réglage, sans téléphone (Robolectric), avec un vrai NavHost.
 */
@RunWith(RobolectricTestRunner::class)
class NavigationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun s(@StringRes id: Int) = ctx.getString(id)

    private fun text(@StringRes id: Int): SemanticsNodeInteraction =
        rule.onAllNodes(hasText(s(id))).onFirst()

    private fun clickText(@StringRes id: Int) {
        rule.onAllNodes(hasText(s(id)) and hasClickAction()).onFirst().performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun clickIcon(@StringRes description: Int) {
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(s(description)) and hasClickAction())
            .onFirst().performClick()
        rule.waitForIdle()
    }

    private fun back() = clickIcon(R.string.action_back)

    private fun tab(@StringRes label: Int) {
        // L'élément de la barre du bas porte le libellé de l'onglet.
        rule.onAllNodes(hasText(s(label)) and hasClickAction()).onFirst().performClick()
        rule.waitForIdle()
    }

    private fun assertShown(@StringRes id: Int) {
        text(id).assertExists()
    }

    @Test fun every_page_opens() {
        val vm = LedViewModel(ApplicationProvider.getApplicationContext<LedLibreApp>())
        rule.setContent {
            // Animations réduites : les aperçus d'effets animés empêcheraient Compose d'être « au repos ».
            LedTheme(AppearanceSettings(reduceMotion = true), ledColor = null) { LedApp(vm, WindowWidthSizeClass.Compact) }
        }

        // Accueil et Couleur avancée
        assertShown(R.string.section_power)
        clickText(R.string.title_advanced_color)
        assertShown(R.string.color_tab_wheel)
        clickText(R.string.color_tab_rgb)
        clickText(R.string.color_tab_hex)
        clickText(R.string.color_tab_white)
        assertShown(R.string.color_kelvin_warm)
        back()
        assertShown(R.string.section_power)

        // Effets : Contrôleur, Maison (+ éditeur), Musique
        tab(R.string.tab_effects)
        assertShown(R.string.hw_brightness_note)
        clickText(R.string.effects_tab_app)
        clickText(R.string.action_create_effect)
        assertShown(R.string.effect_new)
        rule.onAllNodes(hasText(s(R.string.scene_name))).onFirst().performTextInput("Vague")
        clickText(R.string.action_save)
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Vague")).fetchSemanticsNodes().isNotEmpty() &&
            rule.onAllNodes(hasText(s(R.string.effect_new))).fetchSemanticsNodes().isEmpty() }
        clickText(R.string.effects_tab_music)
        assertShown(R.string.music_privacy)

        // L'onglet garde son état : on revient sur Effets > Musique après un passage par l'Accueil.
        tab(R.string.tab_home)
        assertShown(R.string.section_power)
        tab(R.string.tab_effects)
        assertShown(R.string.music_privacy)

        // Scènes et Planning (+ éditeurs)
        tab(R.string.tab_scenes)
        assertShown(R.string.scenes_empty)
        clickText(R.string.scene_create_from_current)
        assertShown(R.string.scene_new)
        rule.onAllNodes(hasText(s(R.string.scene_name))).onFirst().performTextInput("Soirée")
        clickText(R.string.action_save)
        // Retour à la grille : la scène y est.
        // L'indication n'apparaît que sur la grille, quand elle contient au moins une scène.
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(s(R.string.scenes_hint))).fetchSemanticsNodes().isNotEmpty() }
        text(R.string.scenes_hint).assertExists()
        rule.onAllNodes(hasText("Soirée")).onFirst().assertExists()
        tab(R.string.tab_planning)
        assertShown(R.string.planning_empty)
        clickText(R.string.action_create_schedule)
        assertShown(R.string.schedule_new)
        clickText(R.string.action_save)
        // Retour à la liste (seule à avoir le bouton « Réveil lumineux »), avec l'horaire créé.
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(s(R.string.wake_create))).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(hasText(s(R.string.executor_app_badge), substring = true)).onFirst().assertExists()
        clickText(R.string.wake_create)
        assertShown(R.string.wake_text)
        back()

        // Appareils, depuis l'en-tête
        clickIcon(R.string.title_devices)
        assertShown(R.string.action_scan)
        back()

        // Réglages et toutes leurs sous-pages
        clickIcon(R.string.title_settings)
        val pages = listOf(
            R.string.settings_appearance to R.string.appearance_mode,
            R.string.settings_language to R.string.language_system,
            R.string.settings_behavior to R.string.behavior_battery_title,
            R.string.settings_integrations to R.string.integrations_allow,
            R.string.settings_backup to R.string.backup_export_title,
            R.string.settings_diagnostic to R.string.diagnostic_send_title,
            R.string.settings_about to R.string.about_license,
        )
        for ((item, content) in pages) {
            clickText(item)
            assertShown(content)
            back()
            assertShown(R.string.settings_about)
        }
        back()
        assertShown(R.string.tab_planning)
    }
}
