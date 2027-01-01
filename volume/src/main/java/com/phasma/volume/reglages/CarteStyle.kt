package com.phasma.volume.reglages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.phasma.volume.diagnostic.GenreSortie
import com.phasma.volume.diagnostic.SortieDispo
import com.phasma.volume.moteur.AppliSon
import com.phasma.volume.moteur.EtatVolume
import com.phasma.volume.moteur.Flux
import com.phasma.volume.moteur.MoteurVolume
import com.phasma.volume.moteur.Niveau
import com.phasma.volume.moteur.ReglagesSon
import com.phasma.volume.panneau.GestesPanneau
import com.phasma.volume.panneau.PanneauVolume
import com.phasma.volume.style.AnimationPanneau
import com.phasma.volume.style.COULEURS
import com.phasma.volume.style.Cote
import com.phasma.volume.style.Disposition
import com.phasma.volume.style.Hauteur
import com.phasma.volume.style.StylePanneau
import com.phasma.volume.style.StylePhasma
import kotlin.math.roundToInt

/** Apparence du panneau : ouvre l'éditeur plein écran. */
@Composable
internal fun CarteStyle(e: EtatVolume, moteur: MoteurVolume, peutEssayer: Boolean) = Carte("Style du panneau") {
    var ouvert by rememberSaveable { mutableStateOf(false) }
    Text("Les styles de PHASMA, en colonnes ou en lignes, avec couleur, arrondi, position, taille, transparence, animation et durée. Aperçu en direct.")
    Button({ ouvert = true }) { Text("Personnaliser") }
    if (ouvert) EditeurStyle(e, moteur, peutEssayer) { ouvert = false }
}

/** L'aperçu reste en haut pendant que les réglages défilent : chaque geste s'y voit tout de suite. */
@Composable
private fun EditeurStyle(e: EtatVolume, moteur: MoteurVolume, peutEssayer: Boolean, fermer: () -> Unit) = Dialog(
    fermer,
    DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Style du panneau", style = MaterialTheme.typography.titleLarge)
                TextButton(fermer) { Text("Terminé") }
            }
            Apercu(e)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (peutEssayer) Button({ moteur.surApercu?.invoke() }) { Text("Voir en vrai") }
                OutlinedButton({ moteur.changerStyle { StylePanneau() } }) { Text("Style par défaut") }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Commandes(e, moteur)
            }
        }
    }
}

@Composable
private fun Commandes(e: EtatVolume, moteur: MoteurVolume) {
    val s = e.style
    // Un style apporte sa couleur et son arrondi, comme dans PHASMA : les retouches à la main repartent de zéro.
    Choix("Style", if (e.styleHote != null) listOf(null) + StylePhasma.entries else StylePhasma.entries, s.style ?: StylePhasma.MATRIX.takeIf { e.styleHote == null }, { it?.nom ?: "Celui de PHASMA" }) { v ->
        moteur.changerStyle { it.copy(style = v, couleur = null, arrondiDp = null) }
    }
    ChoixCouleur(s.couleur) { v -> moteur.changerStyle { it.copy(couleur = v) } }
    Choix("Disposition", Disposition.entries, s.disposition, Disposition::nom) { v -> moteur.changerStyle { it.copy(disposition = v) } }
    val auto = "Automatique (${e.coteFabricant.nom.lowercase()})"
    Choix("Côté", Cote.entries, s.cote, { if (it == Cote.AUTO) auto else it.nom }) { v -> moteur.changerStyle { it.copy(cote = v) } }
    Text("Automatique : du côté où le fabricant place le panneau d'Android, près des boutons.", style = MaterialTheme.typography.bodySmall)
    Choix("Hauteur", Hauteur.entries, s.hauteur, Hauteur::nom) { v -> moteur.changerStyle { it.copy(hauteur = v) } }
    Reglette("Arrondi", e.apparence.rayonDp, StylePanneau.ARRONDI, "") { v -> moteur.changerStyle { it.copy(arrondiDp = v) } }
    Reglette("Taille", s.taille, StylePanneau.TAILLE, " %") { v -> moteur.changerStyle { it.copy(taille = v) } }
    Reglette("Opacité", s.opacite, StylePanneau.OPACITE, " %") { v -> moteur.changerStyle { it.copy(opacite = v) } }
    Choix("Animation", AnimationPanneau.entries, s.animation, AnimationPanneau::nom) { v -> moteur.changerStyle { it.copy(animation = v) } }
    Reglette("Durée d'affichage", s.dureeS, StylePanneau.DUREE, " s") { v -> moteur.changerStyle { it.copy(dureeS = v) } }
}

