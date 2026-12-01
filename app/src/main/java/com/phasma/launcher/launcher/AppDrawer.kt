package com.phasma.launcher.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phasma.launcher.R

/**
 * Full-screen app drawer with search, sorted by label.
 * Shown full screen by a swipe up from anywhere on the home screen, dock included (Q-21; it
 * was also the last page of the pager until the v0.4 fixes). With [onAddToHome], a long press on an app (or the TalkBack
 * action) offers "Ajouter à l'accueil".
 */
@Composable
fun AppDrawer(
    apps: List<AppInfo>,
    onAppClick: (AppInfo) -> Unit,
    modifier: Modifier = Modifier,
    onAddToHome: ((AppInfo) -> Unit)? = null,
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredApps = remember(apps, searchQuery) {
        apps.filter { it.label.contains(searchQuery, ignoreCase = true) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(stringResource(R.string.search_apps)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            singleLine = true,
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp)
        ) {
            // One item per launcher activity: an app may have several, so the package is not a key.
            items(filteredApps, key = { "${it.packageName}/${it.className}" }) { app ->
                AppGridItem(
                    app = app,
                    onClick = { onAppClick(app) },
                    onAddToHome = onAddToHome?.let { add -> { add(app) } },
                )
            }
        }
    }
}

/**
 * Single app item of the drawer: icon (48 dp) above a truncated label.
 * With [onAddToHome], a long press opens a menu with "Ajouter à l'accueil" (also a TalkBack action).
 */
@Composable
fun AppGridItem(
    app: AppInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onAddToHome: (() -> Unit)? = null,
) {
    val iconBitmap = app.icon
    var showMenu by remember { mutableStateOf(false) }
    val currentOnClick by rememberUpdatedState(onClick)

    val gestures = if (onAddToHome == null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
            .pointerInput(Unit) {
                detectTapGestures(onTap = { currentOnClick() }, onLongPress = { showMenu = true })
            }
            // Same actions for TalkBack, which cannot perform the raw gestures.
            .semantics(mergeDescendants = true) {
                onClick(label = "Ouvrir") { onClick(); true }
                onLongClick(label = ADD_TO_HOME_LABEL) { showMenu = true; true }
                customActions = listOf(CustomAccessibilityAction(ADD_TO_HOME_LABEL) { onAddToHome(); true })
            }
    }

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .padding(8.dp)
                .then(gestures),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = app.label,
                    modifier = Modifier.size(48.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.Gray, shape = RoundedCornerShape(8.dp))
                )
            }

            Text(
                text = app.label,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = Color.White,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (onAddToHome != null) {
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(
                    text = { Text(ADD_TO_HOME_LABEL) },
                    onClick = {
                        showMenu = false
                        onAddToHome()
                    },
                )
            }
        }
    }
}

private const val ADD_TO_HOME_LABEL = "Ajouter à l'accueil"
