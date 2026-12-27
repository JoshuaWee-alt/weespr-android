package com.joshua.weespr.core

/** Puts the tokens back into one string. */
internal object Spacing {
    fun join(tokens: List<Token>): String {
        val out = StringBuilder()
        var glueNext = true
        var currency = false // a tapped "$" clings to the figure after it
        for (t in tokens) {
            val text = t.lead + t.core + t.trail
            if (text.isEmpty()) continue
            // Only single marks and line breaks cling; a user's ":)" keeps its spaces.
            val glueBefore = t.symbol && (text.first() == '\n' || (text.length == 1 && text[0] in ".,?!%;:)/-"))
            // A loose mark the model wrote on its own.
            val loose = !t.symbol && (t.core.isEmpty() || t.core == "%")
            if (currency && text.first().isDigit()) glueNext = true
            currency = t.symbol && text in listOf("$", "\u00A3", "\u20AC")
            if (!glueNext && !glueBefore && !loose) out.append(' ')
            out.append(text)
            glueNext = t.symbol && (text.last() == '\n' || (text.length == 1 && text[0] in "(/-"))
        }
        return out.toString()
    }
}
