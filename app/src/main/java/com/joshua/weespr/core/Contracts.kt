package com.joshua.weespr.core

/** One spoken phrase and what it types. An enabled rule always converts, wherever the phrase is said. */
data class SpokenRule(
    val phrase: String,
    val output: String,
    val enabled: Boolean = true,
)

data class TextOptions(
    /** true: only punctuation that was said. false: keep the model's automatic punctuation. */
    val strictPunctuation: Boolean = true,
    val spokenPunctuation: Boolean = true,
    val removeFillers: Boolean = true,
    val fillers: List<String> = DefaultRules.fillers,
    val numbersAsFigures: Boolean = true,
    val capitaliseFirst: Boolean = true,
    val rules: List<SpokenRule> = DefaultRules.rules,
)

data class ProcessResult(val text: String, val fillersRemoved: Int)

object DefaultRules {
    val fillers = listOf("um", "umm", "uh", "uhh", "uhm", "er", "erm", "err", "ah", "hmm", "mm", "mmm")
    val rules = listOf(
        SpokenRule("full stop", "."),
        SpokenRule("comma", ","),
        SpokenRule("question mark", "?"),
        SpokenRule("exclamation mark", "!"),
        SpokenRule("slash", "/"),
        SpokenRule("colon", ":"),
        SpokenRule("semicolon", ";"),
        SpokenRule("hyphen", "-"),
        SpokenRule("open bracket", "("),
        SpokenRule("close bracket", ")"),
        SpokenRule("line break", "\n"),
        SpokenRule("linebreak", "\n"), // how the model sometimes writes it
        SpokenRule("new paragraph", "\n\n"),
    )
}
