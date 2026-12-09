package fr.ledlibre.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import fr.ledlibre.R
import fr.ledlibre.data.AppearanceSettings
import fr.ledlibre.ui.onboarding.OnboardingScreen
import fr.ledlibre.ui.theme.LedTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Présentation : on peut toujours la passer, et la dernière page mène à la connexion. */
@RunWith(RobolectricTestRunner::class)
class OnboardingScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private fun s(@StringRes id: Int) = ctx.getString(id)
    private val results = mutableListOf<Boolean>()

    private fun show() = rule.setContent {
        LedTheme(AppearanceSettings(reduceMotion = true), ledColor = null) { OnboardingScreen { results += it } }
    }

    private fun click(@StringRes id: Int) {
        rule.onAllNodes(hasText(s(id)) and hasClickAction()).onFirst().performClick()
        rule.waitForIdle()
    }

    @Test fun skip_on_first_page_finishes_without_connecting() {
        show()
        click(R.string.onboarding_skip)
        assertEquals(listOf(false), results)
    }

    @Test fun skip_is_offered_on_the_middle_page_too() {
        show()
        click(R.string.onboarding_next)
        rule.onNodeWithText(s(R.string.onboarding_how_title)).assertIsDisplayed()
        click(R.string.onboarding_skip)
        assertEquals(listOf(false), results)
    }

    @Test fun last_page_connects_or_postpones() {
        show()
        click(R.string.onboarding_next)
        click(R.string.onboarding_next)
        rule.onNodeWithText(s(R.string.onboarding_connect_title)).assertIsDisplayed()
        // Plus de « Passer » ici : « Plus tard » le remplace.
        assertTrue(rule.onAllNodes(hasText(s(R.string.onboarding_skip))).fetchSemanticsNodes().isEmpty())
        click(R.string.onboarding_later)
        click(R.string.onboarding_connect_now)
        assertEquals(listOf(false, true), results)
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onNodeWithText(t: String) = onAllNodes(hasText(t)).onFirst()
}
