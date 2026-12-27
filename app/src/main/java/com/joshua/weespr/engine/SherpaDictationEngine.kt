package com.joshua.weespr.engine

import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import android.Manifest
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.joshua.weespr.data.AppSettings
import com.joshua.weespr.data.SettingsStore
import java.io.File
import kotlin.math.log10
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val MAX_RECORDING_SAMPLES = SAMPLE_RATE * 60 * 10

private const val NO_MIC_PERMISSION = "Microphone not allowed. Allow it in the Weespr Keyboard app."
private const val NO_MODEL = "The speech model has not been copied to the phone yet."
private const val LOAD_FAILED = "The speech model could not be loaded. Try copying it over again."
private const val DECODE_FAILED = "Could not turn that into text. Please try again."

/**
 * [lock] guards [current], [idleTimer], [warmUps] and every change of [state] and [level].
 * The native model lives on the [Recogniser] thread only.
 */
class SherpaDictationEngine(context: Context, private val settings: SettingsStore) : DictationEngine {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val recogniser = Recogniser()
    private val lock = Any()
    private var current: Session? = null
    private var idleTimer: Job? = null
    private var warmUps = 0

    private val mutableState = MutableStateFlow<EngineState>(EngineState.Idle)
    override val state: StateFlow<EngineState> = mutableState
    private val mutableLevel = MutableStateFlow(0f)
    override val level: StateFlow<Float> = mutableLevel

    /** One dictation, from start() until its text is returned or it is thrown away. */
    private inner class Session(val options: AppSettings, val onAutoStop: () -> Unit) {
        val dir = modelDir(options.modelId)
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Default)
        val result = CompletableDeferred<Transcript?>()

        // The next three belong to the microphone thread until recorder.done completes.
        val buffer = SpeechBuffer()
        val segments = ArrayList<Deferred<Heard>>()
        /** Guarded by [lock]. */
        val taps = ArrayList<Tap>()
        private var autoStopSent = false

        @Volatile var stopping = false
        lateinit var load: Deferred<Long>
        val recorder = MicRecorder(MAX_RECORDING_SAMPLES, ::onStarted, ::onFrame, ::onRecorderEnd)

        private fun onStarted() {
            synchronized(lock) {
                if (current === this && !stopping) mutableState.value = EngineState.Recording(System.currentTimeMillis())
            }
        }

        private fun onFrame(frame: FloatArray) {
            val rms = buffer.add(frame)
            publishLevel(this, rms)
            if (stopping) return
            if (buffer.shouldCut(options.decodeAtPauses)) decodeHeld(all = false)
            val limit = options.autoStopSilenceMs
            if (!autoStopSent && limit > 0 && buffer.heardSpeech &&
                buffer.quietSamples >= limit.toLong() * SAMPLE_RATE / 1000
            ) {
                autoStopSent = true
                requestStop(this)
            }
        }

        /** Queues the held audio for decoding; the single decode thread keeps segments in order. */
        fun decodeHeld(all: Boolean) {
            if (buffer.isEmpty) return // a pause cut has just taken everything
            val startSec = buffer.heldFrom.toFloat() / SAMPLE_RATE
            val samples = buffer.take(options.paddingMs, all)
            segments += scope.async(recogniser.dispatcher) {
                recogniser.load(options.modelId, dir)
                // One bad piece must not cost the rest of what was said.
                runCatching { recogniser.decode(samples, startSec) }
                    .recoverCatching { recogniser.decode(samples, startSec) }
                    .getOrElse { Heard("[\u2026]", emptyList(), emptyList(), startSec, failed = true) }
            }
        }

