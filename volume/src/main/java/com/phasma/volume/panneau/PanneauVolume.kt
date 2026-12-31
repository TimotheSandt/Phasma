package com.phasma.volume.panneau

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.phasma.volume.diagnostic.GenreSortie
import com.phasma.volume.diagnostic.SortieDispo
import com.phasma.volume.lien.EtatShizuku
import com.phasma.volume.moteur.AppliSon
import com.phasma.volume.moteur.EtatVolume
import com.phasma.volume.moteur.ReglageAppli
import com.phasma.volume.style.Curseur
import com.phasma.volume.style.Disposition
import com.phasma.volume.style.couleursPanneau
import kotlin.math.roundToInt

/** Pourquoi le volume par appli manque, en une phrase ; null si tout va bien. */
internal fun phraseShizuku(e: EtatVolume): String? = when {
    e.connecte -> null
    e.shizuku == EtatShizuku.PAS_INSTALLE -> "Volume par appli : installe Shizuku depuis les réglages."
    e.shizuku == EtatShizuku.PAS_LANCE -> "Volume par appli : ouvre Shizuku et touche Démarrer."
    e.shizuku == EtatShizuku.PAS_AUTORISE -> "Volume par appli : autorise PHASMA dans Shizuku depuis les réglages."
    else -> "Connexion à Shizuku…"
}

/** Gestes possibles dans le panneau ; l'aperçu des réglages en fournit de factices. */
internal class GestesPanneau(
    val general: (Int) -> Unit,
    val appli: (String, (ReglageAppli) -> ReglageAppli) -> Unit,
    val ouvrirSysteme: () -> Unit,
    val ouvrirReglages: () -> Unit,
)

/** Le panneau : volume général, puis une ligne ou une colonne par appli qui joue. */
@Composable
internal fun PanneauVolume(e: EtatVolume, generalSeul: Boolean, gestes: GestesPanneau, modifier: Modifier = Modifier) {
    val style = e.style
    val densite = LocalDensity.current
    // La taille agrandit tout, textes et zones à toucher compris.
    val echelle = Density(densite.density * style.taille / 100f, densite.fontScale)
    MaterialTheme(colorScheme = couleursPanneau(style)) {
        CompositionLocalProvider(LocalDensity provides echelle) {
            Surface(
                modifier,
                shape = RoundedCornerShape(style.arrondiDp.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = style.opacite / 100f),
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                if (style.disposition == Disposition.COLONNES) Colonnes(e, generalSeul, gestes) else Lignes(e, generalSeul, gestes)
            }
        }
    }
}

@Composable
private fun Lignes(e: EtatVolume, generalSeul: Boolean, gestes: GestesPanneau) = Column(
    Modifier.width(300.dp).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Text("Volume général", style = MaterialTheme.typography.labelLarge)
    CurseurVolume(e.general / e.generalMax.toFloat(), e.style.curseur, "Volume général") { gestes.general((it * e.generalMax).roundToInt()) }
    if (generalSeul) return@Column
    Column(
        Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        e.applis.forEach { a -> LigneAppli(a, e.reglages.pour(a.paquet), e.sorties, e.style.curseur) { gestes.appli(a.paquet, it) } }
    }
    Pied(e, gestes, Modifier.fillMaxWidth())
}

@Composable
private fun Colonnes(e: EtatVolume, generalSeul: Boolean, gestes: GestesPanneau) = Column(
    Modifier.widthIn(max = 320.dp).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ColonneVolume("Général", e.general / e.generalMax.toFloat(), "Volume général") { gestes.general((it * e.generalMax).roundToInt()) }
        if (!generalSeul) e.applis.forEach { a ->
            val r = e.reglages.pour(a.paquet)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ColonneVolume(a.nom, r.volumeEffectif, "Volume de ${a.nom}") { v -> gestes.appli(a.paquet) { it.copy(volume = v, muet = false) } }
                IconeAppli(a, r) { gestes.appli(a.paquet, it) }
                if (e.sorties.size >= 2) SortieSuivante(r.sortie, e.sorties) { s -> gestes.appli(a.paquet) { it.copy(sortie = s) } }
            }
        }
    }
    if (!generalSeul) Pied(e, gestes, Modifier)
}

@Composable
private fun ColonneVolume(nom: String, valeur: Float, description: String, changer: (Float) -> Unit) = Column(
    Modifier.width(64.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    Text("${(valeur * 100).roundToInt()} %", style = MaterialTheme.typography.labelSmall)
    BarreVolume(valeur, verticale = true, description, changer = changer)
    Text(nom, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
}

@Composable
private fun Pied(e: EtatVolume, gestes: GestesPanneau, modifier: Modifier) {
    (phraseShizuku(e) ?: e.avisSorties)?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(modifier, horizontalArrangement = Arrangement.SpaceBetween) {
        // Couleur du texte courant : celle des curseurs n'est pas toujours lisible sur le fond.
        val couleurs = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(gestes.ouvrirSysteme, colors = couleurs) { Text("Panneau Android", maxLines = 1) }
        TextButton(gestes.ouvrirReglages, colors = couleurs) { Text("Réglages", maxLines = 1) }
    }
}

@Composable
private fun CurseurVolume(valeur: Float, forme: Curseur, description: String, changer: (Float) -> Unit) = when (forme) {
    Curseur.FIN -> Slider(valeur, changer, Modifier.semantics { contentDescription = description })
    Curseur.BARRE -> BarreVolume(valeur, verticale = false, description, changer = changer)
}

/** Icône (toucher = muet), nom, curseur, et sortie quand il y en a plusieurs. */
@Composable
internal fun LigneAppli(
    appli: AppliSon,
    reglage: ReglageAppli,
    sorties: List<SortieDispo>,
    curseur: Curseur = Curseur.FIN,
    changer: ((ReglageAppli) -> ReglageAppli) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconeAppli(appli, reglage, changer)
        Column(Modifier.weight(1f)) {
            Text(
                if (reglage.muet) "${appli.nom} · muet" else "${appli.nom} · ${(reglage.volume * 100).roundToInt()} %",
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Toucher au curseur rend le son : c'est ce qu'on attend en le bougeant.
            CurseurVolume(reglage.volumeEffectif, curseur, "Volume de ${appli.nom}") { v -> changer { it.copy(volume = v, muet = false) } }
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

/** Version étroite du choix : chaque toucher passe à la sortie suivante. */
@Composable
private fun SortieSuivante(choisie: GenreSortie?, sorties: List<SortieDispo>, choisir: (GenreSortie?) -> Unit) {
    val choix = listOf<SortieDispo?>(null) + sorties
    val actuelle = choix.indexOfFirst { it?.genre == choisie }.coerceAtLeast(0)
    val nom = choix[actuelle]?.nom ?: "Auto"
    Box(
        Modifier
            .width(64.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .clickable(role = Role.Button, onClickLabel = "Changer de sortie") { choisir(choix[(actuelle + 1) % choix.size]?.genre) }
            .padding(horizontal = 6.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(nom, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun IconeAppli(appli: AppliSon, reglage: ReglageAppli, changer: ((ReglageAppli) -> ReglageAppli) -> Unit) =
    Icone(appli.icone, reglage.muet, if (reglage.muet) "Rendre le son à ${appli.nom}" else "Couper ${appli.nom}") {
        changer { it.copy(muet = !it.muet) }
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
