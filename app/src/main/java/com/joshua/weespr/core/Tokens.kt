package com.joshua.weespr.core

/**
 * A word as the model wrote it (lead punctuation, core, trailing punctuation), or a symbol
 * produced by a spoken rule or a line break.
 */
internal data class Token(
    val core: String,
    val lead: String = "",
    val trail: String = "",
    val symbol: Boolean = false,
) {
    val key: String get() = core.lowercase().replace('\u2019', '\'')
    val punct: String get() = trail.filter { it in SENTENCE_PUNCT }
    val endsSentence: Boolean get() = punct.any { it in SENTENCE_END }
    fun withoutPunct() = copy(trail = trail.filterNot { it in SENTENCE_PUNCT })
}

internal const val SENTENCE_PUNCT = ".,?!:;\u2026"
/** Punctuation the user asked for replaces what the model put there itself. */
internal fun replacesPunct(symbol: String) =
    symbol.firstOrNull()?.let { it in SENTENCE_PUNCT || it == '/' || it == '-' } == true

internal const val SENTENCE_END = ".?!\u2026"

private const val LEAD = "([{\"\u201C"
private const val CLOSERS = ")]}\"\u201D"
private val DOTTED = Regex("(?:[A-Za-z]\\.)+[A-Za-z]")
private val TITLES = setOf("mr", "mrs", "ms", "mdm", "dr", "prof", "etc", "vs")

internal object Tokenizer {
    fun tokenise(raw: String): List<Token> {
        // The model sometimes writes "was$5". "US$5" and "S$5" stay together.
        val spaced = raw.replace(Regex("(?<=[a-z]{2})\\$(?=\\d)"), " \\$")
        val out = mutableListOf<Token>()
        spaced.split('\n').forEachIndexed { i, line ->
            if (i > 0) out += Token("\n", symbol = true)
            line.split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { add(out, it) }
        }
        return out
    }

    private fun add(out: MutableList<Token>, chunk: String) {
        TappedSymbol.decode(chunk)?.let { symbol ->
            val last = out.lastOrNull()
            if (last != null && !last.symbol && replacesPunct(symbol)) out[out.lastIndex] = last.withoutPunct()
            out += Token(symbol, symbol = true)
            return
        }
        if (chunk.all { it in SENTENCE_PUNCT }) {
            // Loose punctuation belongs to the word before it.
            val last = out.lastOrNull()
            if (last != null && !last.symbol) out[out.lastIndex] = last.copy(trail = last.trail + chunk)
            else out += Token("", trail = chunk)
            return
        }
        if (chunk.none { it.isLetterOrDigit() }) {
            // A loose "%" clings to the word before, so its own punctuation is kept apart.
            out += if (chunk.startsWith("%")) Token("%", trail = chunk.drop(1)) else Token(chunk)
            return
        }
        var start = 0
        while (start < chunk.length && chunk[start] in LEAD) start++
        var end = chunk.length
        while (end > start && (chunk[end - 1] in SENTENCE_PUNCT || chunk[end - 1] in CLOSERS)) end--
        var core = chunk.substring(start, end)
        var trail = chunk.substring(end)
        if (trail.startsWith(".") && (DOTTED.matches(core) || core.lowercase() in TITLES)) {
            core += "."
            trail = trail.substring(1)
        }
        out += Token(core, chunk.substring(0, start), trail)
    }
}

/** True if the words of [phrase] start at [at]. Plain string comparison, so any characters are safe. */
internal fun matchPhrase(tokens: List<Token>, at: Int, phrase: List<String>): Boolean {
    if (phrase.isEmpty() || at + phrase.size > tokens.size) return false
    return phrase.indices.all { k ->
        val t = tokens[at + k]
        val last = k == phrase.lastIndex
        !t.symbol &&
            (t.lead + t.key + t.trail == phrase[k] || (t.key == phrase[k] && (last || t.trail.isEmpty())))
    }
}

internal fun words(phrase: String) =
    phrase.lowercase().replace('\u2019', '\'').trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
