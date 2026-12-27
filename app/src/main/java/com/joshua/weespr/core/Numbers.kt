package com.joshua.weespr.core

/** Writes spoken numbers as figures, but only next to a unit or a decimal point, or as a year. */
internal object Numbers {
    private val units = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    ).withIndex().associate { it.value to it.index.toLong() }
    private val tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
        .withIndex().associate { it.value to (it.index + 2) * 10L }
    private val scales = mapOf("thousand" to 1_000L, "million" to 1_000_000L, "billion" to 1_000_000_000L)
    private val digits = Regex("\\d+(?:,\\d{3})*(?:\\.\\d+)?")
    private val singleDigitDecimal = Regex("\\d\\.\\d+%?")

    fun apply(tokens: List<Token>): List<Token> = convert(joinDigits(tokens))

    /** "1 2.5%" is the model's writing of "one two point five percent". */
    private fun joinDigits(tokens: List<Token>): List<Token> {
        val out = mutableListOf<Token>()
        for (t in tokens) {
            var token = t
            if (!t.symbol && singleDigitDecimal.matches(t.core) && t.lead.isEmpty()) {
                while (out.isNotEmpty()) {
                    val p = out.last()
                    if (p.symbol || p.trail.isNotEmpty() || p.core.length != 1 || !p.core[0].isDigit()) break
                    out.removeAt(out.lastIndex)
                    token = token.copy(core = p.core + token.core, lead = p.lead)
                }
            }
            out += token
        }
        return out
    }

    private class Number(val text: String, val end: Int)

    private fun convert(tokens: List<Token>): List<Token> {
        val parts = split(tokens)
        val out = mutableListOf<Token>()
        var i = 0
        while (i < parts.size) {
            val year = readYear(parts, i)
            if (year != null) {
                out += Token(year.text, parts[i].lead, parts[year.end - 1].trail)
                i = year.end
                continue
            }
            val number = read(parts, i)
            if (number == null) {
                out += parts[i++]
                continue
            }
            var end = number.end
            var value = number.text
            val point = readPoint(parts, i, end)
            if (point != null) {
                value = point.text
                end = point.end
            }
            val unit = if (joined(parts, end)) parts[end].key else null
            var text: String? = null
            when {
                unit == "percent" -> { text = "$value%"; end++ }
                unit == "per" && joined(parts, end + 1) && parts[end].trail.isEmpty() &&
                    parts[end + 1].key == "cent" -> { text = "$value%"; end += 2 }
                unit == "dollars" || unit == "dollar" -> {
                    text = "$" + value
                    end++
                    if ('.' !in value) {
                        val cents = readCents(parts, end)
                        if (cents != null) {
                            text += "." + cents.text
                            end = cents.end
                        }
                    }
                }
                point != null -> text = value
            }
            if (text == null) {
                // Not converted: skip the whole number so that its tail is not read on its own.
                while (i < number.end) out += parts[i++]
            } else {
                out += Token(text, parts[i].lead, parts[end - 1].trail)
                i = end
            }
        }
        return rejoin(out)
    }

    // "twenty-five" is read as two words, then put back if it was not converted.
    private const val HYPHEN = "\u0001"

    private fun split(tokens: List<Token>): List<Token> = tokens.flatMap { t ->
        val p = t.key.split('-')
        if (!t.symbol && p.size == 2 && p[0] in tens && p[1] in units) {
            val c = t.core.split('-')
            listOf(Token(c[0], t.lead, HYPHEN), Token(c[1], "", t.trail))
        } else listOf(t)
    }

    private fun rejoin(tokens: List<Token>): List<Token> {
        val out = mutableListOf<Token>()
        for (t in tokens) {
            val p = out.lastOrNull()
            if (p != null && p.trail == HYPHEN) out[out.lastIndex] = Token(p.core + "-" + t.core, p.lead, t.trail)
            else out += t
        }
        return out
    }

    /** True if the token at [at] is a word with nothing between it and the word before. */
    private fun joined(t: List<Token>, at: Int): Boolean {
        if (at <= 0 || at >= t.size) return false
        val a = t[at - 1]
        return !a.symbol && !t[at].symbol && (a.trail.isEmpty() || a.trail == HYPHEN) && t[at].lead.isEmpty()
    }

    private val beforeYear = setOf(
        "in", "since", "during", "until", "year", "fy", "january", "february", "march", "april", "may",
        "june", "july", "august", "september", "october", "november", "december",
    )
    private val notAfterYear = setOf(
        "percent", "per", "dollar", "dollars", "point", "hundred", "thousand", "million", "billion",
        "people", "minutes", "seconds", "hours", "days", "weeks", "months", "years",
    )

    /** "in twenty twenty six": only after a word that introduces a date. */
    private fun readYear(t: List<Token>, at: Int): Number? {
        val century = when (t[at].key) {
            "nineteen" -> 19
            "twenty" -> 20
            else -> return null
        }
        if (!joined(t, at) || t[at - 1].key !in beforeYear || !joined(t, at + 1)) return null
        val rest = read(t, at + 1) ?: return null
        val value = rest.text.toIntOrNull() ?: return null
        if (value !in 10..99 || t[at + 1].core.any { it.isDigit() }) return null
        if (joined(t, rest.end) && t[rest.end].key in notAfterYear) return null
        return Number("$century$value", rest.end)
    }

    /** Longest well-formed number starting at [from]: figures, or number words. */
    private fun read(t: List<Token>, from: Int): Number? {
        val first = t[from]
        if (first.symbol) return null
        if (digits.matches(first.core)) return Number(first.core, from + 1)
        if (first.key !in units && first.key !in tens) return null
        var total = 0L
        var current = 0L
        var last = ""
        var i = from
        while (i == from || joined(t, i)) {
            var k = t[i].key
            var at = i
            if (k == "and" && (last == "hundred" || last == "scale") && joined(t, i + 1)) {
                k = t[i + 1].key
                at = i + 1
                if (k !in units && k !in tens) break
            }
            val open = last == "" || last == "hundred" || last == "scale"
            when {
                k in units && (open || (last == "tens" && units.getValue(k) in 1..9)) -> {
                    current += units.getValue(k)
                    last = "unit"
                }
                k in tens && open -> {
                    current += tens.getValue(k)
                    last = "tens"
                }
                k == "hundred" && current in 1..99 -> {
                    current *= 100
                    last = "hundred"
                }
                k in scales && current > 0 -> {
                    total += current * scales.getValue(k)
                    current = 0
                    last = "scale"
                }
                else -> break
            }
            i = at + 1
        }
        return Number("%,d".format(java.util.Locale.US, total + current), i)
    }

    /** "one two point five": a whole part (possibly said digit by digit), "point", then digits. */
    private fun readPoint(t: List<Token>, from: Int, firstEnd: Int): Number? {
        var whole = read(t, from)!!.text
        var end = firstEnd
        fun digit(at: Int) = units[t[at].key]?.takeIf { it < 10 }
        if (digit(from) != null && end == from + 1) {
            while (joined(t, end) && digit(end) != null) whole += digit(end++)
        }
        if (!joined(t, end) || t[end].key != "point" || !joined(t, end + 1)) return null
        // "at one point two people left"
        if (whole == "1" && from > 0 && t[from - 1].key == "at") return null
        var i = end + 1
        var decimals = ""
        if (t[i].core.all { it.isDigit() } && t[i].core.isNotEmpty()) {
            decimals = t[i++].core
        } else {
            while (i < t.size && (i == end + 1 || joined(t, i)) && digit(i) != null) decimals += digit(i++)
        }
        return if (decimals.isEmpty()) null else Number("$whole.$decimals", i)
    }

    /** The "fifty" (and optional "cents") after "twelve dollars". */
    private fun readCents(t: List<Token>, from: Int): Number? {
        var i = from
        val and = joined(t, i) && t[i].key == "and"
        if (and) i++
        if (!joined(t, i)) return null
        val number = read(t, i) ?: return null
        val value = number.text.toIntOrNull() ?: return null
        val named = joined(t, number.end) && t[number.end].key.let { it == "cents" || it == "cent" }
        if (value > 99 || (!named && (and || value < 10))) return null
        val end = if (named) number.end + 1 else number.end
        // "five dollars twenty times" is not $5.20.
        if (!named && joined(t, end) && t[end].key.endsWith("s")) return null
        return Number(value.toString().padStart(2, '0'), end)
    }
}
