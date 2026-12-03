package com.phasma.launcher.settings

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Licences of the typefaces shipped with PHASMA (T-106, T-111): the SIL Open Font License asks that
 * its text goes with the fonts; it is in `assets/licenses/` and shown here.
 */
object FontLicenses {

    /** Name of a typeface and the asset holding its licence. */
    val entries: List<Pair<String, String>> = listOf(
        "Doto" to "licenses/Doto-OFL.txt",
        "Space Mono" to "licenses/SpaceMono-OFL.txt",
        // T-111 (Q-52): the faces of the "Strates", "Spectre", "Instrument" and "Index" styles.
        "Unbounded" to "licenses/Unbounded-OFL.txt",
        "Instrument Serif" to "licenses/InstrumentSerif-OFL.txt",
        "Geist" to "licenses/Geist-OFL.txt",
        "Geist Mono" to "licenses/GeistMono-OFL.txt",
        "Inter Tight" to "licenses/InterTight-OFL.txt",
    )
}

/** Dialog with the licence of each typeface, read from the APK's assets off the main thread. */
@Composable
internal fun FontLicensesDialog(onDismiss: () -> Unit) {
    val assets = LocalContext.current.assets
    var text by remember { mutableStateOf("…") }
    LaunchedEffect(assets) {
        text = withContext(Dispatchers.IO) {
            FontLicenses.entries.joinToString("\n\n") { (name, path) ->
                val body = try {
                    assets.open(path).bufferedReader().use { it.readText() }
                } catch (_: IOException) {
                    "(licence introuvable)"
                }
                "— $name —\n\n$body"
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Licences des polices") },
        text = {
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
    )
}
