package fr.ledlibre.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import fr.ledlibre.LedLibreApp
import fr.ledlibre.R
import fr.ledlibre.data.AppearanceSettings
import fr.ledlibre.ui.navigation.LedApp
import fr.ledlibre.ui.theme.LedTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Passage TalkBack automatisé : sur chaque écran principal, tout élément actionnable doit être
 * annoncé (texte ou description) et offrir une cible tactile d'au moins 48 dp.
 * Ne remplace pas un essai avec TalkBack sur un téléphone, mais attrape les oublis.
 */
@RunWith(RobolectricTestRunner::class)
// Rendu natif : en mode simplifié, Robolectric mesure le texte à quelques pixels de haut.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccessibilityTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun s(@StringRes id: Int) = ctx.getString(id)

    private fun SemanticsNode.isActionable() =
        config.getOrNull(SemanticsActions.OnClick) != null || config.getOrNull(SemanticsActions.SetProgress) != null

    private fun SemanticsNode.label(): String {
        val text = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ").orEmpty()
        val desc = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
        val state = config.getOrNull(SemanticsProperties.StateDescription).orEmpty()
        return "$text $desc $state".trim()
    }

    /** Vérifie l'écran affiché ; renvoie la liste des problèmes. */
    private fun audit(screen: String): List<String> {
        rule.waitForIdle()
        val density = ctx.resources.displayMetrics.density
        val min = 48 * density - 1 // tolérance d'arrondi
        val problems = mutableListOf<String>()
        val nodes = rule.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes()
            .flatMap { root -> generateSequence(listOf(root)) { lvl -> lvl.flatMap { it.children }.ifEmpty { null } }.flatten() }
        for (n in nodes.filter { it.isActionable() }) {
            // Libellé : sur le nœud lui-même ou fusionné depuis ses enfants (boutons, cartes…).
            val merged = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("id ${n.id}") { it.id == n.id })
                .fetchSemanticsNodes(atLeastOneRootRequired = false).firstOrNull()
            val label = (merged ?: n).label().ifEmpty { n.children.joinToString(" ") { it.label() }.trim() }
            if (label.isEmpty()) problems += "$screen : élément actionnable sans libellé (${n.boundsInRoot})"
            // Zone tactile réelle : Compose étend à 48 dp celle des petits éléments (boutons-icônes…).
            val b = n.touchBoundsInRoot
            // Les éléments hors écran (défilement) ont une taille nulle : on ne les compte pas.
            // Taille vérifiée pour les éléments cliquables. Les curseurs (SetProgress) portent leur
            // sémantique sur la piste interne ; leur zone de geste est le composant entier, porté à
            // 48 dp minimum par LabeledSlider.
            val clickable = n.config.getOrNull(SemanticsActions.OnClick) != null
            // Élément coupé par le bord de l'écran (à moitié défilé) : sa taille visible ne dit rien.
            val clipped = n.boundsInRoot.height < n.size.height - 1 || n.boundsInRoot.width < n.size.width - 1
            if (clickable && !clipped && b.width > 0 && b.height > 0 && (b.width < min || b.height < min)) {
                problems += "$screen : cible trop petite « $label » (${(b.width / density).toInt()}×${(b.height / density).toInt()} dp)"
            }
        }
        return problems
    }

    private fun clickText(@StringRes id: Int) {
        rule.onAllNodes(hasText(s(id)) and hasClickAction()).onFirst().performScrollTo().performClick()
        rule.waitForIdle()
    }

    /** Onglet de la barre du bas : pas de défilement. */
    private fun tab(@StringRes id: Int) {
        rule.onAllNodes(hasText(s(id)) and hasClickAction()).onFirst().performClick()
        rule.waitForIdle()
    }

    private fun clickIcon(@StringRes description: Int) {
        rule.onAllNodes(hasContentDescription(s(description)) and hasClickAction()).onFirst().performClick()
        rule.waitForIdle()
    }

    @Test fun main_screens_are_labelled_and_easy_to_touch() {
        val vm = LedViewModel(ApplicationProvider.getApplicationContext<LedLibreApp>())
        rule.setContent {
            LedTheme(AppearanceSettings(reduceMotion = true), ledColor = null) { LedApp(vm, WindowWidthSizeClass.Compact) }
        }
        val problems = mutableListOf<String>()
        problems += audit("Accueil")
        clickText(R.string.title_advanced_color)
        problems += audit("Couleur avancée")
        clickIcon(R.string.action_back)
        tab(R.string.tab_effects)
        problems += audit("Effets")
        tab(R.string.tab_scenes)
        problems += audit("Scènes")
        tab(R.string.tab_planning)
        problems += audit("Planning")
        clickIcon(R.string.title_devices)
        problems += audit("Appareils")
        clickIcon(R.string.action_back)
        clickIcon(R.string.title_settings)
        problems += audit("Réglages")
        clickText(R.string.settings_appearance)
        problems += audit("Apparence")
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun onboarding_is_labelled_and_easy_to_touch() {
        rule.setContent {
            LedTheme(AppearanceSettings(reduceMotion = true), ledColor = null) {
                fr.ledlibre.ui.onboarding.OnboardingScreen { }
            }
        }
        val problems = mutableListOf<String>()
        problems += audit("Présentation 1")
        tab(R.string.onboarding_next)
        problems += audit("Présentation 2")
        tab(R.string.onboarding_next)
        problems += audit("Présentation 3")
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
