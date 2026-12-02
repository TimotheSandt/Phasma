package com.phasma.launcher.widgets.editor

/** Drag-to-reorder rule of the editor's field list (T-75). Pure logic. */
object FieldReorder {

    /** A move of the dragged field from [from] to [to]; [offset] is its new translation (px). */
    data class Move(val from: Int, val to: Int, val offset: Float)

    /**
     * The dragged field at [index] is drawn [offset] px from its place; [heights] are the heights
     * of the fields (px) and [spacing] the gap between two of them. Returns the move to apply,
     * with the offset that keeps the field under the finger, or null to stay.
     */
    fun step(offset: Float, index: Int, heights: List<Int>, spacing: Float): Move? {
        val next = heights.getOrNull(index + 1)
        val previous = heights.getOrNull(index - 1)
        // Threshold at half of (neighbour + gap): right after a move the offset is just past the
        // opposite threshold's other side, so the next pointer event cannot swap back.
        return when {
            next != null && offset > (next + spacing) / 2f -> Move(index, index + 1, offset - (next + spacing))
            previous != null && offset < -(previous + spacing) / 2f -> Move(index, index - 1, offset + (previous + spacing))
            else -> null
        }
    }
}
