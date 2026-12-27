package com.joshua.weespr.engine

import android.util.Log
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher

internal class ModelFiles(val encoder: File, val decoder: File, val joiner: File, val tokens: File) {
    companion object {
        /** Null unless all four files are there. */
        fun find(dir: File): ModelFiles? {
            val files = dir.listFiles()?.filter { it.isFile && it.length() > 0 }?.sortedBy { it.name } ?: return null
            fun onnx(prefix: String) = files.firstOrNull { it.name.startsWith(prefix) && it.name.endsWith(".onnx") }
            return ModelFiles(
                onnx("encoder") ?: return null,
                onnx("decoder") ?: return null,
                onnx("joiner") ?: return null,
                files.firstOrNull { it.name == "tokens.txt" } ?: return null,
            )
        }
    }
}

/**
 * Owns the native recogniser. Every function except [isLoaded] must run on [dispatcher], a single
 * thread that runs work in order: so nothing is freed during a decode, and nothing is freed twice.
 */
internal class Recogniser {
    val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "weespr-decode") }.asCoroutineDispatcher()

    private var native: OfflineRecognizer? = null
    @Volatile private var loadedId: String? = null

    fun isLoaded(id: String) = loadedId == id

    /** Returns the load time in ms, 0 if this model was already loaded. */
    fun load(id: String, dir: File): Long {
        if (loadedId == id) return 0
        release() // never hold two models
        val files = checkNotNull(ModelFiles.find(dir))
        val started = SystemClock.elapsedRealtime()
        native = OfflineRecognizer(
            assetManager = null,
            config = OfflineRecognizerConfig(
                modelConfig = OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(
                        encoder = files.encoder.absolutePath,
                        decoder = files.decoder.absolutePath,
                        joiner = files.joiner.absolutePath,
                    ),
                    tokens = files.tokens.absolutePath,
                    numThreads = 4,
                    modelType = "nemo_transducer",
                ),
                decodingMethod = "greedy_search",
            ),
        )
        loadedId = id
        val ms = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1)
        Log.i("Weespr", "model loaded in $ms ms")
        return ms
    }

    fun decode(samples: FloatArray, startSec: Float): Heard {
        val recogniser = checkNotNull(native)
        val stream = recogniser.createStream()
        try {
            stream.acceptWaveform(samples, SAMPLE_RATE)
            recogniser.decode(stream)
            val result = recogniser.getResult(stream)
            return Heard(result.text.trim(), result.tokens.toList(), result.timestamps.toList(), startSec)
        } finally {
            stream.release()
        }
    }

    fun release() {
        loadedId = null
        native?.release()
        native = null
    }
}
