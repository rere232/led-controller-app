package fr.ledlibre.music

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.projection.MediaProjection
import android.os.Build
import androidx.annotation.RequiresApi
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.Visualizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

/** D'où vient le son du mode musique. */
enum class MusicSource {
    /** Micro du téléphone (permission RECORD_AUDIO demandée à l'activation). */
    MIC,

    /** Son joué par le téléphone, via `Visualizer`, si l'appareil le permet. */
    OUTPUT,
}

/** Flux de trames audio (flottants -1..1, taille puissance de 2). Rien n'est enregistré. */
interface AudioFrames {
    val sampleRate: Int
    fun frames(): Flow<FloatArray>
}

/** Micro du téléphone, lu par blocs de 1024 échantillons et jamais conservé. */
class MicFrames : AudioFrames {
    override val sampleRate = SAMPLE_RATE

    @SuppressLint("MissingPermission") // demandée par l'UI juste avant
    override fun frames(): Flow<FloatArray> = readFrames {
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        AudioRecord(
            MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, MusicAnalyzer.FRAME_SIZE * 4),
        )
    }
}

/**
 * Son joué par le téléphone, Android 10+ : capture de lecture (AudioPlaybackCapture), autorisée
 * par l'utilisateur via la boîte de dialogue de partage d'écran. C'est l'API prévue pour ça,
 * contrairement au Visualizer global, muet sur beaucoup de téléphones récents.
 * Les apps qui interdisent la capture (certains services de streaming) restent muettes.
 */
@RequiresApi(Build.VERSION_CODES.Q)
class PlaybackFrames(private val projection: MediaProjection) : AudioFrames {
    override var sampleRate = SAMPLE_RATE
        private set

    @SuppressLint("MissingPermission") // RECORD_AUDIO demandée par l'UI juste avant
    override fun frames(): Flow<FloatArray> = readFrames(onClose = { runCatching { projection.stop() } }) {
        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        // 44,1 kHz d'abord, 48 kHz si le téléphone refuse (fréquence native de beaucoup de puces).
        var lastError: Throwable? = null
        for (rate in intArrayOf(SAMPLE_RATE, 48_000)) {
            val record = runCatching {
                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()
                val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                AudioRecord.Builder()
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(maxOf(minBuf, MusicAnalyzer.FRAME_SIZE * 4))
                    .setAudioPlaybackCaptureConfig(config)
                    .build()
            }.onFailure { lastError = it }.getOrNull()
            if (record != null && record.state == AudioRecord.STATE_INITIALIZED) {
                sampleRate = rate
                return@readFrames record
            }
            record?.release()
        }
        throw IllegalStateException("capture de lecture impossible", lastError)
    }
}

private const val SAMPLE_RATE = 44_100

/** Lit un AudioRecord par blocs de 1024 échantillons ; rien n'est conservé. */
private fun readFrames(onClose: () -> Unit = {}, open: () -> AudioRecord): Flow<FloatArray> = flow {
    val record = open()
    try {
        check(record.state == AudioRecord.STATE_INITIALIZED) { "source audio indisponible" }
        val buffer = ShortArray(MusicAnalyzer.FRAME_SIZE)
        record.startRecording()
        while (currentCoroutineContext().isActive) {
            var read = 0
            while (read < buffer.size) {
                val n = record.read(buffer, read, buffer.size - read)
                if (n <= 0) error("lecture audio impossible ($n)")
                read += n
            }
            emit(MusicAnalyzer.toFloats(buffer))
        }
    } finally {
        runCatching { record.stop() }
        record.release()
        onClose()
    }
}.flowOn(Dispatchers.IO)

/**
 * Son de sortie du téléphone, Android 8 et 9 : Visualizer sur la session 0 (obsolète ensuite,
 * et souvent muet sur les téléphones récents). Indisponible sur certains appareils : le flux échoue alors.
 */
class OutputFrames : AudioFrames {
    // Le Visualizer donne sa fréquence en milliHertz ; 44,1 kHz est la valeur courante.
    override var sampleRate = 44_100
        private set

    override fun frames(): Flow<FloatArray> = callbackFlow {
        val v = Visualizer(0)
        val size = Visualizer.getCaptureSizeRange()[1].coerceAtMost(MusicAnalyzer.FRAME_SIZE)
        v.enabled = false
        v.captureSize = size
        sampleRate = v.samplingRate / 1000
        v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
            override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray, rate: Int) {
                // Octets non signés centrés sur 128.
                trySend(FloatArray(waveform.size) { ((waveform[it].toInt() and 0xFF) - 128) / 128f })
            }

            override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, rate: Int) = Unit
        }, Visualizer.getMaxCaptureRate(), true, false)
        v.enabled = true
        awaitClose {
            runCatching { v.enabled = false }
            v.release()
        }
    }
}
