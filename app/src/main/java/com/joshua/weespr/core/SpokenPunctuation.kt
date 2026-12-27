package com.joshua.weespr.core

/** Swaps spoken phrases for their symbols. */
internal object SpokenPunctuation {
    fun apply(tokens: List<Token>, rules: List<SpokenRule>): List<Token> {
        val active = rules.filter { it.enabled }
            .map { words(it.phrase) to it }
            .filter { it.first.isNotEmpty() }
            .sortedByDescending { it.second.phrase.length }
        fun matchAt(i: Int) = active.firstOrNull { matchPhrase(tokens, i, it.first) }

        val out = mutableListOf<Token>()
        var i = 0
        while (i < tokens.size) {
            val match = matchAt(i)
            if (match == null) {
                out += tokens[i++]
                continue
            }
            val (phrase, rule) = match
            val end = i + phrase.size
            // "tomorrow? Question mark"
            val prev = out.lastOrNull()
            if (prev != null && !prev.symbol && replacesPunct(rule.output)) {
                out[out.lastIndex] = prev.withoutPunct()
            }
            out += Token(rule.output, symbol = true)
            i = end
        }
        return out
    }
}
