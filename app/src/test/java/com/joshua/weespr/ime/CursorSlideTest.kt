package com.joshua.weespr.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.sin

class CursorSlideTest {
    private fun total(points: List<Pair<Float, Float>>): Pair<Int, Int> {
        val slide = CursorSlide(9f, 30f, 0f, 0f)
        val steps = points.mapNotNull { slide.moveTo(it.first, it.second) }
        return steps.sumOf { it.right } to steps.sumOf { it.down }
    }

    @Test fun sidewaysWithAThumbArcStaysOnTheLine() {
        // 180 across while drifting 60 up and down again.
        val points = (1..90).map { it * 2f to -60f * sin(it / 90f * Math.PI.toFloat()) }
        assertEquals(20 to 0, total(points))
    }

    @Test fun upWithSidewaysDriftOnlyChangesLine() =
        assertEquals(0 to -3, total((1..46).map { it * 0.7f to it * -2f }))

    @Test fun aRestingFingerDoesNothing() {
        val slide = CursorSlide(9f, 30f, 0f, 0f)
        repeat(200) { assertNull(slide.moveTo(if (it % 2 == 0) 4f else -4f, if (it % 3 == 0) 8f else -8f)) }
    }

    @Test fun slidingBackReturnsToTheStart() =
        assertEquals(0, total((1..45).map { it * 2f to 0f } + (44 downTo 0).map { it * 2f to 0f }).first)

    @Test fun fastSlideLosesNoSteps() = assertEquals(11 to 0, total(listOf(50f to 3f, 99f to 5f)))

    @Test fun offsetsStepOverWholeCharactersAndStopAtTheEnds() {
        val text = "a\uD83D\uDE00b\nc"
        assertEquals(3, CursorSlide.offset(text, 1, 1))
        assertEquals(1, CursorSlide.offset(text, 3, -1))
        assertEquals(5, CursorSlide.offset(text, 3, 2))
        assertEquals(6, CursorSlide.offset(text, 0, 50))
        assertEquals(0, CursorSlide.offset(text, 6, -50))
        assertEquals(0, CursorSlide.offset("", 0, 1))
    }
}
