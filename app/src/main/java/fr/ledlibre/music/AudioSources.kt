package fr.ledlibre.music

import android.annotation.SuppressLint
import android.media.AudioFormat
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
    override val sampleRate = 44_100

    @SuppressLint("MissingPermission") // demandée par l'UI juste avant
    override fun frames(): Flow<FloatArray> = flow {
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, MusicAnalyzer.FRAME_SIZE * 4),
        )
        check(record.state == AudioRecord.STATE_INITIALIZED) { "micro indisponible" }
        val buffer = ShortArray(MusicAnalyzer.FRAME_SIZE)
        try {
            record.startRecording()
            while (currentCoroutineContext().isActive) {
                var read = 0
                while (read < buffer.size) {
                    val n = record.read(buffer, read, buffer.size - read)
                    if (n <= 0) error("lecture du micro impossible ($n)")
                    read += n
                }
                emit(MusicAnalyzer.toFloats(buffer))
            }
        } finally {
            runCatching { record.stop() }
            record.release()
        }
    }.flowOn(Dispatchers.IO)
}

/** Son de sortie du téléphone (session 0). Indisponible sur certains appareils : le flux échoue alors. */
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
