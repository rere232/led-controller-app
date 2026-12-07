package fr.ledlibre.quick

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import fr.ledlibre.LedLibreApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

/** Intents publics : ignorés par défaut, exécutés une fois l'option activée. */
@RunWith(RobolectricTestRunner::class)
class ExternalCommandTest {
    private val app = ApplicationProvider.getApplicationContext<LedLibreApp>()
    private val c get() = app.container

    private fun send(intent: Intent) {
        ExternalCommandReceiver().onReceive(app, intent)
        repeat(20) {
            Thread.sleep(50)
            ShadowLooper.idleMainLooper()
        }
    }

    @Test fun disabled_by_default_then_allowed() = runBlocking {
        c.controller.awaitLoaded()
        // DataStore est partagé entre les tests de la même JVM : on repart de la valeur par défaut.
        c.automation.update { it.copy(allowExternalApps = fr.ledlibre.data.AutomationSettings().allowExternalApps) }
        send(Intent(QuickCommands.ACTION_POWER).putExtra(QuickCommands.EXTRA_ON, true))
        assertNull("refusé tant que l'option est désactivée", c.controller.state.value.power)

        c.automation.update { it.copy(allowExternalApps = true) }
        send(Intent(QuickCommands.ACTION_POWER).putExtra(QuickCommands.EXTRA_ON, true))
        assertEquals(true, c.controller.state.value.power)

        send(Intent(QuickCommands.ACTION_SET_COLOR).putExtra(QuickCommands.EXTRA_COLOR, "#0000FF").putExtra(QuickCommands.EXTRA_BRIGHTNESS, 50))
        assertEquals(2f / 3f, c.controller.state.value.hue, 1e-3f)
        assertEquals(0.5f, c.controller.state.value.bri, 1e-3f)

        // Sans extra « on » : bascule.
        send(Intent(QuickCommands.ACTION_POWER))
        assertEquals(false, c.controller.state.value.power)
    }

    @Test fun unknown_actions_are_ignored() = runBlocking {
        c.controller.awaitLoaded()
        c.automation.update { it.copy(allowExternalApps = true) }
        send(Intent("fr.ledlibre.action.SOMETHING_ELSE"))
        assertNull(c.controller.state.value.power)
    }
}
