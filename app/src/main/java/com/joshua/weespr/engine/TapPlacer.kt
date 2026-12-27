package com.joshua.weespr.engine

import com.joshua.weespr.core.Capitals
import com.joshua.weespr.core.TappedSymbol
import kotlin.math.max

/** What the model heard in one piece of audio. [tokens] are word pieces; [times] are seconds from [startSec]. */
internal class Heard(
    val text: String,
    val tokens: List<String>,
    val times: List<Float>,
    val startSec: Float = 0f,
    val failed: Boolean = false,
)

/** The model starts every piece like a sentence. Undoes that where the piece before did not end one. */
internal fun List<Heard>.continued(): List<Heard> {
    var open = false
    return map { piece ->
        val text = piece.text.trim()
        if (text.isEmpty()) return@map piece
        val first = text.takeWhile { it.isLetter() || it == '\'' || it == '\u2019' }
        val lower = open && Capitals.canLower(first)
        open = text.last() !in ".?!"
        if (!lower) return@map piece
        val at = piece.tokens.indexOfFirst { token -> token.any { it.isLetter() } }
        Heard(
            text.replaceFirstChar { it.lowercase() },
            piece.tokens.mapIndexed { i, t -> if (i == at) t.lowercase() else t },
            piece.times, piece.startSec, piece.failed,
        )
    }
}

/** A symbol key pressed [atSec] into the recording. */
internal data class Tap(val atSec: Float, val symbol: String)

/** Puts tapped symbols between the words they were pressed between. Pure Kotlin: unit tested. */
internal object TapPlacer {
    /**
     * The model reports a word about 0.35 s after it was really said, and people press a little late.
     * Measured against the silences in real recordings, together with the weight below.
     */
    private const val MODEL_LAG_SEC = 0.25f
    /** A word's last piece is reported near its start, so the word itself runs on a little. */
    private const val WORD_TAIL_SEC = 0.1f
    /** A pause is a likelier place than a gap inside a phrase. */
    private const val PAUSE_WEIGHT = 0.9f
    private const val LONGEST_PAUSE_SEC = 0.6f

    private class Word(var text: String, val start: Float, var end: Float)

    fun place(pieces: List<Heard>, taps: List<Tap>): String {
        val words = pieces.flatMap(::words)
        val slots = List(words.size + 1) { mutableListOf<String>() }
        var from = 0 // symbols keep the order they were pressed in
        for (tap in taps.sortedBy { it.atSec }) {
            from = (from..words.size).minBy { cost(words, it, tap.atSec + MODEL_LAG_SEC) }
            slots[from] += TappedSymbol.encode(tap.symbol)
        }
        return slots.flatMapIndexed { i, symbols -> symbols + listOfNotNull(words.getOrNull(i)?.text) }.joinToString(" ")
    }

    /** How badly the gap before word [i] fits a press at [at]. */
    private fun cost(words: List<Word>, i: Int, at: Float): Float {
        val opens = if (i == 0) Float.NEGATIVE_INFINITY else words[i - 1].end + WORD_TAIL_SEC
        val closes = if (i == words.size) Float.POSITIVE_INFINITY else max(words[i].start, opens)
        val distance = max(0f, max(opens - at, at - closes))
        val pause = when {
            words.isEmpty() -> 0f
            // Before the first word and after the last count as long pauses, once the press is really there.
            i == 0 -> if (at <= closes) LONGEST_PAUSE_SEC else 0f
            i == words.size -> if (at >= opens) LONGEST_PAUSE_SEC else 0f
            else -> (closes - words[i - 1].end).coerceIn(0f, LONGEST_PAUSE_SEC)
        }
        return distance - pause * PAUSE_WEIGHT
    }

    private fun words(piece: Heard): List<Word> {
        val whole = piece.text.trim()
        if (whole.isEmpty()) return emptyList()
        val out = mutableListOf<Word>()
        piece.tokens.zip(piece.times).forEach { (token, time) ->
            val at = piece.startSec + time
            val text = token.trimStart(' ', '\u2581')
            val last = out.lastOrNull()
            if (last == null || text.length < token.length) out += Word(text, at, at)
            else {
                last.text += text
                if (text.any { it.isLetterOrDigit() }) last.end = at // a model comma comes after the word
            }
        }
        out.removeAll { it.text.isEmpty() }
        // Never risk the words: if the pieces do not add up to the text, use the text.
        val same = piece.tokens.size == piece.times.size && out.joinToString("") { it.text } == whole.filterNot { it.isWhitespace() }
        return if (same) out else listOf(Word(whole, piece.startSec, piece.startSec + (piece.times.lastOrNull() ?: 0f)))
    }
}
