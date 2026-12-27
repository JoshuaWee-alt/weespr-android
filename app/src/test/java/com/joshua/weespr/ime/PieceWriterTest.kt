package com.joshua.weespr.ime

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PieceWriterTest {
    /** Behaves as Samsung Notes did in the phone log of 27 Dec 2026. */
    private class Notes(val reports: Boolean = true) {
        var now = 0L
        var text = ""
        private var pasted: String? = null
        private var appearsAt = 0L
        private var pasteEndsAt = 0L

        fun advance(ms: Long) {
            now += ms
            pasted?.takeIf { now >= appearsAt }?.let { text += it; pasted = null }
        }

        fun send(piece: String) {
            advance(5)
            if (piece.length < 20) text += piece
            else if (now >= pasteEndsAt) {
                pasted = piece
                appearsAt = now + 125
                pasteEndsAt = now + 170
            }
        }

        fun writer(active: () -> Boolean = { true }) =
            PieceWriter({ if (reports) text.takeLast(200) else null }, ::send, { advance(it) }, active)
    }

    private val first = "This is the first paragraph, long enough to be pasted."
    private val second = "And this is the second paragraph, which used to be lost."
    private val third = "Finally a third paragraph, which was lost as well."

    @Test fun `without waiting, the fake loses text as the phone did`() {
        val notes = Notes()
        PieceWriter.split("$first\n\n$second").forEach(notes::send)
        notes.advance(1000)
        assertEquals("\n\n$first", notes.text)
    }

    @Test fun `long paragraphs and double line breaks arrive in order`() = runBlocking {
        val notes = Notes()
        val all = "$first\n\n$second\n\n$third"
        notes.writer().write(PieceWriter.split(all)) { true }
        assertEquals(all, notes.text)
    }

    @Test fun `a single line break and a leading one`() = runBlocking {
        val notes = Notes()
        notes.writer().write(PieceWriter.split("\n$first\n$second")) { true }
        assertEquals("\n$first\n$second", notes.text)
    }

    @Test fun `short pieces do not wait`() = runBlocking {
        val notes = Notes()
        notes.writer().write(PieceWriter.split("one\n\ntwo")) { true }
        assertEquals("one\n\ntwo", notes.text)
        assertEquals(20L, notes.now)
    }

    @Test fun `a field that hides its text still gets everything`() = runBlocking {
        val notes = Notes(reports = false)
        notes.writer().write(PieceWriter.split("$first\n\n$second")) { true }
        assertEquals("$first\n\n$second", notes.text)
    }

    @Test fun `a field that never changes does not hang`() = runBlocking {
        var waited = 0L
        val sent = mutableListOf<String>()
        PieceWriter({ "" }, { sent += it }, { waited += it }, { true }).write(listOf("a", "\n", "b", "c"))
        assertEquals(listOf("a", "\n", "b", "c"), sent)
        assertEquals(PieceWriter.MAX_WAIT_MS + 2 * PieceWriter.BLIND_GAP_MS, waited)
    }

    @Test fun `stops when the field changes`() = runBlocking {
        val notes = Notes()
        assertFalse(notes.writer { notes.now < 50 }.write(PieceWriter.split("$first\n$second")))
        notes.advance(1000)
        assertEquals(first, notes.text)
    }
}
