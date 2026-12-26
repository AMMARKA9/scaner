package com.example.processing

import java.text.Bidi

/**
 * PDF text is stored in the order it is drawn, while readers rebuild the logical order
 * when searching. Right-to-left runs must therefore be written reversed.
 */
object BidiText {
    fun toVisualOrder(line: String): String {
        val bidi = Bidi(line, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
        if (bidi.isLeftToRight) return line
        val count = bidi.runCount
        val levels = ByteArray(count) { bidi.getRunLevel(it).toByte() }
        val runs = Array<Any>(count) { index ->
            val text = line.substring(bidi.getRunStart(index), bidi.getRunLimit(index))
            if (bidi.getRunLevel(index) % 2 == 1) text.reversed() else text
        }
        Bidi.reorderVisually(levels, 0, runs, 0, count)
        return runs.joinToString("")
    }
}
