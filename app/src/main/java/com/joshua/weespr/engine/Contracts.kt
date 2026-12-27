package com.joshua.weespr.engine

import java.io.File
import kotlinx.coroutines.flow.StateFlow

data class ModelInfo(val id: String, val name: String, val detail: String, val sizeMb: Int)

object Models {
    val all = listOf(
        ModelInfo("parakeet-unified-en-0.6b", "Parakeet Unified 0.6B", "Most accurate. Uses more memory.", 631),
        ModelInfo("parakeet-tdt-110m-en", "Parakeet 110M", "Lighter and faster.", 136),
    )
}

sealed interface EngineState {
    data object Idle : EngineState
    data object LoadingModel : EngineState
    data class Recording(val startedAtMs: Long) : EngineState
    data object Transcribing : EngineState
    data class Error(val message: String) : EngineState
}

data class Transcript(
    val raw: String, // joined model output, untouched except for symbols added with addSymbol()
    val audioMs: Long,
    val decodeMs: Long, // wait after stop, not counting model load
    val loadMs: Long, // 0 if already loaded
    val memoryMb: Int, // app PSS after decoding
)

/** Process-wide, shared by the keyboard and the settings app. Get it with WeesprApp.engine. All calls are main-thread safe. */
interface DictationEngine {
    val state: StateFlow<EngineState>
    /** 0..1 microphone level while recording. */
    val level: StateFlow<Float>
    fun modelDir(id: String): File
    fun isInstalled(id: String): Boolean
    /** Frees the model now, unless a recording is using it. */
    fun unload()

    /** Loads the chosen model early so the first dictation is quick. */
    fun warmUp()
    /**
     * Starts recording, loading the model alongside. State becomes Recording once the microphone is live.
     * Returns false, changing nothing for the current owner, if someone is already dictating or it cannot
     * start (then state is Error). [onAutoStop] runs on the main thread when recording should end by itself;
     * it should call [stop].
     */
    fun start(onAutoStop: () -> Unit): Boolean
    /** Stops and transcribes. Returns null for silence, cancellation or error (error is in [state]). */
    suspend fun stop(): Transcript?
    /** A symbol key was pressed while speaking: it will appear between the words said around now. */
    fun addSymbol(symbol: String)
    /** Takes back the latest [addSymbol]. */
    fun removeLastSymbol()
    /** Stops and throws the audio away. */
    fun cancel()
}
