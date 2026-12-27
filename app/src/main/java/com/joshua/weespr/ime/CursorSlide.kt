package com.joshua.weespr.ime

import java.text.BreakIterator
import kotlin.math.abs

/**
 * Turns a finger sliding on the space bar into cursor steps. A step along one axis forgets the drift
 * along the other, so a thumb's natural arc never changes line by accident. No Android imports: unit tested.
 */
class CursorSlide(private val stepX: Float, private val stepY: Float, private var x: Float, private var y: Float) {
    /** Steps right (negative: left) and down (negative: up). At most one of them is not zero. */
    data class Steps(val right: Int, val down: Int)

    fun moveTo(newX: Float, newY: Float): Steps? {
        val dx = newX - x
        val dy = newY - y
        // Changing line is the bigger jump, so it needs a clearly vertical movement; anything else is sideways.
        val vertical = abs(dy) > abs(dx) * 1.5f
        if (!vertical && abs(dx) >= stepX) {
            val steps = (dx / stepX).toInt()
            x += steps * stepX
            y = newY
            return Steps(steps, 0)
        }
        if (vertical && abs(dy) >= stepY) {
            val steps = (dy / stepY).toInt()
            y += steps * stepY
            x = newX
            return Steps(0, steps)
        }
        return null
    }

    companion object {
        /** Where [steps] whole characters from [at] in [text] is, stopping at the ends. */
        fun offset(text: String, at: Int, steps: Int): Int {
            val characters = BreakIterator.getCharacterInstance().apply { setText(text) }
            var position = at.coerceIn(0, text.length)
            repeat(abs(steps)) {
                val next = if (steps > 0) characters.following(position.coerceAtMost(text.length))
                    .takeIf { position < text.length }
                else characters.preceding(position).takeIf { position > 0 }
                if (next == null || next == BreakIterator.DONE) return position
                position = next
            }
            return position
        }
    }
}
