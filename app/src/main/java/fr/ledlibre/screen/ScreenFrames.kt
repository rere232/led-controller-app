package fr.ledlibre.screen

import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import fr.ledlibre.protocol.Rgb
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Couleurs de l'écran, capturées en toute petite image (64 pixels de large) : assez pour une
 * couleur dominante, trop petit pour lire quoi que ce soit. Rien n'est enregistré ni envoyé
 * ailleurs qu'au ruban. La projection est fournie par le service, avec l'accord de l'utilisateur.
 */
class ScreenFrames(
    private val projection: MediaProjection,
    private val screenWidth: Int,
    private val screenHeight: Int,
    private val densityDpi: Int
) {
    @SuppressLint("WrongConstant") // RGBA_8888 est bien accepté par ImageReader
    fun colors(): Flow<Rgb> = callbackFlow {
        val width = WIDTH
        val height = (WIDTH * screenHeight / screenWidth.coerceAtLeast(1)).coerceIn(1, WIDTH * 4)
        val thread = HandlerThread("ledlibre-screen").apply { start() }
        val handler = Handler(thread.looper)
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        var lastMillis = 0L
        reader.setOnImageAvailableListener({ r ->
            val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastMillis >= MIN_INTERVAL_MS) {
                    lastMillis = now
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
                    val pixels = ScreenColor.fromRgba(bytes, width, height, plane.rowStride, plane.pixelStride)
                    trySend(ScreenColor.dominant(pixels))
                }
            } finally {
                image.close()
            }
        }, handler)
        val display = projection.createVirtualDisplay(
            "ledlibre-screen",
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )
        awaitClose {
            runCatching { display.release() }
            runCatching { reader.close() }
            thread.quitSafely()
            runCatching { projection.stop() }
        }
    }

    private companion object {
        const val WIDTH = 64

        /** Une couleur toutes les 66 ms (15 par seconde) : plus que le ruban n'en affiche nettement. */
        const val MIN_INTERVAL_MS = 66L
    }
}
