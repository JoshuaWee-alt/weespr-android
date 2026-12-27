package com.joshua.weespr.core

/** Turns the speech model's raw text into what gets typed. */
object TextProcessor {
    fun process(raw: String, o: TextOptions): ProcessResult {
        var tokens = Tokenizer.tokenise(raw)
        var removed = 0
        var removedFirst = false
        if (o.removeFillers) {
            val result = Fillers.remove(tokens, o.fillers)
            tokens = result.tokens
            removed = result.removed
            removedFirst = result.removedFirst
        }
        if (o.numbersAsFigures) tokens = Numbers.apply(tokens)
        if (o.spokenPunctuation) tokens = SpokenPunctuation.apply(tokens, o.rules)
        tokens = Capitals.apply(tokens, o.strictPunctuation, o.capitaliseFirst, removedFirst)
        return ProcessResult(Spacing.join(tokens), removed)
    }
}
