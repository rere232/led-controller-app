package fr.ledlibre.service

import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import fr.ledlibre.LedLibreApp
import fr.ledlibre.R
import fr.ledlibre.effects.AppEffect
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/** Foreground service : notification, actions, wake lock, arrêt automatique. */
@RunWith(RobolectricTestRunner::class)
class LedServiceTest {
    private val app = ApplicationProvider.getApplicationContext<LedLibreApp>()
    private val controller get() = app.container.controller

    private fun idle() = repeat(5) {
        Thread.sleep(50)
        ShadowLooper.idleMainLooper()
    }

    @Test fun runs_in_foreground_while_an_effect_runs_then_stops() {
        runBlocking { controller.awaitLoaded() }
        controller.startAppEffect(AppEffect.AURORA)
        idle()

        val service = Robolectric.buildService(LedService::class.java).create().get()
        idle()
        val shadow = shadowOf(service)
        val notification = shadow.lastForegroundNotification
        assertNotNull("startForeground non appelé", notification)
        assertEquals(app.getString(R.string.notif_effect_running, app.getString(R.string.app_effect_aurora)),
            notification!!.extras.getString("android.title"))
        assertEquals(2, notification.actions.size)
        assertNotNull(app.getSystemService(NotificationManager::class.java).getNotificationChannel("effects"))
        assertTrue(org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock()!!.isHeld)

        // Bouton « Arrêter l'effet » de la notification
        service.onStartCommand(Intent(app, LedService::class.java).setAction(LedService.ACTION_STOP_EFFECT), 0, 1)
        idle()
        assertNull(controller.state.value.appEffect)
        assertTrue("le service doit s'arrêter seul", shadow.isStoppedBySelf)
        service.onDestroy()
        assertTrue(!org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock()!!.isHeld)
    }

    /**
     * Régression : lancé pour une capture audio, le service est créé avant que la capture tourne.
     * Il ne doit pas s'arrêter à ce moment-là (il tuait la capture tout juste autorisée).
     */
    @Test fun created_before_any_work_does_not_stop_itself() {
        runBlocking { controller.awaitLoaded() }
        controller.stopAnyEffect()
        idle()
        val service = Robolectric.buildService(LedService::class.java).create().get()
        idle()
        val shadow = shadowOf(service)
        assertTrue("arrêté dès sa création", !shadow.isStoppedBySelf)
        // Le travail démarre ensuite (comme la capture), puis s'arrête : là, le service s'arrête.
        controller.startAppEffect(AppEffect.AURORA)
        idle()
        controller.stopAnyEffect()
        idle()
        assertTrue(shadow.isStoppedBySelf)
        service.onDestroy()
    }

    @Test fun plain_start_with_nothing_running_stops() {
        runBlocking { controller.awaitLoaded() }
        controller.stopAnyEffect()
        idle()
        val service = Robolectric.buildService(LedService::class.java).create().get()
        service.onStartCommand(Intent(app, LedService::class.java), 0, 1)
        idle()
        assertTrue(shadowOf(service).isStoppedBySelf)
        service.onDestroy()
    }

    @Test fun power_action_toggles() {
        runBlocking { controller.awaitLoaded() }
        controller.power(true)
        controller.startAppEffect(AppEffect.CANDLE)
        idle()
        val service = Robolectric.buildService(LedService::class.java).create().get()
        service.onStartCommand(Intent(app, LedService::class.java).setAction(LedService.ACTION_TOGGLE_POWER), 0, 1)
        idle()
        assertEquals(false, controller.state.value.power)
        service.onDestroy()
    }
}
