package com.phasma.volume.panneau

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phasma.volume.moteur.AppliSon
import com.phasma.volume.moteur.EtatVolume
import com.phasma.volume.moteur.ModeSonnerie
import com.phasma.volume.style.LocalHabillage

/** Fond d'un morceau du panneau : couleur, bordure et trame de points du style. */
@Composable
internal fun Modifier.carte(opacite: Int, forme: RoundedCornerShape = RoundedCornerShape(LocalHabillage.current.rayon)): Modifier {
    val h = LocalHabillage.current
    val points = Color.White.copy(alpha = 0.07f)
    return clip(forme)
        .background(h.fond.copy(alpha = h.fond.alpha * opacite / 100f))
        .then(if (h.ligne != null) Modifier.border(1.dp, h.ligne, forme) else Modifier)
        .then(
            if (!h.trame) Modifier else Modifier.drawBehind {
                val pas = 7.dp.toPx()
                var y = pas / 2
                while (y < size.height) {
                    var x = pas / 2
                    while (x < size.width) {
                        drawCircle(points, 1.dp.toPx() * 0.6f, Offset(x, y))
                        x += pas
                    }
                    y += pas
                }
            },
        )
}

/** Petit texte, dans la police de légende du style. */
@Composable
internal fun Legende(texte: String, modifier: Modifier = Modifier, taille: Int = 14, couleur: Color = LocalHabillage.current.encre, lignes: Int = 3, alignement: TextAlign? = null) {
    val h = LocalHabillage.current
    val corps = if (h.capitales) taille - 1 else taille
    Text(
        if (h.capitales) texte.uppercase() else texte,
        modifier,
        color = couleur,
        fontFamily = h.legende,
        fontSize = corps.sp,
        lineHeight = (corps * 1.3f).sp,
        textAlign = alignement,
        maxLines = lignes,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Phrase à lire : jamais en capitales. */
@Composable
internal fun Phrase(texte: String) {
    val h = LocalHabillage.current
    Text(texte, color = h.discret, fontSize = 13.sp, lineHeight = 17.sp)
}

@Composable
internal fun Titre(texte: String, taille: Int = 20) {
    val h = LocalHabillage.current
    Text(texte, Modifier.semantics { heading() }, color = h.encre, fontFamily = h.titre, fontWeight = h.graisse, fontSize = taille.sp, lineHeight = (taille * 1.2f).sp)
}

@Composable
internal fun BoutonIcone(icone: ImageVector, description: String, modifier: Modifier = Modifier, actif: Boolean = false, largeur: Dp = 48.dp, hauteur: Dp = 44.dp, action: () -> Unit) {
    val h = LocalHabillage.current
    Box(
        modifier
            .size(largeur, hauteur)
            .clip(RoundedCornerShape(h.rayonInterieur(22.dp)))
            .background(if (actif) h.accent else h.bouton)
            .clickable(role = Role.Button, onClick = action)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Icon(icone, null, Modifier.size(22.dp), tint = if (actif) h.surAccent else h.encre) }
}

@Composable
internal fun BoutonTexte(texte: String, modifier: Modifier = Modifier, principal: Boolean = false, action: () -> Unit) {
    val h = LocalHabillage.current
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(h.rayonInterieur(24.dp)))
            .background(if (principal) h.accent else h.bouton)
            .clickable(role = Role.Button, onClick = action)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Legende(texte, couleur = if (principal) h.surAccent else h.encre, alignement = TextAlign.Center) }
}

/** Ligne qui mène ailleurs : petite légende, valeur, chevron. */
@Composable
internal fun LigneAction(icone: ImageVector, legende: String, valeur: String, action: () -> Unit) {
    val h = LocalHabillage.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(h.rayonInterieur(18.dp)))
            .background(h.bouton)
            .clickable(role = Role.Button, onClick = action)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icone, null, Modifier.size(22.dp), tint = h.encre)
        Column(Modifier.weight(1f)) {
            Legende(legende, taille = 12, couleur = h.discret, lignes = 1)
            Legende(valeur, taille = 15, lignes = 1)
        }
        Icon(Icones.Suite, null, Modifier.size(18.dp), tint = h.discret)
    }
}

