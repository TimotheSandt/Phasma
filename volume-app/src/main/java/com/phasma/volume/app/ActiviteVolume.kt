package com.phasma.volume.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.phasma.volume.moteur.MoteurVolume
import com.phasma.volume.reglages.EcranVolume
import com.phasma.volume.style.ThemeVolume
import com.phasma.volume.style.fondClair
import kotlinx.coroutines.launch

/** Écran principal de l'appli seule : les réglages communs, et l'accès au diagnostic. */
class ActiviteVolume : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val moteur = MoteurVolume.obtenir(this)
        setContent {
            val apparence = moteur.etat.collectAsStateWithLifecycle().value.apparence
            val clair = fondClair(apparence)
            LaunchedEffect(clair) {
                val barre = if (clair) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
                enableEdgeToEdge(barre, barre)
            }
            ThemeVolume(apparence) {
                val installation by InstallationShizuku.resultat.collectAsStateWithLifecycle()
                Scaffold { marges ->
                    Column(
                        Modifier.padding(marges).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("PHASMA Volume", style = MaterialTheme.typography.headlineMedium)
                        installation?.let { Text(it) }
                        EcranVolume(installerShizuku = ::installerShizuku)
                        TextButton({ startActivity(Intent(this@ActiviteVolume, ActiviteLabo::class.java)) }) {
                            Text("Diagnostic du téléphone (étape 0)")
                        }
                    }
                }
            }
        }
    }

    private fun installerShizuku() {
        lifecycleScope.launch {
            runCatching { InstallationShizuku.installer(applicationContext) }
                .onFailure { InstallationShizuku.terminer("Installation impossible : ${it.message}") }
        }
    }
}
