package com.phasma.volume.reglages

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.volume.lien.EtatShizuku
import com.phasma.volume.lien.PAQUET_SHIZUKU
import com.phasma.volume.moteur.EtatVolume
import com.phasma.volume.moteur.MoteurVolume
import com.phasma.volume.moteur.ReglageAppli
import com.phasma.volume.panneau.ServicePanneau
import com.phasma.volume.style.Habiller

/**
 * Réglages du son par application, communs à PHASMA et à l'appli seule. L'hôte fournit le thème, le
 * défilement et la façon d'installer Shizuku.
 */
@Composable
fun EcranVolume(installerShizuku: () -> Unit, modifier: Modifier = Modifier) {
    val contexte = LocalContext.current
    val moteur = remember { MoteurVolume.obtenir(contexte) }
    val e by moteur.etat.collectAsStateWithLifecycle()
    var serviceActif by remember { mutableStateOf(panneauAutorise(contexte)) }
    var message by remember { mutableStateOf<String?>(null) }

    LifecycleResumeEffect(moteur) {
        serviceActif = panneauAutorise(contexte)
        moteur.reglagesOuverts = true
        onPauseOrDispose { moteur.reglagesOuverts = false }
    }

    Habiller(e.apparence) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CarteShizuku(e, moteur, installerShizuku) {
                contexte.packageManager.getLaunchIntentForPackage(PAQUET_SHIZUKU)?.let(contexte::startActivity)
            }
            Carte("Panneau de volume") {
                if (!serviceActif) {
                    Text("Pour remplacer le panneau d'Android, active « Panneau de volume PHASMA » dans les réglages d'accessibilité.")
                    Text(
                        "Si Android affiche « Paramètre restreint » : infos de l'appli, menu ⋮, « Autoriser les paramètres restreints », puis réessaie.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button({ contexte.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Ouvrir l'accessibilité") }
                } else {
                    Interrupteur("Utiliser ce panneau", "Coupé : les touches ouvrent celui d'Android.", e.reglages.panneauActif, moteur::activerPanneau)
                }
            }
            CarteStyle(e, moteur, peutEssayer = serviceActif)
            Carte("Sons simultanés") {
                Interrupteur(
                    "Laisser plusieurs applis jouer ensemble",
                    "Les appels, les sonneries et le guidage continuent de mettre les autres en pause.",
                    e.reglages.sonsSimultanes,
                    moteur::activerSonsSimultanes,
                )
                if (e.reglages.sonsSimultanes && !serviceActif) {
                    Text(
                        "Active aussi le panneau ci-dessus : sans lui, Android peut fermer l'appli en arrière-plan, et ce réglage s'arrête avec elle.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            CarteApplis(e, moteur)
            Carte("Remise à zéro") {
                Text("Rend tous les volumes et le partage du son à Android, et oublie les réglages par appli.")
                OutlinedButton({ moteur.toutRemettre { message = it } }) { Text("Tout remettre par défaut") }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun CarteShizuku(e: EtatVolume, moteur: MoteurVolume, installer: () -> Unit, ouvrir: () -> Unit) = Carte("Shizuku") {
    Text(
        when {
            e.connecte -> "Connecté : le volume par appli est disponible."
            e.shizuku == EtatShizuku.PAS_INSTALLE -> "Shizuku donne à l'appli les droits nécessaires, sans root. Sans lui, seul le volume général fonctionne."
            e.shizuku == EtatShizuku.PAS_LANCE -> "Shizuku est arrêté : ouvre-le et touche Démarrer, à refaire après chaque redémarrage du téléphone."
            e.shizuku == EtatShizuku.PAS_AUTORISE -> "Shizuku tourne, mais n'a pas encore autorisé cette appli."
            else -> "Connexion en cours…"
        },
    )
    e.erreur?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    if (!e.connecte) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (e.shizuku) {
                EtatShizuku.PAS_INSTALLE -> Button(installer) { Text("Installer Shizuku") }
                EtatShizuku.PAS_LANCE -> Button(ouvrir) { Text("Ouvrir Shizuku") }
                EtatShizuku.PAS_AUTORISE -> Button(moteur::autoriser) { Text("Autoriser") }
                EtatShizuku.PRET -> Unit
            }
            OutlinedButton({ moteur.rafraichir() }) { Text("Réessayer") }
        }
        GuideShizuku()
    }
}

/** Le pas à pas de la première configuration de Shizuku, sans root (Android le demande, PHASMA ne peut pas l'automatiser). */
@Composable
private fun GuideShizuku() = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text("Première configuration", style = MaterialTheme.typography.labelLarge)
    listOf(
        "1. Installe Shizuku (bouton ci-dessus) et connecte-toi à un Wi-Fi.",
        "2. Réglages d'Android → Options pour les développeurs → Débogage sans fil : active-le.",
        "3. Ouvre Shizuku → « Appairer un appareil avec un code », entre le code du débogage sans fil, puis touche Démarrer.",
        "4. Reviens ici et touche Autoriser.",
    ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
    Text(
        "Après un redémarrage, rouvre Shizuku et touche Démarrer, sur un Wi-Fi. Le panneau propose « Ouvrir Shizuku » " +
            "pour y aller vite. Astuce : dans les réglages de Shizuku, « Démarrer au démarrage » peut le lancer seul " +
            "quand tu rejoins ton Wi-Fi (non garanti sur Android 17).",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun CarteApplis(e: EtatVolume, moteur: MoteurVolume) = Carte("Applis qui jouent") {
    if (e.applis.isEmpty()) {
        Text(if (e.connecte) "Aucune appli ne joue en ce moment. Lance un son, puis reviens ici." else "La liste apparaît quand Shizuku est connecté.")
    }
    e.applis.forEach { a ->
        val r = e.reglages.pour(a.paquet)
        LigneAppli(a, r, e.sorties, e.pcDisponible) { changement -> moteur.regler(a.paquet, changement) }
        if (e.reglages.sonsSimultanes) {
            Interrupteur("${a.nom} joue seule", "Elle coupe les autres et se fait couper, comme sans PHASMA.", r.exclusive) { oui ->
                moteur.regler(a.paquet) { it.copy(exclusive = oui) }
            }
        }
    }
    e.avisSorties?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    e.capturePar?.let { nom ->
        OutlinedButton(moteur::libererSon) { Text("Libérer le son") }
        Text("Arrête la capture de $nom, qui devra peut-être se reconnecter.", style = MaterialTheme.typography.bodySmall)
    }
    if (e.reglages.applis.values.any { it.sortie != null }) {
        Text(
            "Pendant qu'une appli est envoyée ailleurs, les sons très courts (touches, certains jeux) peuvent la suivre. " +
                "Chaque sortie garde son propre niveau général.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
    val autres = e.reglages.applis.filterKeys { p -> e.applis.none { it.paquet == p } }
    if (autres.isNotEmpty()) {
        Text("Réglages gardés pour ${autres.size} autre(s) appli(s) : ils reviennent quand elles rejouent.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton({ autres.keys.forEach { p -> moteur.regler(p) { ReglageAppli() } } }) { Text("Les oublier") }
    }
}

@Composable
internal fun Interrupteur(titre: String, detail: String, actif: Boolean, changer: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(actif, role = Role.Switch, onValueChange = changer).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Column(Modifier.weight(1f)) {
        Text(titre)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(actif, onCheckedChange = null)
}

@Composable
internal fun Carte(titre: String, contenu: @Composable ColumnScope.() -> Unit) = Surface(
    Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(titre, style = MaterialTheme.typography.titleMedium)
        contenu()
    }
}

/** Le service d'accessibilité est-il activé dans les réglages d'Android ? */
private fun panneauAutorise(contexte: Context): Boolean {
    val nous = ComponentName(contexte, ServicePanneau::class.java)
    return Settings.Secure.getString(contexte.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == nous }
}
