package com.joshua.weespr.core

/** A symbol key pressed while speaking, carried inside the raw text as one word nobody can say. */
object TappedSymbol {
    private const val MARK = '\uE000'
    private const val LINE = '\uE001'
    private const val SPACE = '\uE002'

    fun encode(symbol: String): String = MARK + symbol.replace('\n', LINE).replace(' ', SPACE)

    /** Null if [chunk] is an ordinary word. */
    fun decode(chunk: String): String? =
        if (chunk.firstOrNull() == MARK) chunk.drop(1).replace(LINE, '\n').replace(SPACE, ' ') else null
}
