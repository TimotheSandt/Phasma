package com.phasma.launcher.widgets.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FieldReorderTest {

    private val heights = listOf(100, 100, 100)
    private val spacing = 8f

    @Test
    fun `a slow drag down does not swap back on the next pointer event`() {
        var index = 0
        var offset = 0f
        // Finger going down 1 px at a time over 80 px: one move down, never back.
        val moves = mutableListOf<Int>()
        repeat(80) {
            offset += 1f
            FieldReorder.step(offset, index, heights, spacing)?.let { move ->
                moves += move.to
                index = move.to
                offset = move.offset
            }
        }
        assertEquals(listOf(1), moves)
    }

    @Test
    fun `a slow drag up does not swap back either`() {
        var index = 2
        var offset = 0f
        val moves = mutableListOf<Int>()
        repeat(80) {
            offset -= 1f
            FieldReorder.step(offset, index, heights, spacing)?.let { move ->
                moves += move.to
                index = move.to
                offset = move.offset
            }
        }
        assertEquals(listOf(1), moves)
    }

    @Test
    fun `the field keeps under the finger after a move`() {
        val move = FieldReorder.step(60f, 0, heights, spacing)!!
        assertEquals(1, move.to)
        assertEquals(60f - 108f, move.offset)
        assertNull(FieldReorder.step(move.offset + 1f, 1, heights, spacing))
        assertNull(FieldReorder.step(10f, 2, heights, spacing))
    }
}
