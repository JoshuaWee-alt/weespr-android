package com.joshua.weespr.engine

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlin.concurrent.thread

internal const val SAMPLE_RATE = 16_000

/** About 50 ms, so the level updates about 20 times a second. */
private const val FRAME_SAMPLES = SAMPLE_RATE / 20

private const val MIC_BUSY = "The microphone is busy. Close any other app that is using it."
private const val MIC_BLOCKED = "The microphone is blocked. Check microphone access in the quick settings panel."
private const val MIC_DENIED = "Microphone not allowed. Allow it in the Weespr Keyboard app."

/**
 * One recording on its own thread, which alone touches the AudioRecord. Use once.
 * [onFrame] and [onEnd] run on that thread. Audio is only ever held in memory.
 */
internal class MicRecorder(
    private val maxSamples: Int,
    /** The microphone is live. */
    private val onStarted: () -> Unit,
    private val onFrame: (FloatArray) -> Unit,
    /** Called when the recording ends by itself: a failure message, or null at the length cap. */
    private val onEnd: (failure: String?) -> Unit,
) {
    @Volatile private var stopping = false
    private val finished = CompletableDeferred<Unit>()

    /** Completes once the last frame has been delivered and the microphone released. */
    val done: Deferred<Unit> get() = finished

    /** Set before [done] completes. */
    @Volatile var failure: String? = null
        private set

    fun start() {
        thread(name = "weespr-mic") {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                failure = record()
            } catch (_: SecurityException) {
                failure = MIC_DENIED
            } catch (_: Exception) {
                failure = MIC_BUSY
            } finally {
                if (!stopping) onEnd(failure)
                finished.complete(Unit)
            }
        }
    }

    fun stop() {
        stopping = true
    }

    @SuppressLint("MissingPermission") // checked by the engine; SecurityException is caught
    private fun record(): String? {
        if (stopping) return null
        val format = AudioFormat.ENCODING_PCM_16BIT
        val minBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, format)
        val audio = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            format,
            maxOf(minBytes, SAMPLE_RATE * 2), // one second, so a busy phone drops nothing
        )
        try {
            if (audio.state != AudioRecord.STATE_INITIALIZED) return MIC_BUSY
            audio.startRecording()
            if (audio.recordingState != AudioRecord.RECORDSTATE_RECORDING) return MIC_BUSY
            onStarted()
            val pcm = ShortArray(FRAME_SAMPLES)
            var silenced = true // Android feeds exact zeros when it blocks the microphone
            var total = 0
            // The read in progress when stop() is called is still delivered: it holds the last word.
            do {
                val count = audio.read(pcm, 0, minOf(pcm.size, maxSamples - total))
                if (count <= 0) return MIC_BUSY
                total += count
                if (silenced) silenced = (0 until count).all { pcm[it].toInt() == 0 }
                onFrame(FloatArray(count) { pcm[it] / 32768f })
            } while (!stopping && total < maxSamples)
            return if (silenced && total >= SAMPLE_RATE / 2) MIC_BLOCKED else null
        } finally {
            audio.release()
        }
    }
}
