package com.joshua.weespr.ime

/**
 * Types pieces of text in order, waiting for each to appear before sending the next.
 * Samsung Notes treats a longer piece as a paste: it appears later than whatever is sent straight
 * after it, and any other paste is dropped until it has finished. No Android imports: unit tested.
 */
internal class PieceWriter(
    /** The text before the cursor, or null if the field will not say. */
    private val read: () -> String?,
    private val send: (String) -> Unit,
    private val pause: suspend (Long) -> Unit,
    /** False once the text must go no further, for example because the field changed. */
    private val active: () -> Boolean,
) {
    /** Pieces that appeared only after a wait, and pieces never seen to appear. */
    var late = 0
        private set
    var unseen = 0
        private set

    /** Returns false if stopped part way. If [more] will follow, the last piece is waited for as well. */
    suspend fun write(pieces: List<String>, more: () -> Boolean = { false }): Boolean {
        pieces.forEachIndexed { i, piece ->
            if (!active()) return false
            val before = read()
            send(piece)
            if (i < pieces.lastIndex || more()) settle(before)
        }
        return true
    }

    private suspend fun settle(before: String?) {
        if (before != null && read() != before) return
        // A field that never reports its text is given a fixed gap, not the full wait every time.
        if (before == null || unseen > 0) {
            unseen++
            return pause(BLIND_GAP_MS)
        }
        var waited = 0L
        while (waited < MAX_WAIT_MS && active()) {
            pause(POLL_MS)
            waited += POLL_MS
            if (read() != before) {
                late++
                // The text shows slightly before the paste is over (about 40 ms on the S24 Ultra).
                return pause(AFTER_LATE_MS)
            }
        }
        unseen++
    }

    companion object {
        const val POLL_MS = 20L
        const val MAX_WAIT_MS = 2000L
        const val AFTER_LATE_MS = 250L
        const val BLIND_GAP_MS = 300L

        /** Line breaks go in one at a time, as if typed: some fields drop them inside longer text. */
        fun split(text: String): List<String> = text.split('\n')
            .flatMapIndexed { i, line -> if (i > 0) listOf("\n", line) else listOf(line) }
            .filter { it.isNotEmpty() }
    }
}
