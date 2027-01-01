package com.phasma.volume.panneau

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.phasma.volume.diagnostic.GenreSortie
import com.phasma.volume.moteur.AppliSon
import com.phasma.volume.moteur.EtatVolume
import com.phasma.volume.moteur.Flux
import com.phasma.volume.moteur.ReglageAppli
import com.phasma.volume.moteur.SortieAppli
import com.phasma.volume.moteur.avecSortie
import com.phasma.volume.moteur.sortieAppli
import com.phasma.volume.style.LocalHabillage

/** Les feuilles qui montent du bas de l'écran : tous les réglages, une appli, ou la sortie du son. */
@Composable
internal fun FeuilleVolume(page: Page, e: EtatVolume, sonSpatial: Boolean, barreNavigation: Int, gestes: GestesPanneau) = CadreStyle(e) {
    val bas = with(LocalDensity.current) { barreNavigation.toDp() } + 12.dp
    val haut = LocalConfiguration.current.screenHeightDp * 100f / e.style.taille
    val rayon = LocalHabillage.current.rayon
    Column(
        Modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .carte(e.style.opacite.coerceAtLeast(90), RoundedCornerShape(topStart = rayon, topEnd = rayon))
            .heightIn(max = (haut * 0.92f).dp)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.clickable(role = Role.Button, onClickLabel = "Fermer", onClick = gestes.fermer).semantics { contentDescription = "Fermer" }.padding(horizontal = 30.dp, vertical = 12.dp),
        ) { Box(Modifier.size(36.dp, 4.dp).background(LocalHabillage.current.discret, CircleShape)) }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (page) {
                Page.Complet -> Complet(e, sonSpatial, gestes)
                Page.Sortie -> Sortie(e, gestes)
                is Page.Appli -> Appli(page.appli, e, gestes)
                Page.Petit -> Unit
            }
            e.avisSon?.let { Phrase(it) }
        }
        // Toujours visible, même quand la liste défile.
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = bas), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Bas(page, gestes) }
    }
}

@Composable
private fun RowScope.Bas(page: Page, gestes: GestesPanneau) {
    if (page == Page.Complet) {
        BoutonTexte("Paramètres", Modifier.weight(1f), action = gestes.ouvrirSonAndroid)
        BoutonTexte("Style", Modifier.weight(1f), action = gestes.ouvrirReglages)
    }
    if (page is Page.Appli) BoutonTexte("Par défaut", Modifier.weight(1f)) { gestes.appli(page.appli.paquet) { ReglageAppli() } }
    BoutonTexte("Terminé", Modifier.weight(1f), principal = true, action = gestes.fermer)
}

@Composable
private fun ColumnScope.Complet(e: EtatVolume, sonSpatial: Boolean, gestes: GestesPanneau) {
    Titre("Son et vibreur", 26)
    ChoixSonnerie(e, gestes)
    LigneAction(Icones.de(e.sortieGenerale?.genre), "Lecture audio sur", e.sortieGenerale?.nom ?: "Inconnue") { gestes.aller(Page.Sortie) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Flux.entries.forEach { f ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Legende(f.nom, Modifier.width(106.dp), lignes = 1)
                BarreNiveau(f, e, gestes, Modifier.weight(1f), epaisseur = 32.dp)
            }
        }
    }
    val phrase = phraseShizuku(e)
    if (e.applis.isNotEmpty() || phrase != null) {
        Titre("Applis en lecture")
        phrase?.let {
            Phrase(it)
            BoutonShizuku(e, gestes)
        }
        e.applis.forEach { LigneSon(it, e, gestes) }
        AvisSorties(e, gestes)
    }
    Titre("Autres réglages")
    val sousTitres = e.son.sousTitres
    // Contrôle du bruit et son spatial n'existent que dans le panneau d'Android, qui les montre selon les écouteurs.
    val bluetooth = e.sorties.any { it.genre == GenreSortie.BLUETOOTH }
    if (sousTitres != null || sonSpatial || bluetooth) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (sousTitres != null) Tuile(Icones.SousTitres, "Sous-titres instantanés", if (sousTitres) "Activés" else "Désactivés", sousTitres) { gestes.sousTitres(!sousTitres) }
            if (sonSpatial) Tuile(Icones.Spatial, "Son spatial", "Chez Android", false, gestes.ouvrirPanneauAndroid)
            if (bluetooth) Tuile(Icones.Bruit, "Contrôle du bruit", "Chez Android", false, gestes.ouvrirPanneauAndroid)
        }
    }
    LigneAction(Icones.Reglages, "Un réglage manque ?", "Panneau d'Android", gestes.ouvrirPanneauAndroid)
}

@Composable
private fun RowScope.Tuile(icone: ImageVector, nom: String, valeur: String, actif: Boolean, action: () -> Unit) {
    val h = LocalHabillage.current
    val couleur = if (actif) h.surAccent else h.encre
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .heightIn(min = 88.dp)
            .clip(RoundedCornerShape(h.rayonInterieur(16.dp)))
            .background(if (actif) h.accent else h.bouton)
            .clickable(role = Role.Button, onClick = action)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(icone, null, Modifier.size(20.dp), tint = couleur)
        Legende(nom, taille = 12, couleur = couleur, alignement = TextAlign.Center)
        Legende(valeur, taille = 12, couleur = if (actif) couleur else h.discret, alignement = TextAlign.Center)
    }
}

