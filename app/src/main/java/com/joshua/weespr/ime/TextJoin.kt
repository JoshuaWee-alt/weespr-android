package com.joshua.weespr.ime

/** How dictated text and symbol keys meet what is already in the field. No Android imports: unit tested. */
object TextJoin {
    private const val OPENING = "([{/\u201C\u2018"
    private const val CLOSING = ".,?!:;)]}%/\u201D"
    private const val SENTENCE_END = ".?!\n"
    private const val TIGHT_SYMBOLS = ".,?!%/"

    /** The string to commit, given the text [before] the cursor. */
    fun join(before: CharSequence, text: String, addSpaceBetween: Boolean): String {
        if (text.isEmpty()) return text
        val joined = if (isMidSentence(before)) lowerFirst(text) else text
        val space = addSpaceBetween && before.isNotEmpty() &&
            !before.last().isWhitespace() && before.last() !in OPENING &&
            !text.first().isWhitespace() && text.first() !in CLOSING
        return if (space) " $joined" else joined
    }

    /** True if the space before the cursor should go before [symbol] is typed. */
    fun removesSpaceBefore(before: CharSequence, symbol: String): Boolean =
        symbol.length == 1 && symbol[0] in TIGHT_SYMBOLS && before.endsWith(" ")

    private fun isMidSentence(before: CharSequence): Boolean {
        val last = before.lastOrNull { it == '\n' || !it.isWhitespace() } ?: return false
        return last !in SENTENCE_END
    }

    private fun lowerFirst(text: String): String {
        val start = text.indexOfFirst { it !in OPENING && it != '"' && it != '\'' }
        if (start < 0 || !text[start].isUpperCase()) return text
        val word = text.substring(start).takeWhile { it.isLetter() || it == '\'' || it == '\u2019' }
        val keep = word == "I" || word.startsWith("I'") || word.startsWith("I\u2019") ||
            word.drop(1).any { it.isUpperCase() }
        return if (keep) text else text.substring(0, start) + text[start].lowercaseChar() + text.substring(start + 1)
    }
}
