package com.phasma.volume.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * Installe l'APK officiel de Shizuku embarqué dans l'appli (voir `telechargerShizuku` dans
 * build.gradle.kts). Android demande la confirmation ; rien ne se fait sans elle.
 */
internal object InstallationShizuku {
    const val PAQUET = "moe.shizuku.privileged.api"
    private const val FICHIER = "shizuku.apk"

    private val _resultat = MutableStateFlow<String?>(null)

    /** Dernier résultat à montrer ; vidé par [lu]. */
    val resultat: StateFlow<String?> = _resultat

    fun lu() {
        _resultat.value = null
    }

    internal fun terminer(message: String) {
        _resultat.value = message
    }

    suspend fun installer(contexte: Context) = withContext(Dispatchers.IO) {
        val installateur = contexte.packageManager.packageInstaller
        val parametres = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        parametres.setAppPackageName(PAQUET)
        val id = installateur.createSession(parametres)
        try {
            installateur.openSession(id).use { session ->
                contexte.assets.open(FICHIER).use { source ->
                    session.openWrite(FICHIER, 0, -1).use { cible ->
                        source.copyTo(cible)
                        session.fsync(cible)
                    }
                }
                val retour = Intent(contexte, SuiviInstallation::class.java)
                // Modifiable : Android y ajoute l'état et la demande de confirmation.
                val drapeaux = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                session.commit(PendingIntent.getBroadcast(contexte, id, retour, drapeaux).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installateur.abandonSession(id) }
            throw e
        }
    }
}

/** Reçoit la suite de l'installation : confirmation à afficher, puis résultat. */
class SuiviInstallation : BroadcastReceiver() {
    override fun onReceive(contexte: Context, intent: Intent) {
        when (val etat = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { contexte.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            PackageInstaller.STATUS_SUCCESS -> InstallationShizuku.terminer("Shizuku est installé. Ouvre-le pour le démarrer.")
            PackageInstaller.STATUS_FAILURE_ABORTED -> InstallationShizuku.terminer("Installation de Shizuku annulée.")
            else -> InstallationShizuku.terminer(
                "Shizuku n'a pas pu être installé (code $etat) : ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}",
            )
        }
    }
}
