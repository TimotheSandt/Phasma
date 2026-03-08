package com.phasma.launcher.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

/**
 * Main home screen Composable.
 * Displays the wallpaper placeholder, app grid, dock, and page indicator.
 *
 * Gesture zones (wired in v0.2+):
 *  - Swipe left/right: page navigation
 *  - Swipe up (top 80%): open AppDrawer / global pages
 *  - Swipe up (bottom 20%): Screen State menu (if active)
 */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val apps by viewModel.apps.collectAsState()
    val dockApps by viewModel.dockApps.collectAsState()
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { 1 } // Grows with Default State pages + suspended pages in v0.5
    )

    Box(modifier = modifier.background(Color.Black)) {

        // Wallpaper layer — replaced by WallpaperRenderer with parallax in v0.3
        Box(modifier = Modifier.fillMaxSize())

        // Page navigation
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) {
            HomePage(
                apps = apps,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Dock fixed at bottom
        Dock(
            apps = dockApps,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        )

        // Page indicator above the dock
        PageIndicator(
            currentPage = pagerState.currentPage,
            pageCount = pagerState.pageCount,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp)
        )
    }
}

/**
 * Single home page: scrollable 4-column app icon grid.
 */
@Composable
fun HomePage(
    apps: List<AppInfo>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        modifier = modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        contentPadding = PaddingValues(bottom = 120.dp),
    ) {
        items(apps, key = { it.packageName }) { app ->
            AppGridItem(
                app = app,
                onClick = { app.launchIntent?.let { context.startActivity(it) } }
            )
        }
    }
}

/**
 * Fixed dock at the bottom showing the first 5 apps (pill-shaped frosted surface).
 */
@Composable
fun Dock(
    apps: List<AppInfo>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Surface(
        modifier = modifier.padding(horizontal = 16.dp),
        color = Color.White.copy(alpha = 0.15f),
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            apps.forEach { app ->
                val iconBitmap = rememberAppIconBitmap(app.icon)
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clickable { app.launchIntent?.let { context.startActivity(it) } },
                    contentAlignment = Alignment.Center,
                ) {
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap,
                            contentDescription = app.label,
                            modifier = Modifier.size(44.dp),
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Animated dot indicator for horizontal pages.
 * Active page dot is larger and fully opaque.
 */
@Composable
fun PageIndicator(
    currentPage: Int,
    pageCount: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            Box(
                modifier = Modifier
                    .size(if (index == currentPage) 8.dp else 6.dp)
                    .background(
                        color = if (index == currentPage) Color.White
                        else Color.White.copy(alpha = 0.4f),
                        shape = CircleShape,
                    )
            )
        }
    }
}
