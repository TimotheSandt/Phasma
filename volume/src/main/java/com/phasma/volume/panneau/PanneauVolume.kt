package com.phasma.volume.panneau

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.phasma.volume.diagnostic.GenreSortie
import com.phasma.volume.diagnostic.SortieDispo
import com.phasma.volume.lien.EtatShizuku
import com.phasma.volume.moteur.AppliSon
import com.phasma.volume.moteur.EtatVolume
import com.phasma.volume.moteur.Flux
import com.phasma.volume.moteur.ModeSonnerie
import com.phasma.volume.moteur.ReglageAppli
import com.phasma.volume.moteur.SortieAppli
import com.phasma.volume.moteur.avecSortie
import com.phasma.volume.moteur.choixSortie
import com.phasma.volume.moteur.sortieAppli
import com.phasma.volume.moteur.suivante
import com.phasma.volume.style.Cote
import com.phasma.volume.style.Disposition
import com.phasma.volume.style.Habiller
import com.phasma.volume.style.LocalHabillage

/** Pourquoi le volume par appli manque, en une phrase ; null si tout va bien ou si la connexion est en cours. */
internal fun phraseShizuku(e: EtatVolume): String? = when {
    e.connecte -> null
    e.shizuku == EtatShizuku.PAS_INSTALLE -> "Installe Shizuku pour régler chaque appli. Le volume général marche sans lui."
    e.shizuku == EtatShizuku.PAS_LANCE -> "Shizuku est arrêté. Démarre-le pour régler chaque appli."
    e.shizuku == EtatShizuku.PAS_AUTORISE -> "Autorise PHASMA dans Shizuku pour régler chaque appli."
    else -> null
}

/** Ce que montre la fenêtre : le petit panneau, ou une feuille en bas de l'écran. */
internal sealed interface Page {
    data object Petit : Page
    data object Complet : Page
    data object Sortie : Page
    data class Appli(val appli: AppliSon) : Page
}

/** Gestes possibles dans le panneau ; l'aperçu des réglages n'en branche que quelques-uns. */
internal class GestesPanneau(
    val niveau: (Flux, Int) -> Unit = { _, _ -> },
    val appli: (String, (ReglageAppli) -> ReglageAppli) -> Unit = { _, _ -> },
    val sonnerie: (ModeSonnerie) -> Unit = {},
    val nePasDeranger: (Boolean) -> Unit = {},
    val sousTitres: (Boolean) -> Unit = {},
    val sonsSimultanes: (Boolean) -> Unit = {},
    val sortieGenerale: (SortieDispo) -> Unit = {},
    val libererSon: () -> Unit = {},
    val aller: (Page) -> Unit = {},
    val fermer: () -> Unit = {},
    val ouvrirReglages: () -> Unit = {},
    val ouvrirShizuku: () -> Unit = {},
    val ouvrirSonAndroid: () -> Unit = {},
    val ouvrirPanneauAndroid: () -> Unit = {},
    val ouvrirBluetooth: () -> Unit = {},
)

/** Habille [contenu] du style choisi et l'agrandit : textes et zones à toucher compris. */
@Composable
internal fun CadreStyle(e: EtatVolume, contenu: @Composable () -> Unit) {
    val densite = LocalDensity.current
    Habiller(e.apparence) {
        CompositionLocalProvider(LocalDensity provides Density(densite.density * e.style.taille / 100f, densite.fontScale), content = contenu)
    }
}

/** Le petit panneau, comme celui d'Android : volume principal, et une colonne ou une ligne par appli qui joue. */
@Composable
internal fun PanneauVolume(e: EtatVolume, generalSeul: Boolean, gestes: GestesPanneau, modifier: Modifier = Modifier) = CadreStyle(e) {
    var tiroir by remember { mutableStateOf(false) }
    Box(modifier) {
        if (e.style.disposition == Disposition.COLONNES) {
            Colonnes(e, generalSeul, tiroir, { tiroir = it }, gestes)
        } else {
            Lignes(e, generalSeul, tiroir, { tiroir = it }, gestes)
        }
    }
}

// --- Colonnes

@Composable
private fun Colonnes(e: EtatVolume, generalSeul: Boolean, tiroir: Boolean, ouvrirTiroir: (Boolean) -> Unit, gestes: GestesPanneau) {
    val ecran = LocalConfiguration.current
    val hauteur = (ecran.screenHeightDp * 100f / e.style.taille - AUTOUR_DU_CURSEUR).coerceIn(90f, 220f).dp
    val principale = @Composable { ColonnePrincipale(e, generalSeul, hauteur, { ouvrirTiroir(!tiroir) }, gestes) }
    val annexe = @Composable {
        val phrase = phraseShizuku(e)
        when {
            tiroir -> TiroirSonnerie(e, gestes) { ouvrirTiroir(false) }
            generalSeul -> Unit
            phrase != null -> CarteShizuku(phrase, e, gestes)
            e.applis.isNotEmpty() -> Row(
                Modifier.widthIn(max = (ecran.screenWidthDp * 100f / e.style.taille - LARGEUR_COLONNE * 1.5f).dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) { e.applis.forEach { ColonneAppli(it, e, hauteur, gestes) } }
        }
    }
    // Le volume principal reste au bord, près des boutons.
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (e.cote == Cote.DROITE) { annexe(); principale() } else { principale(); annexe() }
    }
}

