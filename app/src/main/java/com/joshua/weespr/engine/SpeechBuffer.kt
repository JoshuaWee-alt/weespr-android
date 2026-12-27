package com.joshua.weespr.engine

import kotlin.math.sqrt

/** Quieter than this is never speech. */
private const val MIN_SOUND_RMS = 0.005f
/** Speech is anything well above the quietest moment of the last three seconds. */
private const val SPEECH_OVER_FLOOR = 3f
private const val MAX_FLOOR = 0.02f
private const val FLOOR_FRAMES = 60

/** Loudness must last this long to count as speech, so a click does not. */
private const val MIN_SPEECH_SAMPLES = SAMPLE_RATE / 10
private const val PAUSE_SAMPLES = SAMPLE_RATE * 7 / 10

/** Short pieces are recognised less well (tested on real recordings), so pieces stay long. */
private const val MIN_SEGMENT_SAMPLES = SAMPLE_RATE * 15
/** Decoding a very long piece needs too much memory, so cut here even without a pause. */
private const val MAX_SEGMENT_SAMPLES = SAMPLE_RATE * 45
private const val FORCED_CUT_SEARCH_FRAMES = 100

/**
 * The audio not yet sent for decoding, with simple energy-based pause detection.
 * Not thread-safe: written by the microphone thread, read after it has finished.
 */
internal class SpeechBuffer {
    private val frames = ArrayList<FloatArray>()
    private val levels = ArrayList<Float>()
    private val recent = ArrayDeque<Float>()
    private var size = 0
    private var loudRun = 0

    /** Also read by the main thread, to time key presses. */
    @Volatile
    var totalSamples = 0
        private set

    /** Where the held audio starts in the recording. */
    val heldFrom get() = totalSamples - size

    /** Any sound worth decoding. Generous: the model itself returns nothing for plain noise. */
    var hasSound = false
        private set

    /** Clear speech anywhere in this recording. Only used to decide about pauses. */
    var heardSpeech = false
        private set

    var quietSamples = 0
        private set

    /** A loud frame not yet long enough to be speech may be the start of a word, so no cut after it. */
    private val inPause get() = quietSamples >= PAUSE_SAMPLES && loudRun == 0

    val isEmpty get() = size == 0

    fun shouldCut(atPauses: Boolean): Boolean =
        size >= MAX_SEGMENT_SAMPLES ||
            (atPauses && heardSpeech && size >= MIN_SEGMENT_SAMPLES && inPause)

    /** Returns the frame's RMS. */
    fun add(frame: FloatArray): Float {
        var sum = 0f
        for (s in frame) sum += s * s
        val rms = sqrt(sum / frame.size)
        frames.add(frame)
        levels.add(rms)
        size += frame.size
        totalSamples += frame.size
        recent.addLast(rms)
        if (recent.size > FLOOR_FRAMES) recent.removeFirst()

        if (rms > MIN_SOUND_RMS) hasSound = true
        val floor = minOf(recent.min(), MAX_FLOOR)
        if (rms > maxOf(floor * SPEECH_OVER_FLOOR, MIN_SOUND_RMS)) {
            loudRun += frame.size
            if (loudRun >= MIN_SPEECH_SAMPLES) {
                heardSpeech = true
                quietSamples = 0
            }
        } else {
            loudRun = 0
            quietSamples += frame.size
        }
        return rms
    }

    /**
     * Removes and returns held audio, followed by [paddingMs] of silence. Unless [all], a cut made
     * without a pause is placed at the quietest moment of the last five seconds, to miss words.
     */
    fun take(paddingMs: Int, all: Boolean): FloatArray {
        val count = if (all || inPause) frames.size else {
            val from = maxOf(1, frames.size - FORCED_CUT_SEARCH_FRAMES)
            (from until frames.size).minBy { levels[it] }
        }
        val taken = frames.subList(0, count)
        val length = taken.sumOf { it.size }
        val out = FloatArray(length + paddingMs.coerceAtLeast(0) * (SAMPLE_RATE / 1000))
        var at = 0
        for (f in taken) {
            f.copyInto(out, at)
            at += f.size
        }
        taken.clear()
        levels.subList(0, count).clear()
        size -= length
        return out
    }
}
