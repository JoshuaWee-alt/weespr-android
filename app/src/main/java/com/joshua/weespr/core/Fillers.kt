package com.joshua.weespr.core

internal object Fillers {
    /** Short forms that are more likely acronyms when written in capitals mid-sentence. */
    private val acronyms = setOf("ER", "UM")

    data class Result(val tokens: List<Token>, val removed: Int, val removedFirst: Boolean)

    fun remove(tokens: List<Token>, fillers: List<String>): Result {
        val phrases = fillers.map(::words).filter { it.isNotEmpty() }.sortedByDescending { it.size }
        val single = phrases.filter { it.size == 1 }.map { it[0] }.toSet()
        val out = mutableListOf<Token>()
        var removed = 0
        var removedFirst = false
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            val prev = out.lastOrNull()
            var length = phrases.firstOrNull { matchPhrase(tokens, i, it) }?.size ?: 0
            // "um-um"
            if (length == 0 && !t.symbol && '-' in t.key && t.key.split('-').all { it in single }) length = 1
            val acronym = t.core in acronyms && prev != null && !prev.symbol && !prev.endsSentence
            val millimetres = t.key == "mm" && prev?.core?.lastOrNull()?.isDigit() == true
            if (length == 0 || acronym || millimetres) {
                out += t
                i++
                continue
            }
            val last = tokens[i + length - 1]
            if (prev == null) removedFirst = t.core.first().isUpperCase()
            if (prev != null && !prev.symbol) {
                // Commas around a filler go with it; a sentence end moves back to the word before.
                val end = last.punct.filter { it in SENTENCE_END }
                var kept = prev.trail.filterNot { it == ',' }
                if (end.isNotEmpty() && !prev.endsSentence) kept += end
                out[out.lastIndex] = prev.copy(trail = kept)
            }
            removed++
            i += length
        }
        return Result(out, removed, removedFirst)
    }
}