@Composable
private fun CadreColonne(e: EtatVolume, contenu: @Composable () -> Unit) = Column(
    Modifier.width(LARGEUR_COLONNE.dp).carte(e.style.opacite).padding(vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp),
) { contenu() }

@Composable
private fun ColonnePrincipale(e: EtatVolume, generalSeul: Boolean, hauteur: Dp, tiroir: () -> Unit, gestes: GestesPanneau) = CadreColonne(e) {
    BoutonSonnerie(e, 52.dp, tiroir)
    BarreNiveau(Flux.MULTIMEDIA, e, gestes, Modifier.padding(vertical = 6.dp), hauteur)
    if (!generalSeul) {
        BoutonSortieGenerale(e, gestes)
        BoutonSousTitres(e, gestes)
        BoutonIcone(Icones.Reglages, "Tous les réglages du son") { gestes.aller(Page.Complet) }
    }
}

@Composable
private fun ColonneAppli(a: AppliSon, e: EtatVolume, hauteur: Dp, gestes: GestesPanneau) = CadreColonne(e) {
    val r = e.reglages.pour(a.paquet)
    Box(Modifier.height(52.dp), contentAlignment = Alignment.Center) { IconeAppli(a, r.muet) { gestes.aller(Page.Appli(a)) } }
    BarreAppli(a, r, gestes, Modifier.padding(vertical = 6.dp), hauteur)
    BoutonMuet(a, r, gestes)
    BoutonSortie(a, r, e, gestes)
}

@Composable
private fun CarteShizuku(phrase: String, e: EtatVolume, gestes: GestesPanneau) = Column(
    Modifier.width(210.dp).carte(e.style.opacite).padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
) {
    Phrase(phrase)
    BoutonShizuku(e, gestes)
}

/** Arrêté, c'est le cas de chaque redémarrage : on mène droit à Shizuku, sans passer par nos réglages. */
@Composable
internal fun BoutonShizuku(e: EtatVolume, gestes: GestesPanneau) =
    if (e.shizuku == EtatShizuku.PAS_LANCE) BoutonTexte("Ouvrir Shizuku", Modifier.fillMaxWidth(), principal = true, action = gestes.ouvrirShizuku)
    else BoutonTexte("Ouvrir les réglages", Modifier.fillMaxWidth(), principal = true, action = gestes.ouvrirReglages)

// --- Lignes

@Composable
private fun Lignes(e: EtatVolume, generalSeul: Boolean, tiroir: Boolean, ouvrirTiroir: (Boolean) -> Unit, gestes: GestesPanneau) = Column(
    Modifier
        .width((LocalConfiguration.current.screenWidthDp * 100f / e.style.taille - 24f).coerceAtMost(360f).dp)
        .carte(e.style.opacite)
        .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        BoutonSonnerie(e, 44.dp) { ouvrirTiroir(!tiroir) }
        BarreNiveau(Flux.MULTIMEDIA, e, gestes, Modifier.weight(1f), epaisseur = 40.dp)
        if (!generalSeul) BoutonSortieGenerale(e, gestes, 44.dp)
    }
    if (tiroir) ChoixSonnerie(e, gestes)
    if (generalSeul) return@Column
    if (e.applis.isNotEmpty()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(LocalHabillage.current.piste))
        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            e.applis.forEach { LigneSon(it, e, gestes) }
        }
    }
    phraseShizuku(e)?.let {
        Phrase(it)
        BoutonShizuku(e, gestes)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        BoutonSousTitres(e, gestes)
        BoutonIcone(Icones.Reglages, "Tous les réglages du son") { gestes.aller(Page.Complet) }
    }
}

/** Icône, curseur, muet et sortie d'une appli, sur une ligne ; aussi dans le grand panneau. */
@Composable
internal fun LigneSon(a: AppliSon, e: EtatVolume, gestes: GestesPanneau) = Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val r = e.reglages.pour(a.paquet)
    IconeAppli(a, r.muet, 40.dp) { gestes.aller(Page.Appli(a)) }
    BarreAppli(a, r, gestes, Modifier.weight(1f), epaisseur = 30.dp)
    BoutonMuet(a, r, gestes, 44.dp)
    BoutonSortie(a, r, e, gestes, 44.dp)
}

// --- Morceaux communs

