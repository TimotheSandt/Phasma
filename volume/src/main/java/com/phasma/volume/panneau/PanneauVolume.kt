package com.phasma.volume.panneau

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.volume.diagnostic.GenreSortie
import com.phasma.volume.diagnostic.SortieDispo
import com.phasma.volume.lien.EtatShizuku
import com.phasma.volume.moteur.AppliSon
import com.phasma.volume.moteur.EtatVolume
import com.phasma.volume.moteur.MoteurVolume
import com.phasma.volume.moteur.ReglageAppli
import kotlin.math.roundToInt

/** Pourquoi le volume par appli manque, en une phrase ; null si tout va bien. */
internal fun phraseShizuku(e: EtatVolume): String? = when {
    e.connecte -> null
    e.shizuku == EtatShizuku.PAS_INSTALLE -> "Volume par appli : installe Shizuku depuis les réglages."
    e.shizuku == EtatShizuku.PAS_LANCE -> "Volume par appli : ouvre Shizuku et touche Démarrer."
    e.shizuku == EtatShizuku.PAS_AUTORISE -> "Volume par appli : autorise PHASMA dans Shizuku depuis les réglages."
    else -> "Connexion à Shizuku…"
}

/** Le panneau : volume général, puis une ligne par appli qui joue. */
@Composable
internal fun PanneauVolume(
    moteur: MoteurVolume,
    generalSeul: Boolean,
    surGeste: () -> Unit,
    ouvrirSysteme: () -> Unit,
    ouvrirAppli: () -> Unit,
) {
    val e by moteur.etat.collectAsStateWithLifecycle()
    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(
            Modifier.padding(12.dp).width(300.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Volume général", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = e.general.toFloat(),
                    onValueChange = { surGeste(); moteur.changerGeneral(it.roundToInt()) },
                    valueRange = 0f..e.generalMax.toFloat(),
                    modifier = Modifier.semantics { contentDescription = "Volume général" },
                )
                if (!generalSeul) {
                    Column(
                        Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        e.applis.forEach { a ->
                            LigneAppli(a, e.reglages.pour(a.paquet), e.sorties) { changement -> surGeste(); moteur.regler(a.paquet, changement) }
                        }
                    }
                    (phraseShizuku(e) ?: e.avisSorties)?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(ouvrirSysteme) { Text("Panneau Android") }
                        TextButton(ouvrirAppli) { Text("Réglages") }
                    }
                }
            }
        }
    }
}

/** Icône (toucher = muet), nom, curseur, et sortie quand il y en a plusieurs. */
@Composable
internal fun LigneAppli(appli: AppliSon, reglage: ReglageAppli, sorties: List<SortieDispo>, changer: ((ReglageAppli) -> ReglageAppli) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icone(appli.icone, reglage.muet, if (reglage.muet) "Rendre le son à ${appli.nom}" else "Couper ${appli.nom}") {
            changer { it.copy(muet = !it.muet) }
        }
        Column(Modifier.weight(1f)) {
            Text(
                if (reglage.muet) "${appli.nom} · muet" else "${appli.nom} · ${(reglage.volume * 100).roundToInt()} %",
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Slider(
                value = reglage.volumeEffectif,
                // Toucher au curseur rend le son : c'est ce qu'on attend en le bougeant.
                onValueChange = { v -> changer { it.copy(volume = v, muet = false) } },
                modifier = Modifier.semantics { contentDescription = "Volume de ${appli.nom}" },
            )
            if (sorties.size >= 2) ChoixSortie(reglage.sortie, sorties) { s -> changer { it.copy(sortie = s) } }
        }
    }
}

/** « Auto » suit Android ; un choix dont la sortie est débranchée reste mémorisé. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoixSortie(choisie: GenreSortie?, sorties: List<SortieDispo>, choisir: (GenreSortie?) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(choisie == null, { choisir(null) }, { Text("Auto") })
        sorties.forEach { s ->
            FilterChip(choisie == s.genre, { choisir(s.genre) }, { Text(s.nom, maxLines = 1, overflow = TextOverflow.Ellipsis) })
        }
    }

@Composable
private fun Icone(image: Bitmap?, attenuee: Boolean, action: String, surClic: () -> Unit) = Box(
    Modifier
        .size(48.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(role = Role.Button, onClickLabel = action, onClick = surClic)
        .semantics { contentDescription = action }
        .alpha(if (attenuee) 0.35f else 1f),
    contentAlignment = Alignment.Center,
) {
    if (image != null) {
        Image(image.asImageBitmap(), contentDescription = null, modifier = Modifier.size(40.dp))
    } else {
        Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)))
    }
}