/** Le vrai panneau, réduit, sur un faux écran : les curseurs y bougent sans toucher au son. */
@Composable
private fun Apercu(e: EtatVolume) {
    var faux by remember { mutableStateOf(EXEMPLE) }
    val gestes = GestesPanneau(
        niveau = { flux, n -> faux = faux.copy(son = faux.son.copy(niveaux = mapOf(flux to faux.son.niveau(flux).copy(index = n)))) },
        appli = { paquet, changement -> faux = faux.copy(reglages = faux.reglages.avec(paquet, changement(faux.reglages.pour(paquet)))) },
        sonnerie = { faux = faux.copy(son = faux.son.copy(sonnerie = it)) },
        nePasDeranger = { faux = faux.copy(son = faux.son.copy(nePasDeranger = it)) },
        sousTitres = { faux = faux.copy(son = faux.son.copy(sousTitres = it)) },
    )
    val densite = LocalDensity.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(310.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF26547C), Color(0xFFEF476F), Color(0xFFFFD166))))
            .semantics { contentDescription = "Aperçu du panneau" },
        contentAlignment = BiasAlignment(when (e.cote) { Cote.CENTRE -> 0f; Cote.DROITE -> 1f; else -> -1f }, e.style.hauteur.ordinal - 1f),
    ) {
        CompositionLocalProvider(LocalDensity provides Density(densite.density * ECHELLE_APERCU, densite.fontScale)) {
            PanneauVolume(faux.copy(style = e.style, styleHote = e.styleHote, coteFabricant = e.coteFabricant), generalSeul = false, gestes, Modifier.padding(12.dp))
        }
    }
}

private const val ECHELLE_APERCU = 0.6f

private val EXEMPLE = EtatVolume(
    connecte = true,
    son = ReglagesSon(mapOf(Flux.MULTIMEDIA to Niveau(9)), sousTitres = false),
    applis = listOf(AppliSon(1, "exemple.musique", "Musique", null), AppliSon(2, "exemple.video", "Vidéo", null)),
    sorties = listOf(SortieDispo(1, GenreSortie.TELEPHONE, "Haut-parleur"), SortieDispo(2, GenreSortie.BLUETOOTH, "Enceinte")),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choix(titre: String, valeurs: List<T>, choisie: T, nom: (T) -> String, choisir: (T) -> Unit) = Column {
    Text(titre, style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        valeurs.forEach { v -> FilterChip(v == choisie, { choisir(v) }, { Text(nom(v)) }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoixCouleur(choisie: Int?, choisir: (Int?) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text("Couleur", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(choisie == null, { choisir(null) }, { Text("Celle du style") })
        COULEURS.forEachIndexed { i, c ->
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .border(
                        if (c == choisie) 4.dp else 1.dp,
                        if (c == choisie) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                        CircleShape,
                    )
                    .clickable(role = Role.RadioButton) { choisir(c) }
                    .semantics { contentDescription = "Couleur ${i + 1}"; selected = c == choisie },
            )
        }
    }
}

@Composable
private fun Reglette(titre: String, valeur: Int, bornes: IntRange, unite: String, changer: (Int) -> Unit) = Column {
    Text("$titre : $valeur$unite", style = MaterialTheme.typography.labelLarge)
    Slider(
        valeur.toFloat(),
        { changer(it.roundToInt()) },
        Modifier.semantics { contentDescription = titre },
        valueRange = bornes.first.toFloat()..bornes.last.toFloat(),
    )
}
