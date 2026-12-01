package com.phasma.launcher.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phasma.launcher.screenstates.NavigationAxis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Horizontal navigation (T-43 / T-13) on a device (T-66): a pager laid out by [NavigationAxis]
 * with one suspended Screen State on the left and two home pages, and the real [PageIndicator].
 * Swipes go home → page 2 → home → left page; the indicator follows. Any emulator works.
 */
@RunWith(AndroidJUnit4::class)
class NavigationInstrumentedTest {

    @get:Rule
    val compose = createComposeRule()

    private val axis = NavigationAxis(suspendedIds = listOf("f1"), homePageCount = 2)

    private lateinit var pagerState: PagerState
    private lateinit var scope: CoroutineScope

    private fun setContent() {
        compose.setContent {
            scope = rememberCoroutineScope()
            pagerState = rememberPagerState(initialPage = axis.homePagerIndex) { axis.pagerPageCount }
            Column(Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pagerState,
                    key = axis::keyAt,
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag(PAGER),
                ) { page ->
                    Box(Modifier.fillMaxSize()) { Text(axis.keyAt(page)) }
                }
                PageIndicator(
                    pagerState = pagerState,
                    homePageCount = 2,
                    leftPageCount = axis.leftCount,
                    modifier = Modifier.testTag(INDICATOR),
                )
            }
        }
    }

    /** Scrolls the pager to [axisIndex] on the UI thread, then waits for the frame. */
    private fun scrollTo(axisIndex: Int) {
        compose.runOnIdle { scope.launch { pagerState.scrollToPage(axis.pagerIndexOf(axisIndex)) } }
        compose.waitForIdle()
    }

    private fun assertIndicator(description: String) =
        compose.onNodeWithTag(INDICATOR).assertContentDescriptionEquals(description)

    @Test
    fun startsOnHome() {
        setContent()
        compose.onNodeWithText("home:0").assertExists()
        assertIndicator("Page 1 sur 2")
        assertEquals(NavigationAxis.HOME, axis.axisIndexOf(pagerState.currentPage))
    }

    @Test
    fun swipesFollowTheAxis() {
        setContent()

        compose.onNodeWithTag(PAGER).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertIndicator("Page 2 sur 2")
        assertEquals(1, axis.axisIndexOf(pagerState.currentPage))

        compose.onNodeWithTag(PAGER).performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertIndicator("Page 1 sur 2")

        compose.onNodeWithTag(PAGER).performTouchInput { swipeRight() }
        compose.waitForIdle()
        compose.onNodeWithText("suspended:f1").assertExists()
        assertIndicator("Screen State suspendu 1 sur 1")
        assertEquals(-1, axis.axisIndexOf(pagerState.currentPage))
    }

    @Test
    fun scrollRequestToHomeComesBackFromTheLeftPage() {
        setContent()
        scrollTo(-1)
        assertIndicator("Screen State suspendu 1 sur 1")

        // What HomeScreen does with NavigationEngine.goHome(): the request is converted on the same axis.
        scrollTo(NavigationAxis.HOME)
        assertIndicator("Page 1 sur 2")
        compose.onNodeWithText("home:0").assertExists()
    }

    private companion object {
        const val PAGER = "pager"
        const val INDICATOR = "indicator"
    }
}
