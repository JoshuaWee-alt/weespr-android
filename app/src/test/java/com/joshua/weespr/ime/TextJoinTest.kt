package com.joshua.weespr.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextJoinTest {
    private fun join(before: String, text: String, space: Boolean = true) = TextJoin.join(before, text, space)

    @Test fun emptyFieldKeepsCapital() = assertEquals("Hello", join("", "Hello"))
    @Test fun newSentenceKeepsCapital() = assertEquals(" Hello", join("Done.", "Hello"))
    @Test fun midSentenceLowersCapital() = assertEquals(" the end", join("this is", "The end"))
    @Test fun noDoubleSpace() = assertEquals("the end", join("this is ", "The end"))
    @Test fun keepsIAndAcronyms() {
        assertEquals(" I think", join("so", "I think"))
        assertEquals(" I'm in", join("so", "I'm in"))
        assertEquals(" GST is due", join("the", "GST is due"))
    }
    @Test fun punctuationAttaches() = assertEquals(", but", join("yes", ", but"))
    @Test fun openingBracket() = assertEquals("the end", join("(", "The end"))
    @Test fun newLineStartsSentence() = assertEquals("Hello", join("yes\n", "Hello"))
    @Test fun spaceCanBeOff() = assertEquals("Hello", join("Done.", "Hello", space = false))
    @Test fun symbolsEatASpace() {
        assertTrue(TextJoin.removesSpaceBefore("yes ", "?"))
        assertFalse(TextJoin.removesSpaceBefore("yes ", "$"))
        assertFalse(TextJoin.removesSpaceBefore("yes", "?"))
    }
}
