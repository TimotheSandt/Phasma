package com.phasma.launcher.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel

/**
 * Main home screen Composable.
 * Displays the wallpaper (with parallax layers), widget canvas,
 * dock, and handles page navigation (left pages for suspended states,
 * right pages for Default State pages).
 *
 * Gesture zones:
 *  - Swipe left/right: page navigation
 *  - Swipe up (top 80%): open AppDrawer / global pages
 *  - Swipe up (bottom 20%): Screen State menu (if active)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val apps by viewModel.apps.collectAsState()
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { 1 } // Will grow with Default State pages + suspended pages
    )

    Box(modifier = modifier) {
        // Wallpaper layer (will be replaced by WallpaperRenderer with parallax)
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            // TODO: Replace with WallpaperRenderer composable
        }

        // Page navigation
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { pageIndex ->
            // TODO: Render page content based on index
            //  Negative index = suspended Screen State page
            //  0 = Home page
            //  Positive = additional Default State pages
            HomePage(
                apps = apps,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Dock at bottom
        Dock(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        )

        // Page indicator
        PageIndicator(
            currentPage = pagerState.currentPage,
            pageCount = pagerState.pageCount,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 64.dp)
        )
    }
}

/**
 * Single home page showing app icons in a grid.
 */
@Composable
fun HomePage(
    apps: List<AppInfo>,
    modifier: Modifier = Modifier
) {
    // TODO: Implement grid layout (4x5 configurable)
    Box(modifier = modifier)
}

/**
 * Fixed dock at the bottom of the screen (4-6 apps).
 */
@Composable
fun Dock(modifier: Modifier = Modifier) {
    // TODO: Implement dock with configurable app slots
    Box(modifier = modifier)
}

/**
 * Animated page indicator (dot bar).
 */
@Composable
fun PageIndicator(
    currentPage: Int,
    pageCount: Int,
    modifier: Modifier = Modifier
) {
    // TODO: Implement animated dot indicator
    Box(modifier = modifier)
}
