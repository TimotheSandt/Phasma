package com.phasma.launcher.widgets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.phasma.launcher.widgets.official.OfficialWidgetContent

/** Where the live previews of the picker are drawn (T-115, SW1). Pure, tested on the JVM. */
object WidgetPreviewSize {
    /** Cells of a 4-column page: the preview of a [columns] × [rows] widget is that many cells, never taller than [maxHeight]. */
    fun of(width: Dp, columns: Int, rows: Int, maxHeight: Dp = 220.dp): Pair<Dp, Dp> {
        val cell = width / 4
        val scale = if (cell * rows > maxHeight) maxHeight / (cell * rows) else 1f
        return cell * columns * scale to cell * rows * scale
    }

    /** Settings id of the preview of [kind]: its own empty settings, never those of a placed widget. */
    fun previewId(kind: OfficialWidgetKind): String = "preview-${kind.id}"
}

/**
 * A widget of the picker with its live preview (T-115, SW1): the real widget, drawn at the size
 * it takes on the home with its default settings, then its name and description. The preview
 * takes no touch: a touch anywhere adds the widget.
 */
@Composable
internal fun OfficialPreviewRow(kind: OfficialWidgetKind, tile: Modifier, onClick: () -> Unit, onFavorite: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(tile)
            .clickable(role = Role.Button, onClickLabel = "Ajouter ce widget", onClick = onClick)
            .padding(12.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val (columns, rows) = kind.sizes.first()
            val (w, h) = WidgetPreviewSize.of(maxWidth, columns, rows)
            Box(
                Modifier
                    .size(width = min(w, maxWidth), height = h)
                    .clipToBounds()
                    .clearAndSetSemantics { },
            ) {
                OfficialWidgetContent(kind, WidgetPreviewSize.previewId(kind), fast = false, modifier = Modifier.fillMaxSize().padding(4.dp))
                // Over the preview: its buttons and gear stay asleep, the touch adds the widget.
                Box(Modifier.fillMaxSize().clickable(onClick = onClick))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(kind.label, style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
                Text(kind.description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                kind.sizes.first().let { (c, r) -> Text("$c × $r", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
            }
            IconButton(onClick = onFavorite, modifier = Modifier.height(48.dp)) {
                Icon(Icons.Filled.Star, contentDescription = "Ajouter ${kind.label} aux favoris", tint = colors.onSurfaceVariant)
            }
        }
    }
}
