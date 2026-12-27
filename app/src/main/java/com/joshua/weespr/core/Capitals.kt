package com.joshua.weespr.core

/** Removes the model's punctuation (strict mode) and sets capitals to suit what is left. */
internal object Capitals {
    /**
     * Words that are safe to lower-case once the model's full stop before them has gone.
     * Anything else may be a name ("May", "Will", "Mark" are left out on purpose).
     */
    val functionWords = setOf(
        "a", "an", "the", "and", "but", "so", "or", "then", "she", "he", "it", "we", "they", "you",
        "let", "let's", "this", "that", "these", "those", "there", "here", "if", "when", "because",
        "also", "however", "please", "in", "on", "at", "to", "for", "with", "from", "as", "after",
        "before", "my", "our", "your", "his", "her", "their", "its", "what", "how", "why", "where",
        "who", "is", "are", "was", "were", "can", "could", "would", "should", "do", "does", "did",
        "yes", "no", "not", "just", "now", "we're", "we'll", "it's", "that's", "there's", "don't",
        "thanks", "thank", "maybe", "okay", "ok", "well", "actually",
    )

    /** True for a word whose capital can safely go when it turns out not to start a sentence. */
    fun canLower(word: String) = word.lowercase().replace('\u2019', '\'') in functionWords && !shouts(word)

    fun apply(tokens: List<Token>, strict: Boolean, capitaliseFirst: Boolean, removedFirst: Boolean): List<Token> {
        val out = mutableListOf<Token>()
        var sentenceStart = false // after a spoken . ? ! or a line break
        var lower = false // after removed model punctuation or a spoken comma
        var first = true
        for (t in tokens) {
            if (t.symbol) {
                if (t.core.any { it == '\n' } || t.core.lastOrNull()?.let { it in SENTENCE_END } == true) sentenceStart = true
                else if (t.core.lastOrNull()?.let { it in ",;:" } == true) lower = true
                out += t
                continue
            }
            var token = if (strict) t.withoutPunct() else t
            val capital = sentenceStart || (first && (capitaliseFirst || removedFirst))
            if (capital) token = token.copy(core = capitalise(token.core))
            else if (lower && !first && token.key in functionWords && !shouts(token.core)) {
                token = token.copy(core = token.core.replaceFirstChar { it.lowercase() })
            }
            if (token.core.isNotEmpty() || token.lead.isNotEmpty() || token.trail.isNotEmpty()) out += token
            sentenceStart = false
            lower = strict && t.punct.isNotEmpty()
            first = false
        }
        return out
    }

    /** "IT" and "US" are acronyms; "A" is not. */
    private fun shouts(word: String) = word.length > 1 && word.all { !it.isLowerCase() }

    private fun capitalise(word: String): String {
        val plain = word.firstOrNull()?.isLowerCase() == true &&
            word.drop(1).none { it.isUpperCase() } && // iPhone
            '@' !in word && "://" !in word && !word.startsWith("www.") && !Regex(".+\\.[a-z]{2,}(/.*)?").matches(word)
        return if (plain) word.replaceFirstChar { it.uppercase() } else word
    }
}
