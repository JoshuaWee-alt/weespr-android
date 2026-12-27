package com.joshua.weespr.engine

import com.joshua.weespr.core.TappedSymbol
import org.junit.Assert.assertEquals
import org.junit.Test

class TapPlacerTest {
    /** Real output of the large model. */
    private val shop = Heard(
        "I went to the shop, and then I came home.",
        listOf(" I", " w", "ent", " to", " the", " sh", "op", ",", " and", " the", "n", " I", " c", "ame", " h", "ome", "."),
        listOf(0.56f, 0.64f, 0.64f, 0.72f, 0.88f, 0.96f, 0.96f, 1.52f, 1.6f, 1.68f, 1.76f, 1.92f, 2.08f, 2.08f, 2.32f, 2.32f, 2.72f),
    )

    private fun place(pieces: List<Heard>, vararg taps: Pair<Float, String>) =
        TapPlacer.place(pieces, taps.map { Tap(it.first, it.second) })
            .split(" ").joinToString(" ") { TappedSymbol.decode(it)?.let { s -> "<$s>" } ?: it }

    @Test fun lateOrEarlyPressStillFindsThePause() {
        for (at in listOf(0.6f, 0.8f, 1.0f, 1.2f, 1.4f, 1.5f))
            assertEquals("at $at", "I went to the shop, <,> and then I came home.", place(listOf(shop), at to ","))
    }

    @Test fun startAndEnd() {
        assertEquals("<(> I went to the shop, and then I came home.", place(listOf(shop), 0.1f to "("))
        assertEquals("I went to the shop, and then I came home. <.>", place(listOf(shop), 3.5f to "."))
    }

    @Test fun pressAfterTheLastWordIsNotPulledBackToAPause() {
        val no = Heard("hello no", listOf(" hello", " no"), listOf(0.8f, 1.5f))
        assertEquals("hello no <?>", place(listOf(no), 1.85f to "?"))
        assertEquals("hello <,> no", place(listOf(no), 1.2f to ","))
    }

    @Test fun orderIsKept() =
        assertEquals("I went to the shop, <.> <\n> and then I came home. <.>",
            place(listOf(shop), 1.0f to ".", 1.3f to "\n", 3f to ".").replace("\u0000", ""))

    @Test fun laterPiecesUseTheirOwnStart() {
        val second = Heard("Bye now.", listOf(" B", "ye", " now", "."), listOf(0.5f, 0.5f, 1.5f, 1.9f), startSec = 20f)
        assertEquals("I went to the shop, and then I came home. Bye <,> now.", place(listOf(shop, second), 21.3f to ","))
        assertEquals("I went to the shop, and then I came home. <.> Bye now.", place(listOf(shop, second), 10f to "."))
    }

    @Test fun aPieceAfterAPauseDoesNotStartASentence() {
        fun one(text: String) = Heard(text, listOf(" $text"), listOf(0.5f))
        val pieces = listOf(one("required"), one("Are"), one("Sarah."), one("The"), one("IT")).continued()
        assertEquals(listOf("required", "are", "Sarah.", "The", "IT"), pieces.map { it.text })
        assertEquals("required are <,> Sarah. The IT",
            place(pieces.mapIndexed { i, p -> Heard(p.text, p.tokens, p.times, i * 2f) }, 3.2f to ","))
    }

    @Test fun neverLosesWords() {
        assertEquals("one two <,>", place(listOf(Heard("one two", listOf(" one"), listOf(0.2f, 0.4f))), 2f to ","))
        assertEquals("<,>", place(listOf(Heard("", emptyList(), emptyList())), 1f to ","))
        assertEquals("<,>", place(emptyList(), 1f to ","))
    }
}