@Composable
internal fun BarreNiveau(flux: Flux, e: EtatVolume, gestes: GestesPanneau, modifier: Modifier = Modifier, hauteur: Dp? = null, epaisseur: Dp = 44.dp) {
    val n = e.son.niveau(flux)
    BarreVolume(n.fraction, Icones.de(flux), "Volume ${flux.nom}", modifier, hauteur, epaisseur) { gestes.niveau(flux, n.cran(it)) }
}

/** Toucher au curseur rend le son : c'est ce qu'on attend en le bougeant. */
@Composable
internal fun BarreAppli(a: AppliSon, r: ReglageAppli, gestes: GestesPanneau, modifier: Modifier = Modifier, hauteur: Dp? = null, epaisseur: Dp = 44.dp) =
    BarreVolume(r.volume, if (r.muet) Icones.Muet else Icones.Son, "Volume de ${a.nom}", modifier, hauteur, epaisseur, attenuee = r.muet) { v ->
        gestes.appli(a.paquet) { it.copy(volume = v, muet = false) }
    }

@Composable
internal fun BoutonMuet(a: AppliSon, r: ReglageAppli, gestes: GestesPanneau, largeur: Dp = 48.dp) =
    BoutonIcone(Icones.Muet, if (r.muet) "Rendre le son à ${a.nom}" else "Couper ${a.nom}", actif = r.muet, largeur = largeur) {
        gestes.appli(a.paquet) { it.copy(muet = !it.muet) }
    }

@Composable
private fun BoutonSortie(a: AppliSon, r: ReglageAppli, e: EtatVolume, gestes: GestesPanneau, largeur: Dp = 48.dp) {
    // Un appui passe au choix suivant (« comme le reste », chaque sortie, puis PC s'il est relié) et boucle ;
    // l'icône de l'appli ouvre le détail.
    val actuelle = r.sortieAppli()
    val choix = choixSortie(e.sorties.map { it.genre }, e.pcDisponible)
    BoutonIcone(iconeSortie(actuelle, e), "Sortie de ${a.nom} : ${nomSortie(actuelle, e)}. Toucher pour la suivante", largeur = largeur) {
        gestes.appli(a.paquet) { it.avecSortie(actuelle.suivante(choix)) }
    }
}

/** Nom lisible d'un choix de sortie par appli. */
internal fun nomSortie(choix: SortieAppli, e: EtatVolume): String = when (choix) {
    SortieAppli.Auto -> "comme le reste (${e.sortieGenerale?.nom ?: "auto"})"
    is SortieAppli.Appareil -> e.sorties.firstOrNull { it.genre == choix.genre }?.nom ?: choix.genre.name.lowercase()
    SortieAppli.Pc -> "PC (OpenDesk)"
}

/** Icône d'un choix de sortie par appli. */
internal fun iconeSortie(choix: SortieAppli, e: EtatVolume): ImageVector = when (choix) {
    SortieAppli.Auto -> Icones.de(e.sortieGenerale?.genre)
    is SortieAppli.Appareil -> Icones.de(choix.genre)
    SortieAppli.Pc -> Icones.Pc
}

@Composable
private fun BoutonSortieGenerale(e: EtatVolume, gestes: GestesPanneau, largeur: Dp = 48.dp) =
    // Avec au moins deux sorties, un appui passe à la suivante et boucle ; sinon il ouvre de quoi en associer une.
    BoutonIcone(Icones.de(e.sortieGenerale?.genre), "Lecture audio sur : ${e.sortieGenerale?.nom ?: "inconnue"}. Toucher pour la suivante", largeur = largeur) {
        val i = e.sorties.indexOfFirst { it.genre == e.sortieGenerale?.genre }
        if (e.sorties.size >= 2 && i >= 0) gestes.sortieGenerale(e.sorties[(i + 1) % e.sorties.size]) else gestes.aller(Page.Sortie)
    }

@Composable
private fun BoutonSonnerie(e: EtatVolume, hauteur: Dp, action: () -> Unit) = BoutonIcone(
    if (e.son.nePasDeranger) Icones.NePasDeranger else Icones.de(e.son.sonnerie),
    "Mode sonnerie : " + if (e.son.nePasDeranger) "Ne pas déranger" else e.son.sonnerie.nom,
    largeur = if (hauteur > 48.dp) 48.dp else 44.dp,
    hauteur = hauteur,
    action = action,
)

@Composable
private fun BoutonSousTitres(e: EtatVolume, gestes: GestesPanneau) {
    val actifs = e.son.sousTitres ?: return
    BoutonIcone(Icones.SousTitres, if (actifs) "Couper les sous-titres instantanés" else "Activer les sous-titres instantanés", actif = actifs) { gestes.sousTitres(!actifs) }
}

private const val LARGEUR_COLONNE = 74

/** Boutons, marges et barres système autour du curseur vertical : il se raccourcit quand le téléphone est tourné. */
private const val AUTOUR_DU_CURSEUR = 290f
