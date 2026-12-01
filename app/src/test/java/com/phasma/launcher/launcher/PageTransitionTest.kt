package com.phasma.launcher.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

/** T-16: layer values of each page transition, from the page offset. */
class PageTransitionTest {

    private val eps = 1e-5f

    @Test
    fun `slide leaves the pager alone at any offset`() {
        listOf(-1f, -0.4f, 0f, 0.7f, 1f).forEach {
            assertEquals(PageLayerTransform.IDENTITY, PageTransition.SLIDE.transform(it))
        }
    }

    @Test
    fun `fade keeps the page in place and cross-fades`() {
        val leaving = PageTransition.FADE.transform(0.3f) // current page, dragged 30 % forward
        assertEquals(0.7f, leaving.alpha, eps)
        assertEquals(1f, leaving.scale, eps)
        assertEquals(0.3f, leaving.translationXFraction, eps) // cancels the pager's -0.3 width slide

        val coming = PageTransition.FADE.transform(-0.7f) // next page
        assertEquals(0.3f, coming.alpha, eps)
        assertEquals(-0.7f, coming.translationXFraction, eps)
        assertEquals(1f, leaving.alpha + coming.alpha, eps)
    }

    @Test
    fun `fade cancels the pager slide in both layout directions`() {
        val width = 1000f
        // LTR: the next page (offset -0.7) is laid out at +0.7 width, so it moves back by -0.7 width.
        assertEquals(-700f, PageTransition.FADE.transform(-0.7f).translationXPx(width, isRtl = false), eps)
        // RTL: the pager mirrors placement (next page at -0.7 width), the compensation must flip too.
        assertEquals(700f, PageTransition.FADE.transform(-0.7f).translationXPx(width, isRtl = true), eps)
        assertEquals(-300f, PageTransition.FADE.transform(0.3f).translationXPx(width, isRtl = true), eps)
    }

    @Test
    fun `depth shrinks and dims slightly away from the centre`() {
        assertEquals(PageLayerTransform(1f, 1f, 0f), PageTransition.DEPTH.transform(0f))
        val half = PageTransition.DEPTH.transform(-0.5f)
        assertEquals(1f - PageTransition.DEPTH_SHRINK / 2, half.scale, eps)
        assertEquals(1f - PageTransition.DEPTH_FADE / 2, half.alpha, eps)
        assertEquals(0f, half.translationXFraction, eps)
    }

    @Test
    fun `offsets beyond one page are clamped`() {
        assertEquals(PageTransition.DEPTH.transform(1f), PageTransition.DEPTH.transform(2.5f))
        assertEquals(0f, PageTransition.FADE.transform(-3f).alpha, eps)
    }

    @Test
    fun `stored name round trip, unknown falls back to slide`() {
        PageTransition.entries.forEach { assertEquals(it, PageTransition.fromStored(it.name)) }
        assertEquals(PageTransition.SLIDE, PageTransition.fromStored(null))
        assertEquals(PageTransition.SLIDE, PageTransition.fromStored("ZOOM"))
    }

    @Test
    fun `labels shown in the menu`() {
        assertEquals(listOf("Glissement", "Fondu", "Profondeur"), PageTransition.entries.map { it.label })
    }
}
