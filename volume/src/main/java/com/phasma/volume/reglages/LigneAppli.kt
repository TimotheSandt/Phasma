package com.phasma.volume.reglages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phasma.volume.diagnostic.GenreSortie
import com.phasma.volume.diagnostic.SortieDispo
import com.phasma.volume.moteur.AppliSon
import com.phasma.volume.moteur.ReglageAppli
import com.phasma.volume.panneau.BoutonMuet
import com.phasma.volume.panneau.GestesPanneau
import com.phasma.volume.panneau.IconeAppli
import kotlin.math.roundToInt

/** Une appli dans l'écran de réglages : ici, la place permet d'écrire son nom à côté de l'icône. */
@Composable
internal fun LigneAppli(appli: AppliSon, reglage: ReglageAppli, sorties: List<SortieDispo>, changer: ((ReglageAppli) -> ReglageAppli) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconeAppli(appli, reglage.muet, 40.dp)
        Column(Modifier.weight(1f)) {
            Text(
                if (reglage.muet) "${appli.nom} · muet" else "${appli.nom} · ${(reglage.volume * 100).roundToInt()} %",
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Slider(
                reglage.volumeEffectif,
                { v -> changer { it.copy(volume = v, muet = false) } },
                Modifier.semantics { contentDescription = "Volume de ${appli.nom}" },
            )
            if (sorties.size >= 2) ChoixSortie(reglage.sortie, sorties) { s -> changer { it.copy(sortie = s) } }
        }
        BoutonMuet(appli, reglage, GestesPanneau(appli = { _, c -> changer(c) }), 44.dp)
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