/** L'icône tient lieu de nom à l'écran ; le nom reste lu par TalkBack. */
@Composable
internal fun IconeAppli(appli: AppliSon, attenuee: Boolean, taille: Dp = 44.dp, action: (() -> Unit)? = null) = Box(
    Modifier
        .size(taille)
        .clip(RoundedCornerShape(taille * 0.28f))
        .then(if (action == null) Modifier else Modifier.clickable(role = Role.Button, onClick = action))
        .semantics { contentDescription = if (action == null) appli.nom else "Réglages de ${appli.nom}" }
        .alpha(if (attenuee) 0.4f else 1f),
    contentAlignment = Alignment.Center,
) {
    val h = LocalHabillage.current
    if (appli.icone != null) {
        Image(appli.icone.asImageBitmap(), contentDescription = null, modifier = Modifier.size(taille))
    } else {
        Box(Modifier.size(taille).background(h.bouton), contentAlignment = Alignment.Center) { Icon(Icones.Note, null, Modifier.size(taille * 0.55f), tint = h.encre) }
    }
}

/** Sonnerie, Vibreur, Silence, puis Ne pas déranger, qui s'ajoute au mode choisi. */
@Composable
internal fun ChoixSonnerie(e: EtatVolume, gestes: GestesPanneau) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    ModeSonnerie.entries.forEach { m -> Segment(Icones.de(m), m.nom, m == e.son.sonnerie) { gestes.sonnerie(m) } }
    Segment(Icones.NePasDeranger, "Ne pas dér.", e.son.nePasDeranger, "Ne pas déranger") { gestes.nePasDeranger(!e.son.nePasDeranger) }
}

@Composable
private fun RowScope.Segment(icone: ImageVector, nom: String, actif: Boolean, description: String = nom, action: () -> Unit) {
    val h = LocalHabillage.current
    val couleur = if (actif) h.surAccent else h.encre
    Column(
        Modifier
            .weight(1f)
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(h.rayonInterieur(16.dp)))
            .background(if (actif) h.accent else h.bouton)
            .clickable(role = Role.Button, onClick = action)
            .semantics(mergeDescendants = true) { contentDescription = description; selected = actif }
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Icon(icone, null, Modifier.size(20.dp), tint = couleur)
        Legende(nom, taille = 12, couleur = couleur, lignes = 1)
    }
}

/** Le même choix en liste, à côté de la colonne principale. */
@Composable
internal fun TiroirSonnerie(e: EtatVolume, gestes: GestesPanneau, choisi: () -> Unit) = Column(
    Modifier.width(200.dp).carte(e.style.opacite).padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    ModeSonnerie.entries.forEach { m ->
        LigneTiroir(Icones.de(m), if (m == ModeSonnerie.SILENCE) "Couper le son" else m.nom, m == e.son.sonnerie) { gestes.sonnerie(m); choisi() }
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).background(LocalHabillage.current.piste).size(1.dp))
    LigneTiroir(Icones.NePasDeranger, "Ne pas déranger", e.son.nePasDeranger) { gestes.nePasDeranger(!e.son.nePasDeranger) }
}

@Composable
private fun LigneTiroir(icone: ImageVector, nom: String, actif: Boolean, action: () -> Unit) {
    val h = LocalHabillage.current
    val couleur = if (actif) h.surAccent else h.encre
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(h.rayonInterieur(22.dp)))
            .background(if (actif) h.accent else h.bouton)
            .clickable(role = Role.Button, onClick = action)
            .semantics { selected = actif }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icone, null, Modifier.size(22.dp), tint = couleur)
        Legende(nom, couleur = couleur, lignes = 1)
    }
}