        private fun onRecorderEnd(failure: String?) {
            // Keep what was said: at the length cap, or if the microphone failed part way.
            if (failure == null || buffer.hasSound) requestStop(this)
            else end(this, EngineState.Error(failure))
        }
    }

    init {
        scope.launch {
            settings.flow.map { it.unloadAfterMinutes }.distinctUntilChanged().drop(1).collect { minutes ->
                synchronized(lock) { if (current == null) startIdleTimer(minutes) }
            }
        }
        app.registerComponentCallbacks(object : ComponentCallbacks2 {
            @Suppress("DEPRECATION")
            override fun onTrimMemory(level: Int) {
                // Android 14 and later only send UI_HIDDEN and BACKGROUND.
                if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                    level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
                ) releaseIfUnused()
            }

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = releaseIfUnused()

            override fun onConfigurationChanged(newConfig: Configuration) = Unit
        })
    }

    override fun modelDir(id: String): File = File(app.getExternalFilesDir(null) ?: app.filesDir, "models/$id")

    override fun isInstalled(id: String): Boolean = ModelFiles.find(modelDir(id)) != null

    override fun unload() {
        synchronized(lock) { idleTimer?.cancel() }
        releaseIfUnused()
    }

    override fun warmUp() {
        synchronized(lock) {
            if (current != null) return
            val options = settings.flow.value
            val id = options.modelId
            if (!isInstalled(id)) return
            idleTimer?.cancel()
            val turn = ++warmUps
            if (!recogniser.isLoaded(id)) mutableState.value = EngineState.LoadingModel
            val load = scope.async(recogniser.dispatcher) { recogniser.load(id, modelDir(id)) }
            scope.launch {
                val failed = runCatching { load.await() }.isFailure
                synchronized(lock) {
                    if (current == null && turn == warmUps) {
                        mutableState.value = if (failed) EngineState.Error(LOAD_FAILED) else EngineState.Idle
                        startIdleTimer(options.unloadAfterMinutes)
                    }
                }
            }
        }
    }

    override fun start(onAutoStop: () -> Unit): Boolean {
        synchronized(lock) {
            if (current != null) return false // already recording or transcribing
            if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                mutableState.value = EngineState.Error(NO_MIC_PERMISSION)
                return false
            }
            val options = settings.flow.value
            if (!isInstalled(options.modelId)) {
                mutableState.value = EngineState.Error(NO_MODEL)
                return false
            }
            idleTimer?.cancel()
            val session = Session(options, onAutoStop)
            current = session
            session.load = session.scope.async(recogniser.dispatcher) {
                recogniser.load(options.modelId, session.dir)
            }
            warmUps++ // a warm-up still running must not touch the state now
            if (mutableState.value is EngineState.Error) mutableState.value = EngineState.Idle
            session.recorder.start()
            return true
        }
    }

    override fun addSymbol(symbol: String) {
        synchronized(lock) {
            current?.let { it.taps += Tap(it.buffer.totalSamples.toFloat() / SAMPLE_RATE, symbol) }
        }
    }

    override fun removeLastSymbol() {
        synchronized(lock) { current?.taps?.removeLastOrNull() }
    }

    override suspend fun stop(): Transcript? {
        val session = synchronized(lock) {
            val s = current?.takeUnless { it.stopping } ?: return null
            s.stopping = true
            mutableLevel.value = 0f
            s
        }
        session.recorder.stop()
        // Runs in the session's scope, so it finishes even if the caller goes away.
        session.scope.launch { finish(session) }
        return session.result.await()
    }

    override fun cancel() {
        synchronized(lock) {
            val session = current
            if (session != null) end(session, EngineState.Idle)
            else if (mutableState.value is EngineState.Error) mutableState.value = EngineState.Idle
        }
    }

    private suspend fun finish(session: Session) {
        var loading = true
        try {
            session.recorder.done.await()
            val buffer = session.buffer
            val failure = session.recorder.failure
            val taps = synchronized(lock) { session.taps.toList() }
            if (!buffer.hasSound && (taps.isEmpty() || failure != null)) {
                end(session, if (failure == null) EngineState.Idle else EngineState.Error(failure))
                return
            }
            if (!session.load.isCompleted) show(session, EngineState.LoadingModel)
            val loadMs = session.load.await()
            loading = false
            show(session, EngineState.Transcribing)
            val started = SystemClock.elapsedRealtime()
            session.decodeHeld(all = true)
            val heard = session.segments.awaitAll().continued()
            check(heard.none { it.failed } || heard.any { !it.failed && it.text.isNotBlank() })
            val raw = if (taps.isEmpty()) heard.map { it.text }.filter { it.isNotBlank() }.joinToString(" ")
            else TapPlacer.place(heard, taps)
            val decodeMs = SystemClock.elapsedRealtime() - started
            val audioMs = buffer.totalSamples * 1000L / SAMPLE_RATE
            val transcript = if (raw.isEmpty()) null // noise only
            else Transcript(raw, audioMs, decodeMs, loadMs, (Debug.getPss() / 1024).toInt())
            end(session, EngineState.Idle, transcript)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) { // includes a missing native library and running out of memory
            end(session, EngineState.Error(if (loading) LOAD_FAILED else DECODE_FAILED))
        }
    }

    /** Ends the session once; later calls for it do nothing. */
    private fun end(session: Session, next: EngineState, transcript: Transcript? = null) {
        synchronized(lock) {
            if (current !== session) return
            current = null
            session.stopping = true
            session.recorder.stop()
            mutableState.value = next
            mutableLevel.value = 0f
            session.result.complete(transcript)
            session.job.cancel() // drops queued decodes; one already running finishes and is ignored
            startIdleTimer(session.options.unloadAfterMinutes)
        }
    }

    private fun show(session: Session, next: EngineState) {
        synchronized(lock) { if (current === session) mutableState.value = next }
    }

    private fun publishLevel(session: Session, rms: Float) {
        // -55 dB to -10 dB fills the meter; it rises faster than it falls.
        val target = ((20f * log10(maxOf(rms, 1e-6f)) + 55f) / 45f).coerceIn(0f, 1f)
        synchronized(lock) {
            if (current !== session || session.stopping) return
            val old = mutableLevel.value
            mutableLevel.value = old + (target - old) * if (target > old) 0.6f else 0.25f
        }
    }

    private fun requestStop(session: Session) {
        main.post {
            if (synchronized(lock) { current === session && !session.stopping }) session.onAutoStop()
        }
    }

    /** Call with [lock] held. */
    private fun startIdleTimer(minutes: Int) {
        idleTimer?.cancel()
        if (minutes <= 0) return
        idleTimer = scope.launch {
            delay(minutes * 60_000L)
            releaseIfUnused()
        }
    }

    private fun releaseIfUnused() {
        synchronized(lock) {
            // Queued under the lock, so a later start() always loads after this release.
            if (current == null) scope.launch(recogniser.dispatcher) { recogniser.release() }
        }
    }
}
