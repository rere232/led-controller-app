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
        usesMic = controller.state.value.music != null
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), foregroundType())
        acquireWakeLock()

        scope.launch {
            combine(controller.state, controller.backgroundActive) { s, active -> s to active }
                .distinctUntilChanged()
                .collect { (s, active) ->
                    if (active) wasActive = true
                    if (!active) {
                        // On ne s'arrête qu'à la fin d'un travail qui a réellement tourné. Au démarrage,
                        // rien ne tourne encore quand le service est lancé pour une capture audio :
                        // s'arrêter ici tuait la capture que l'utilisateur venait d'autoriser.
                        if (wasActive) stopSelf()
                    } else {
                        // Les deux sources du mode musique passent par RECORD_AUDIO : type « microphone »
                        // pour continuer écran éteint (Android 11+) ; « mediaProjection » pour la capture.
                        val mic = s.music != null
                        val projection = (s.music == MusicSource.OUTPUT || s.screenSync) && this@LedService.projection != null
                        if (mic != usesMic || projection != usesProjection) {
                            usesMic = mic
                            usesProjection = projection
                            if (!projection) releaseProjection()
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
            ACTION_CAPTURE_OUTPUT -> startOutputCapture(intent)
            ACTION_CAPTURE_SCREEN -> startScreenCapture(intent)
            // Démarrage simple : si le travail est déjà fini, inutile de rester au premier plan.
            else -> if (!controller.backgroundActive.value && !wasActive) stopSelf()
        }
        // Après la mort du processus, l'effet est perdu de toute façon : pas de redémarrage automatique.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseProjection()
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
    private var usesProjection = false
    private var wasActive = false
    private var projection: android.media.projection.MediaProjection? = null

    /**
     * Mode musique « son du téléphone » (Android 10+) : l'utilisateur a accepté la capture.
     * Android 14 exige le type « mediaProjection » au premier plan avant d'obtenir la projection.
     */
    private fun startOutputCapture(intent: Intent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val code = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        @Suppress("DEPRECATION")
        val data: Intent? = intent.getParcelableExtra(EXTRA_RESULT_DATA)
        val result = runCatching {
            usesMic = true
            val p = obtainProjection(code, data) { controller.state.value.music == MusicSource.OUTPUT }
            controller.startMusic(MusicSource.OUTPUT, fr.ledlibre.music.PlaybackFrames(p))
        }
        result.exceptionOrNull()?.let { e ->
            usesProjection = false
            releaseProjection()
            controller.reportMusicFailure(e)
            if (!controller.backgroundActive.value) stopSelf()
        }
    }

    /**
     * Projection accordée par l'utilisateur. Android 14 exige le type « mediaProjection » au premier plan
     * avant de l'obtenir, et un rappel enregistré avant toute capture. [stillUsed] : quand Android arrête
     * la capture (barre d'état, autre app), le mode qui l'utilise s'arrête aussi.
     */
    private fun obtainProjection(code: Int, data: Intent?, stillUsed: () -> Boolean): android.media.projection.MediaProjection {
        usesProjection = true
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), foregroundType())
        val mpm = getSystemService(android.media.projection.MediaProjectionManager::class.java)
        val p = mpm.getMediaProjection(code, data ?: error("pas d'autorisation"))
        p.registerCallback(object : android.media.projection.MediaProjection.Callback() {
            override fun onStop() {
                // Une ancienne projection (mode précédent) ne doit pas effacer la nouvelle.
                if (projection !== p) return
                projection = null
                if (stillUsed()) controller.stopAppEffect()
            }
        }, android.os.Handler(mainLooper))
        projection = p
        return p
    }

    /** Mode « suivre l'écran » : l'utilisateur a accepté la capture de l'écran. Pas de micro. */
    private fun startScreenCapture(intent: Intent) {
        val code = intent.getIntExtra(EXTRA_RESULT_CODE, 0)

        @Suppress("DEPRECATION")
        val data: Intent? = intent.getParcelableExtra(EXTRA_RESULT_DATA)
        val result = runCatching {
            usesMic = false
            val p = obtainProjection(code, data) { controller.state.value.screenSync }
            val metrics = resources.displayMetrics
            val frames = fr.ledlibre.screen.ScreenFrames(p, metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
            controller.startScreenSync(frames.colors())
        }
        result.exceptionOrNull()?.let { e ->
            usesProjection = false
            releaseProjection()
            controller.reportScreenFailure(e)
            if (!controller.backgroundActive.value) stopSelf()
        }
    }

    private fun releaseProjection() {
        projection?.let { runCatching { it.stop() } }
        projection = null
    }

    private fun foregroundType(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (usesMic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (usesProjection) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        return type
    }

    private fun notificationManager() = getSystemService(NotificationManager::class.java)

    private fun buildNotification(): Notification {
        val s = controller.state.value
        val rgb = s.rgb()
        val argb = (0xFF shl 24) or (rgb.r shl 16) or (rgb.g shl 8) or rgb.b
        val effectName = s.music?.let { getString(R.string.effects_tab_music) }
            ?: getString(R.string.screen_sync_title).takeIf { s.screenSync }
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
        const val ACTION_CAPTURE_OUTPUT = "fr.ledlibre.action.CAPTURE_OUTPUT_INTERNAL"
        const val ACTION_CAPTURE_SCREEN = "fr.ledlibre.action.CAPTURE_SCREEN_INTERNAL"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"

        /** Lance la capture du son du téléphone avec l'autorisation donnée par l'utilisateur. */
        fun startOutputCapture(ctx: Context, resultCode: Int, data: Intent) {
            val i = Intent(ctx, LedService::class.java)
                .setAction(ACTION_CAPTURE_OUTPUT)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
            runCatching { ContextCompat.startForegroundService(ctx, i) }
        }

        /** Lance le mode « suivre l'écran » avec l'autorisation de capture donnée par l'utilisateur. */
        fun startScreenCapture(ctx: Context, resultCode: Int, data: Intent) {
            val i = Intent(ctx, LedService::class.java)
                .setAction(ACTION_CAPTURE_SCREEN)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
            runCatching { ContextCompat.startForegroundService(ctx, i) }
        }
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
