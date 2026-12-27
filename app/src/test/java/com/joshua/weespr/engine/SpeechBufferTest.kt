package com.joshua.weespr.engine

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 50 ms, as the microphone delivers it. */
private const val FRAME = SAMPLE_RATE / 20
private const val PADDING_MS = 300
private const val PADDING = PADDING_MS * (SAMPLE_RATE / 1000)

private const val SPEECH = 0.1f
private const val QUIET = 0.001f

class SpeechBufferTest {
    private val buffer = SpeechBuffer()

    private fun frames(seconds: Double) = Math.round(seconds * SAMPLE_RATE / FRAME).toInt()

    /** A constant frame, so its RMS is [level]. */
    private fun frame(level: Float, size: Int = FRAME) = FloatArray(size) { level }

    private fun feed(seconds: Double, level: Float) = repeat(frames(seconds)) { buffer.add(frame(level)) }

    /** Feeds as the engine does; returns each cut as (frames added so far, samples taken). */
    private fun run(levels: List<Float>, atPauses: Boolean = true): List<Pair<Int, Int>> {
        val cuts = ArrayList<Pair<Int, Int>>()
        levels.forEachIndexed { i, level ->
            buffer.add(frame(level))
            if (buffer.shouldCut(atPauses)) cuts += i + 1 to buffer.take(PADDING_MS, all = false).size - PADDING
        }
        return cuts
    }

    private fun levels(seconds: Double, level: Float) = List(frames(seconds)) { level }

    /** Speech with a short dip between words, too short to be a pause. */
    private fun talking(seconds: Double, level: Float = SPEECH, dip: Float = QUIET) =
        List(frames(seconds)) { if (it % 10 >= 8) dip else level }

    @Test
    fun noSampleIsLostRepeatedOrReordered() {
        repeat(200) { seed ->
            val random = Random(seed)
            val buffer = SpeechBuffer()
            val sent = ArrayList<Float>()
            var added = 0
            var taken = 0
            fun check(all: Boolean) {
                val padding = random.nextInt(-10, 400)
                val out = buffer.take(padding, all)
                val length = out.size - maxOf(padding, 0) * (SAMPLE_RATE / 1000)
                for (i in 0 until length) assertEquals("seed $seed", sent[taken + i], out[i], 0f)
                for (i in length until out.size) assertEquals("seed $seed", 0f, out[i], 0f)
                taken += length
            }
            var silent = false
            repeat(random.nextInt(1, 1500)) {
                if (random.nextInt(40) == 0) silent = !silent
                // Every sample is its own position, so order shows; silent runs are all zeros.
                val size = if (random.nextInt(10) == 0) random.nextInt(1, FRAME) else FRAME
                val frame = FloatArray(size) { i -> if (silent) 0f else (added + i + 1).toFloat() }
                sent.addAll(frame.asList())
                added += size
                buffer.add(frame)
                if (buffer.shouldCut(random.nextBoolean())) check(all = false)
                else if (random.nextInt(200) == 0) check(all = random.nextBoolean() || added - taken <= FRAME)
            }
            check(all = true)
            assertEquals("seed $seed", added, buffer.totalSamples)
            assertEquals("seed $seed", added, taken)
        }
    }

    @Test
    fun cutsAtPausesKeepEverySample() {
        val levels = List(6) { talking(7.0 + it * 3) + levels(1.5, QUIET) }.flatten()
        val cuts = run(levels)
        assertTrue(cuts.size > 1)
        val rest = buffer.take(PADDING_MS, all = true).size - PADDING
        assertEquals(levels.size * FRAME, cuts.sumOf { it.second } + rest)
        assertEquals(levels.size * FRAME, buffer.totalSamples)
    }

    @Test
    fun pausesBeforeTheMinimumDoNotCut() {
        val early = talking(5.0) + levels(2.0, QUIET) + talking(5.0) + levels(1.0, QUIET)
        assertEquals(emptyList<Pair<Int, Int>>(), run(early))
        val cuts = run(talking(4.0) + levels(1.0, QUIET))
        assertEquals(1, cuts.size)
        assertTrue(cuts[0].second >= 15 * SAMPLE_RATE)
    }

