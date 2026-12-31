package com.phasma.volume.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as Teinte
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.volume.diagnostic.Resultat
import com.phasma.volume.lien.EtatShizuku

/** Écran de test de l'étape 0 : volontairement brut, il sera remplacé par le vrai panneau. */
class ActiviteLabo : ComponentActivity() {
    private val modele: LaboViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Fond toujours sombre : icônes des barres claires quel que soit le thème du téléphone.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val etat by modele.etat.collectAsStateWithLifecycle()
                EcranLabo(etat, modele, ::copier, ::partager, ::ouvrirShizuku)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        modele.rafraichir()
    }

    private fun ouvrirShizuku() {
        packageManager.getLaunchIntentForPackage(InstallationShizuku.PAQUET)?.let(::startActivity)
    }

    private fun copier() {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("rapport", modele.rapport()))
    }

    private fun partager() {
        val envoi = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, modele.rapport())
        startActivity(Intent.createChooser(envoi, null))
    }
}

@Composable
private fun EcranLabo(e: EtatLabo, m: LaboViewModel, copier: () -> Unit, partager: () -> Unit, ouvrirShizuku: () -> Unit) {
    val bandeau = remember { SnackbarHostState() }
    LaunchedEffect(e.message) {
        e.message?.let {
            bandeau.showSnackbar(it, withDismissAction = true, duration = SnackbarDuration.Long)
            // Après seulement : vider le message relance cet effet, ce qui fermerait le bandeau.
            m.messageLu()
        }
    }
    Scaffold(Modifier.fillMaxSize(), snackbarHost = { SnackbarHost(bandeau) }) { marges ->
        LazyColumn(
            Modifier.padding(marges),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("Étape 0 : que permet ce téléphone ?", style = MaterialTheme.typography.headlineSmall)
                if (e.occupe) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            item { CarteConnexion(e, m, ouvrirShizuku) }
            item { CarteSon(e, m) }
            if (e.lien != null) {
                item { CarteApplis(e, m) }
                Groupe.entries.forEach { g ->
                    item("groupe ${g.name}") {
                        Text(g.titre, style = MaterialTheme.typography.titleLarge)
                        if (g.aide.isNotEmpty()) Text(g.aide, style = MaterialTheme.typography.bodySmall)
                        if (g == Groupe.SORTIES) {
                            Text(
                                "Méthode active : ${e.methodeEnsemble?.titre ?: "aucune"}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    items(Essai.entries.filter { it.groupe == g }, key = { it.name }) { CarteEssai(it, e, m) }
                }
            }
            item {
                Cadre("Rapport") {
                    Text("Copie-le ou partage-le dans la conversation. Il ne contient ni adresse Bluetooth complète, ni ce que tu écoutes.")
                    Boutons {
                        Button(copier) { Text("Copier") }
                        OutlinedButton(partager) { Text("Partager") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CarteConnexion(e: EtatLabo, m: LaboViewModel, ouvrirShizuku: () -> Unit) = Cadre("Shizuku") {
    Text(
        when {
            e.lien != null -> "Connecté (${e.lien})."
            e.shizuku == EtatShizuku.PAS_INSTALLE -> "Shizuku n'est pas installé. Son APK officiel (13.6.0) est inclus ici : touche Installer, puis confirme."
            e.shizuku == EtatShizuku.PAS_LANCE -> "Shizuku n'est pas actif : ouvre-le et touche Démarrer (à refaire après chaque redémarrage du téléphone)."
            e.shizuku == EtatShizuku.PAS_AUTORISE -> "Shizuku est actif, mais n'a pas encore autorisé cette appli."
            else -> "Connexion en cours, jusqu'à 30 secondes…"
        },
    )
    e.erreurLien?.takeIf { e.lien == null }?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    e.telephone.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
    Boutons {
        if (e.shizuku == EtatShizuku.PAS_INSTALLE) Button({ m.installerShizuku() }, enabled = !e.occupe) { Text("Installer Shizuku") }
        if (e.shizuku == EtatShizuku.PAS_LANCE) Button(ouvrirShizuku) { Text("Ouvrir Shizuku") }
        if (e.lien == null && e.shizuku == EtatShizuku.PAS_AUTORISE) Button(m::autoriser) { Text("Autoriser") }
        if (e.lien == null) OutlinedButton({ m.rafraichir() }, enabled = !e.occupe) { Text("Réessayer") }
        if (e.lien != null) OutlinedButton({ m.toutRemettre() }, enabled = !e.occupe) { Text("Tout remettre par défaut") }
    }
}

@Composable
private fun CarteSon(e: EtatLabo, m: LaboViewModel) = Cadre("Son de test") {
    Text("Un son continu joué par cette appli. Il peut servir de B : contrairement à une vidéo, il continue pendant que tu es ici. Android 17 le coupe dès que tu changes d'appli.")
    Text("État : ${e.sonDeTest}", style = MaterialTheme.typography.bodySmall)
    Boutons {
        OutlinedButton(m::jouerSonDeTest) { Text("Jouer") }
        OutlinedButton(m::arreterSonDeTest) { Text("Arrêter") }
    }
}

@Composable
private fun CarteApplis(e: EtatLabo, m: LaboViewModel) = Cadre("Tes deux applis") {
    Text(
        "Fais jouer chacune quelques secondes, puis reviens : elles apparaissent ici. " +
            "A continue en arrière-plan (Deezer), B est l'autre (Instagram).",
    )
    if (e.applis.isEmpty()) Text("Aucune appli entendue pour l'instant.", color = MaterialTheme.colorScheme.error)
    ChoixAppli("A", e.applis, e.a, m::choisirA)
    ChoixAppli("B", e.applis, e.b, m::choisirB)
    Boutons {
        OutlinedButton({ m.rafraichir() }, enabled = !e.occupe) { Text("Actualiser la liste") }
    }
}

@Composable
private fun ChoixAppli(lettre: String, applis: List<Appli>, choisie: Appli?, choisir: (Appli) -> Unit) = Boutons {
    applis.forEach { a -> FilterChip(a.uid == choisie?.uid, { choisir(a) }, { Text("$lettre : ${a.nom}") }) }
}

@Composable
private fun CarteEssai(essai: Essai, e: EtatLabo, m: LaboViewModel) {
    fun nommer(t: String) = t.replace(Regex("\\bA\\b"), e.a?.nom ?: "A").replace(Regex("\\bB\\b"), e.b?.nom ?: "B")
    Cadre(nommer(essai.titre)) {
        Text(nommer(essai.consigne))
        Boutons {
            Button({ m.lancer(essai) }, enabled = !e.occupe) { Text(if (e.resultats[essai] == null) "Lancer" else "Relancer") }
            if (essai.enDeuxTemps && e.enCours == essai) Button({ m.verifier(essai) }, enabled = !e.occupe) { Text("Vérifier") }
        }
        e.resultats[essai]?.let { r -> VueResultat(r, nommer(essai.question)) { m.repondre(essai, it) } }
    }
}

@Composable
private fun VueResultat(r: Resultat, question: String, repondre: (Boolean) -> Unit) {
    val couleur = when {
        r.conclusion == "MARCHE" -> Teinte(0xFF7BD88F)
        r.conclusion.startsWith("NE MARCHE PAS") -> MaterialTheme.colorScheme.error
        else -> Teinte(0xFFFFC857)
    }
    Text(r.conclusion, color = couleur, style = MaterialTheme.typography.titleMedium)
    Text(r.detail, style = MaterialTheme.typography.bodySmall)
    r.erreur?.let { Text("Erreur : $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    r.journal.forEach { Text(it, style = MaterialTheme.typography.labelSmall) }
    Text(question)
    Boutons {
        FilterChip(r.entendu == true, { repondre(true) }, { Text("Oui") })
        FilterChip(r.entendu == false, { repondre(false) }, { Text("Non") })
    }
}

@Composable
private fun Cadre(titre: String, contenu: @Composable ColumnScope.() -> Unit) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(titre, style = MaterialTheme.typography.titleMedium)
        contenu()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Boutons(contenu: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { contenu() }
