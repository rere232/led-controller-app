package fr.ledlibre.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fr.ledlibre.LedLibreApp
import fr.ledlibre.MainActivity
import fr.ledlibre.R
import fr.ledlibre.protocol.ColorInput
import fr.ledlibre.music.MusicSource
import fr.ledlibre.ui.components.labelRes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Garde la connexion BLE et fait tourner les effets maison écran éteint.
 * Démarré seulement quand un effet tourne ([LedController.backgroundActive]), arrêté tout seul ensuite.
 */
class LedService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val controller by lazy { (application as LedLibreApp).container.controller }
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        // startForeground doit suivre startForegroundService de près : notification immédiate.
        usesMic = controller.state.value.music == MusicSource.MIC
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), foregroundType())
        acquireWakeLock()

        scope.launch {
            combine(controller.state, controller.backgroundActive) { s, active -> s to active }
                .distinctUntilChanged()
                .collect { (_, active) ->
                    if (!active) {
                        stopSelf()
                    } else {
                        val mic = controller.state.value.music == MusicSource.MIC
                        if (mic != usesMic) {
                            // Le micro écran éteint exige le type « microphone » (Android 11+).
                            usesMic = mic
                            runCatching {
                                ServiceCompat.startForeground(this@LedService, NOTIFICATION_ID, buildNotification(), foregroundType())
                            }
                        }
                        notificationManager().notify(NOTIFICATION_ID, buildNotification())
                    }
                }
        }
        // Le wake lock a une durée limitée (bonne pratique) : on le renouvelle tant que le service vit.
        scope.launch {
            while (isActive) {
                delay(WAKE_LOCK_RENEW_MS)
                acquireWakeLock()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_EFFECT -> controller.stopAnyEffect()
            ACTION_TOGGLE_POWER -> controller.togglePower()
        }
        // Après la mort du processus, l'effet est perdu de toute façon : pas de redémarrage automatique.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        val lock = wakeLock ?: getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ledlibre:effect")
            .also { it.setReferenceCounted(false); wakeLock = it }
        // CPU éveillé pour envoyer les trames écran éteint ; l'écran, lui, peut s'éteindre.
        lock.acquire(WAKE_LOCK_TIMEOUT_MS)
    }

    private var usesMic = false

    private fun foregroundType(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (usesMic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        return type
    }

    private fun notificationManager() = getSystemService(NotificationManager::class.java)

    private fun buildNotification(): Notification {
        val s = controller.state.value
        val rgb = s.rgb()
        val argb = (0xFF shl 24) or (rgb.r shl 16) or (rgb.g shl 8) or rgb.b
        val effectName = s.music?.let { getString(R.string.effects_tab_music) }
            ?: s.customEffect?.name
            ?: s.appEffect?.let { getString(it.labelRes) }
        val title = effectName?.let { getString(R.string.notif_effect_running, it) } ?: getString(R.string.notif_connected)

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(getString(R.string.notif_color, ColorInput.formatHex(rgb)))
            .setLargeIcon(colorBitmap(argb))
            .setColor(argb)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .addAction(0, getString(R.string.notif_power), action(ACTION_TOGGLE_POWER, 1))
            .addAction(0, getString(R.string.notif_stop), action(ACTION_STOP_EFFECT, 2))
            .build()
    }

    private fun action(name: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, LedService::class.java).setAction(name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Pastille de la couleur actuelle, en grande icône. */
    private fun colorBitmap(argb: Int): Bitmap {
        val size = (48 * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb })
        return bmp
    }

    companion object {
        private const val CHANNEL_ID = "effects"
        private const val NOTIFICATION_ID = 1
        const val ACTION_STOP_EFFECT = "fr.ledlibre.action.STOP_EFFECT_INTERNAL"
        const val ACTION_TOGGLE_POWER = "fr.ledlibre.action.TOGGLE_POWER_INTERNAL"
        private const val WAKE_LOCK_TIMEOUT_MS = 15 * 60_000L
        private const val WAKE_LOCK_RENEW_MS = 10 * 60_000L

        fun createChannel(ctx: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID, ctx.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW,
            ).apply { description = ctx.getString(R.string.notif_channel_description) }
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        /** Appelé quand un effet démarre (depuis l'UI : l'app est au premier plan). */
        fun start(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, LedService::class.java)) }
        }
    }
}