    @Test
    fun pausesDoNotCutWhenTurnedOff() {
        assertEquals(emptyList<Pair<Int, Int>>(), run(talking(20.0) + levels(5.0, QUIET), atPauses = false))
    }

    @Test
    fun forcedCutLandsOnTheQuietFrame() {
        val levels = talking(45.0, dip = 0.05f).toMutableList()
        val quietAt = levels.size - 40
        levels[quietAt] = QUIET
        val cuts = run(levels)
        assertEquals(listOf(levels.size to quietAt * FRAME), cuts)
        // The quiet frame starts the next piece.
        val rest = buffer.take(0, all = true)
        assertEquals((levels.size - quietAt) * FRAME, rest.size)
        assertEquals(QUIET, rest[0], 0f)
    }

    @Test
    fun aWordStartingAsTheMinimumIsReachedStaysWhole() {
        feed(3.0, SPEECH)
        feed(11.95, QUIET)
        assertFalse(buffer.shouldCut(true))
        buffer.add(frame(SPEECH)) // first 50 ms of the next word, at exactly 15 s
        assertFalse("cut inside the word", buffer.shouldCut(true))
        buffer.add(frame(SPEECH))
        assertFalse(buffer.shouldCut(true))
        assertEquals(15 * SAMPLE_RATE + FRAME, buffer.take(0, all = true).size)
    }

    @Test
    fun aWordStartingAtTheMaximumGoesToTheNextPiece() {
        feed(3.0, SPEECH)
        feed(41.95, QUIET)
        val cuts = run(levels(0.05, SPEECH), atPauses = false)
        assertEquals(1, cuts.size)
        val rest = buffer.take(0, all = true)
        assertEquals(SPEECH, rest.last(), 0f)
    }

    @Test
    fun quietSpeakerIsHeardAndCanPause() {
        val cuts = run(talking(16.0, level = 0.008f) + levels(1.0, QUIET))
        assertTrue(buffer.hasSound)
        assertTrue(buffer.heardSpeech)
        assertEquals(1, cuts.size)
    }

    @Test
    fun constantFanNoiseIsNotSpeech() {
        val cuts = run(levels(30.0, 0.01f))
        assertTrue(buffer.hasSound)
        assertFalse(buffer.heardSpeech)
        assertEquals(30 * SAMPLE_RATE, buffer.quietSamples)
        assertEquals(emptyList<Pair<Int, Int>>(), cuts)
    }

    @Test
    fun speechIsHeardOverFanNoise() {
        val cuts = run(levels(1.0, 0.01f) + talking(16.0, dip = 0.01f) + levels(1.0, 0.01f))
        assertTrue(buffer.heardSpeech)
        assertEquals(1, cuts.size)
    }

    @Test
    fun aSingleShortWordIsKept() {
        feed(0.5, QUIET)
        feed(0.2, SPEECH)
        feed(0.3, QUIET)
        assertTrue(buffer.hasSound)
        assertTrue(buffer.heardSpeech)
        assertEquals(SAMPLE_RATE, buffer.take(PADDING_MS, all = true).size - PADDING)
    }

    @Test
    fun aClickIsNotSpeech() {
        feed(0.5, QUIET)
        buffer.add(frame(SPEECH))
        feed(0.5, QUIET)
        assertTrue(buffer.hasSound)
        assertFalse(buffer.heardSpeech)
    }

    @Test
    fun silenceIsNeitherSoundNorSpeech() {
        val cuts = run(levels(30.0, 0f))
        assertFalse(buffer.hasSound)
        assertFalse(buffer.heardSpeech)
        assertEquals(emptyList<Pair<Int, Int>>(), cuts)
        assertEquals(30 * SAMPLE_RATE, buffer.totalSamples)
    }

    @Test
    fun takingFromAnEmptyBufferGivesOnlyPadding() {
        assertEquals(PADDING, buffer.take(PADDING_MS, all = true).size)
    }
}