@Composable
private fun ColumnScope.Appli(a: AppliSon, e: EtatVolume, gestes: GestesPanneau) {
    val r = e.reglages.pour(a.paquet)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconeAppli(a, attenuee = false)
        Titre(a.nom, 24)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BarreAppli(a, r, gestes, Modifier.weight(1f), epaisseur = 40.dp)
        BoutonMuet(a, r, gestes)
    }
    Titre("Sortie du son")
    Column {
        val actuelle = r.sortieAppli()
        fun choisir(choix: SortieAppli) = gestes.appli(a.paquet) { it.avecSortie(choix) }
        Option("Comme le reste", e.sortieGenerale?.let { "Suit la sortie générale : ${it.nom}" } ?: "Suit la sortie générale", actuelle == SortieAppli.Auto) { choisir(SortieAppli.Auto) }
        e.sorties.forEach { s -> Option(s.nom, "Toujours sur cette sortie", actuelle == SortieAppli.Appareil(s.genre)) { choisir(SortieAppli.Appareil(s.genre)) } }
        // PC : OpenDesk capte l'appli et l'envoie au PC ; elle est muette sur le téléphone (sortie exclusive).
        if (e.pcDisponible) Option("PC (OpenDesk)", "Envoyée à ton PC, muette sur le téléphone", actuelle == SortieAppli.Pc) { choisir(SortieAppli.Pc) }
        // Une sortie matérielle mémorisée mais débranchée : le dire plutôt que de ne rien cocher.
        (actuelle as? SortieAppli.Appareil)?.genre?.takeIf { g -> e.sorties.none { it.genre == g } }?.let { Option(it.nomCourt, "Débranchée, reprise à son retour", true) {} }
    }
    AvisSorties(e, gestes)
    if (e.reglages.sonsSimultanes) {
        Bascule("Jouer avec les autres applis", "Coupé : elle met les autres en pause", !r.exclusive) { oui -> gestes.appli(a.paquet) { it.copy(exclusive = !oui) } }
    } else {
        Bascule("Laisser plusieurs applis jouer ensemble", "Pour toutes les applis, sauf appels et sonneries", false, gestes.sonsSimultanes)
    }
}

@Composable
private fun AvisSorties(e: EtatVolume, gestes: GestesPanneau) {
    e.avisSorties?.let { Phrase(it) }
    e.capturePar?.let { nom ->
        BoutonTexte("Libérer le son", Modifier.fillMaxWidth(), action = gestes.libererSon)
        Phrase("Arrête la capture de $nom, qui devra peut-être se reconnecter.")
    }
}

@Composable
private fun ColumnScope.Sortie(e: EtatVolume, gestes: GestesPanneau) {
    Titre("Lecture audio sur", 24)
    Column {
        e.sorties.forEach { s ->
            Option(s.nom, if (s.genre == GenreSortie.TELEPHONE) "Ce téléphone" else s.genre.nomCourt, s == e.sortieGenerale) { gestes.sortieGenerale(s) }
        }
    }
    LigneAction(Icones.Bluetooth, "Un appareil manque ?", "Associer un appareil", gestes.ouvrirBluetooth)
}

private val GenreSortie.nomCourt: String
    get() = when (this) {
        GenreSortie.TELEPHONE -> "Haut-parleur"
        GenreSortie.BLUETOOTH -> "Bluetooth"
        GenreSortie.FILAIRE -> "Casque filaire"
        GenreSortie.USB -> "USB"
    }

@Composable
private fun Option(nom: String, detail: String, choisie: Boolean, action: () -> Unit) {
    val h = LocalHabillage.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).selectable(choisie, role = Role.RadioButton, onClick = action),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(22.dp).border(2.dp, if (choisie) h.accent else h.discret, CircleShape), contentAlignment = Alignment.Center) {
            if (choisie) Box(Modifier.size(10.dp).background(h.accent, CircleShape))
        }
        Column(Modifier.weight(1f)) {
            Legende(nom, taille = 15, lignes = 1)
            Legende(detail, taille = 12, couleur = h.discret, lignes = 2)
        }
    }
}

@Composable
private fun Bascule(nom: String, detail: String, active: Boolean, changer: (Boolean) -> Unit) {
    val h = LocalHabillage.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).toggleable(active, role = Role.Switch, onValueChange = changer),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Legende(nom, taille = 15)
            Legende(detail, taille = 12, couleur = h.discret)
        }
        Box(
            Modifier.size(50.dp, 30.dp).background(if (active) h.accent else h.piste, CircleShape).padding(4.dp),
            contentAlignment = if (active) Alignment.CenterEnd else Alignment.CenterStart,
        ) { Box(Modifier.size(22.dp).background(if (active) h.surAccent else h.encre, CircleShape)) }
    }
}
