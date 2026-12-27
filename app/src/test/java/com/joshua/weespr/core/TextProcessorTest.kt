package com.joshua.weespr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TextProcessorTest {
    private val strict = TextOptions()
    private val loose = TextOptions(strictPunctuation = false)

    private fun check(raw: String, expected: String, o: TextOptions = strict) {
        val result = TextProcessor.process(raw, o).text
        assertEquals(raw, expected, result)
    }

    // Raw output of the speech model (synthetic voices).

    @Test fun rawQuestion() {
        check("Are you free tomorrow question mark?", "Are you free tomorrow?")
        check("Are you free tomorrow? Question mark", "Are you free tomorrow?")
        check("Are you free tomorrow? Question mark", "Are you free tomorrow?", loose)
    }

    @Test fun rawGst() = check("GST is 9% comma not 8% full stop.", "GST is 9%, not 8%.")

    @Test fun rawAccountingPeriod() {
        check("The accounting period ends in December full stop.", "The accounting period ends in December.")
        check("The accounting period ends in December period", "The accounting period ends in December period")
        check("The accounting period ends in December period.", "The accounting period ends in December period")
        check(
            "The accounting period ends in December period.",
            "The accounting period ends in December period.",
            loose,
        )
    }

    @Test fun rawDifficultPeriod() = check(
        "It was a difficult period for the company comma but revenue grew full stop.",
        "It was a difficult period for the company, but revenue grew.",
    )

    @Test fun rawNumbers() {
        check("The margin is 1 2.5%", "The margin is 12.5%")
        check("The main point is that costs rose by 3.2%", "The main point is that costs rose by 3.2%")
        check("The main point is that costs rose by 3.2%.", "The main point is that costs rose by 3.2%")
        check("That lunch was\$5 and the taxi was\$12.50.", "That lunch was \$5 and the taxi was \$12.50")
        check("Revenue was\$1,250 in 2026.", "Revenue was \$1,250 in 2026")
    }

    @Test fun rawFillers() {
        check("So, I think we should meet on Monday full stop", "So I think we should meet on Monday.")
        val r = TextProcessor.process("Um so I think we should er meet on Monday full stop", strict)
        assertEquals(ProcessResult("So I think we should meet on Monday.", 2), r)
    }

    @Test fun rawHeSaid() {
        check("He said comma I am not sure exclamation mark.", "He said, I am not sure!")
        // The model misheard "comma"; nothing to repair.
        check("He said comment I am not sure exclamation mark.", "He said comment I am not sure!")
    }

    @Test fun rawSlashNewLine() {
        check("Yes slash no question mark line break please reply by 5pm", "Yes/no?\nPlease reply by 5pm")
        check("Yes slash no question mark line break please reply by 5 p.m.", "Yes/no?\nPlease reply by 5 p.m.")
    }

    @Test fun rawModelSentences() {
        val raw = "I don't know, let me check with Sarah, she might know the answer."
        check(raw, "I don't know let me check with Sarah she might know the answer")
        check(raw, raw, loose)
    }

    @Test fun rawNamePeriod() {
        check(
            "Put a comma after the name period then send it to John period.",
            "Put a, after the name period then send it to John period",
        )
        check(
            "Put a comma after the name period and send it to John period.",
            "Put a, after the name period and send it to John period",
        )
    }

    // Raw output of the smaller model, which spells numbers out. Mishearings stay as words.

    @Test fun smallModelNumbers() {
        check("The margin is one two point five percent.", "The margin is 12.5%")
        check("The main point is that costs rose by three point two percent.", "The main point is that costs rose by 3.2%")
        check(
            "That lunch was five dollars and the taxi was twelve dollars fifty.",
            "That lunch was \$5 and the taxi was \$12.50",
        )
        check(
            "Revenue was one thousand two hundred and fifty dollars in twenty twenty six.",
            "Revenue was \$1,250 in 2026",
        )
    }

    @Test fun smallModelMishearings() {
        check("GST is nine percent common, not eight percent full stop.", "GST is 9% common not 8%.")
        check("GST is nine percent common not eight percent full stop.", "GST is 9% common not 8%.")
        check("The accounting period ends in December full stock.", "The accounting period ends in December full stock")
        check("Um, so I think Ar we should a meet on Monday full stock.", "So I think Ar we should a meet on Monday full stock")
        check("Um, so I think we should earn meet on Monday full stop.", "So I think we should earn meet on Monday.")
        check("He said Common I am not sure exclamation mark.", "He said Common I am not sure!")
        check("He said comment, I am not sure exclamation mark.", "He said comment I am not sure!")
        check("Cut a common off to the name period then send it to John Period.", "Cut a common off to the name period then send it to John Period")
        check("put a comma after the name period then send it to John Period.", "Put a, after the name period then send it to John Period")
    }

    @Test fun smallModelPunctuation() {
        check("It was a difficult period for the company comma, but revenue grew full stop.", "It was a difficult period for the company, but revenue grew.")
        check("Yes, slash no question mark line break please reply by five PM.", "Yes/no?\nPlease reply by five PM")
        check("Yes, slash no question mark line break please reply by five PM.", "Yes/no?\nPlease reply by five PM.", loose)
        check("I don't know, let me check with Sarah. She might know the answer.", "I don't know let me check with Sarah she might know the answer")
    }

    @Test fun years() {
        check("since nineteen ninety nine", "Since 1999")
        check("in twenty twenty-five", "In 2025")
        check("in twenty twenty minutes", "In twenty twenty minutes")
        check("score twenty twenty", "Score twenty twenty")
        check("rose in twenty thirty percent of cases", "Rose in twenty 30% of cases")
    }

    // Real voice.

    @Test fun realVoice() {
        check(
            "GST is 9% comma, not 8% full stop. The accounting period ends in December, full stop. So the margin is 12.5% full stop. Lunch was\$5 and the taxi was\$12.50 full stop. Put a comma after the name full stop, line break then send it to Sarah exclamation mark.",
            "GST is 9%, not 8%. The accounting period ends in December. So the margin is 12.5%. Lunch was \$5 and the taxi was \$12.50. Put a, after the name.\nThen send it to Sarah!",
        )
        check(
            "It was a difficult period for the company comma but revenue grew full stop so the margin is one two point five per cent",
            "It was a difficult period for the company, but revenue grew. So the margin is 12.5%",
        )
        check("Are you free tomorrow? Question mark.", "Are you free tomorrow?")
    }

    // Punctuation.

    @Test fun strictKeepsInWordMarks() = check(
        "Don't email a.b@x.com about the well-known 5:30 p.m. call, see https://x.com/a?b=1. It's 1,250.50.",
        "Don't email a.b@x.com about the well-known 5:30 p.m. call see https://x.com/a?b=1 it's 1,250.50",
    )

    @Test fun capitalsAfterRemovedStops() = check(
        "We met. The CFO left. IT agreed. Sarah stayed. I'm done.",
        "We met the CFO left IT agreed Sarah stayed I'm done",
    )

    @Test fun rulesAlwaysConvert() {
        check("put a comma after the name full stop", "Put a, after the name.")
        check("the slash", "The/")
        check("we will slash costs", "We will/costs")
        check("he has colon cancer", "He has: cancer")
        check("dear team colon line break thanks", "Dear team:\nThanks")
        check("not sure comma but", "Not sure, but")
    }

    @Test fun switchedOffRuleKeepsTheWord() {
        val o = TextOptions(rules = DefaultRules.rules.map { if (it.phrase == "slash") it.copy(enabled = false) else it })
        check("we will slash costs", "We will slash costs", o)
    }

    @Test fun periodIsAlwaysAWord() {
        check("period", "Period")
        check("accounting period", "Accounting period")
        check("the period. Then we left period", "The period then we left period")
    }

    @Test fun symbolsAlone() {
        check("comma", ",")
        check("Full stop.", ".")
        check("line break", "\n")
    }

    @Test fun brackets() = check(
        "cost open bracket net close bracket semicolon well hyphen known new paragraph done",
        "Cost (net); well-known\n\nDone",
    )

    @Test fun userRules() {
        val o = TextOptions(rules = listOf(
            SpokenRule("smiley (face)", ":)"),
            SpokenRule("mark", "M"),
            SpokenRule("Question Mark", "?"),
            SpokenRule("full stop", ".", enabled = false),
        ))
        check("ok smiley (face) really question mark full stop", "Ok :) really? Full stop", o)
    }

    @Test fun switchesOff() {
        val o = TextOptions(
            spokenPunctuation = false, removeFillers = false, numbersAsFigures = false,
            capitaliseFirst = false, strictPunctuation = false,
        )
        check("um, five percent comma ok.", "um, five percent comma ok.", o)
    }

    // Fillers.

    @Test fun fillers() {
        check("Um, uh, the er, total", "The total")
        check("I agree, um.", "I agree.", loose)
        check("she went to the ER today", "She went to the ER today")
        check("the the gap is 5 mm", "The the gap is 5 mm")
        check("um", "")
        check("Um hello", "Hello", TextOptions(capitaliseFirst = false))
    }

    // Numbers.

    @Test fun numberWords() {
        check("five percent", "5%")
        check("five dollars", "\$5")
        check("twelve dollars fifty", "\$12.50")
        check("twelve dollars and fifty cents", "\$12.50")
        check("three point two", "3.2")
        check("one two point five", "12.5")
        check("one thousand two hundred and fifty dollars", "\$1,250")
        check("twenty-five per cent", "25%")
        check("5 percent", "5%")
    }

    @Test fun numbersLeftAlone() {
        for (s in listOf(
            "One of them saw two people", "At one point two of them left", "The main point is two",
            "Twenty-five people", "A hundred percent", "In 2 15.5 hours",
        )) check(s, s)
        check("five twenty percent", "Five 20%")
    }

    @Test fun safeAndStable() {
        check("", "")
        check("   ", "")
        check("hello there", "Hello there")
        for (s in listOf("Yes/no?\nPlease reply", "GST is 9%, not 8%.", "Cost (net) is \$12.50")) check(s, s, loose)
    }

    @Test fun randomInput() {
        // Not rules, fillers or number words, and no two of them make one.
        val plain = listOf(
            "apple", "river", "Sarah", "IT", "I", "don't", "well-known", "the", "a", "to", "at", "in",
            "but", "period", "point", "May",
        )
        val other = DefaultRules.rules.map { it.phrase } + DefaultRules.fillers + listOf(
            "one", "two", "five", "twenty", "hundred", "thousand", "percent", "per cent", "dollars", "cents",
            "and", "5", "2.5%", "\$5", "was\$5", "p.m.", "%", ",", ".", "?", "!", "\n",
        )
        val marks = listOf("", "", "", "", ",", ".", "?", "!", ":", ";")
        val letters = Regex("[a-z']+")
        val plainParts = plain.flatMap { p -> letters.findAll(p.lowercase()).map { it.value }.toList() }.toSet()
        fun kept(text: String) = letters.findAll(text.lowercase()).map { it.value }.filter { it in plainParts }.toList()

        val random = java.util.Random(20261227)
        repeat(5000) { n ->
            val raw = List(random.nextInt(14)) {
                val from = if (random.nextBoolean()) plain else other
                val word = from[random.nextInt(from.size)]
                (if (random.nextInt(5) == 0) word.uppercase() else word) + marks[random.nextInt(marks.size)]
            }.joinToString(" ")
            val o = TextOptions(strictPunctuation = n % 2 == 0, capitaliseFirst = n % 3 != 0)
            val out = TextProcessor.process(raw, o).text
            val context = "seed case $n: <$raw> => <$out>"
            assertFalse(context, Regex(" [,.?!%]").containsMatchIn(out))
            assertFalse(context, "  " in out)
            // "point" may only go where it became a decimal point.
            assertEquals(context, kept(raw).filter { it != "point" }, kept(out).filter { it != "point" })
            if (!Regex("[0-9]\\.[0-9]").containsMatchIn(out)) assertEquals(context, kept(raw), kept(out))
        }
    }

    @Test fun tappedSymbols() {
        fun t(symbol: String) = TappedSymbol.encode(symbol)
        check("I went to the shop, ${t(",")} and then I came home. ${t(".")}", "I went to the shop, and then I came home.")
        check("are you free? ${t("?")} Yes ${t("\n")} thanks", "Are you free? Yes\nThanks")
        check("yes ${t("/")} no", "Yes/no")
        check("it cost ${t("$")} 5 and 9 ${t("%")} tax", "It cost \$5 and 9% tax")
        check("${t(",")}", ",")
        // Works even with spoken punctuation off, and keeps no doubled marks when the model's own are kept.
        check("yes, ${t(",")} but", "Yes, but", TextOptions(spokenPunctuation = false, strictPunctuation = false))
    }

    @Test fun lineBreak() {
        for (said in listOf("Milk line break eggs", "Milk. Line break. Eggs.", "Milk, line break, eggs", "Milk Linebreak eggs"))
            assertEquals(said, "Milk\nEggs", TextProcessor.process(said, TextOptions()).text)
        assertEquals("\n", TextProcessor.process("Line break.", TextOptions()).text)
        assertEquals("A new line of shoes", TextProcessor.process("a new line of shoes", TextOptions()).text)
    }
}
