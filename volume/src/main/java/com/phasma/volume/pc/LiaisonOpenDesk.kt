package com.phasma.volume.pc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.opendesk.client.bridge.IOpenDeskRouting

/**
 * Liaison au service de routage exporté par OpenDesk (appli séparée). PHASMA ne capte rien : il
 * signale seulement quelles applis envoyer au PC, et OpenDesk s'occupe de la capture et du réseau.
 *
 * OpenDesk ne laisse que le paquet « com.phasma.volume » piloter ce service : appelé depuis le
 * launcher (« com.phasma.launcher »), chaque appel lève une SecurityException, et le PC reste
 * indisponible. Toute erreur (service mort, appelant refusé) retombe proprement sur « PC indisponible ».
 */
class LiaisonOpenDesk(private val contexte: Context) {

    /** Ce que PHASMA sait du PC : relié ou non, et les applis déjà envoyées. */
    data class EtatPc(val disponible: Boolean = false, val applis: Set<String> = emptySet())

    private val _etat = MutableStateFlow(EtatPc())
    val etat: StateFlow<EtatPc> = _etat.asStateFlow()

    @Volatile private var service: IOpenDeskRouting? = null
    private var lie = false

    private val connexion = object : ServiceConnection {
        override fun onServiceConnected(nom: ComponentName?, binder: IBinder?) {
            service = IOpenDeskRouting.Stub.asInterface(binder)
            rafraichir()
        }

        override fun onServiceDisconnected(nom: ComponentName?) = perdu()
        override fun onBindingDied(nom: ComponentName?) = perdu()
        override fun onNullBinding(nom: ComponentName?) = perdu()
    }

    /** Se lie au service (le démarre au besoin). Sans effet si déjà lié ; OpenDesk absent : reste indisponible. */
    fun lier() {
        if (lie) return
        val intent = Intent(ACTION).setPackage(PAQUET)
        lie = try {
            contexte.bindService(intent, connexion, Context.BIND_AUTO_CREATE)
        } catch (e: SecurityException) {
            false
        }
        if (!lie) {
            runCatching { contexte.unbindService(connexion) }
            indisponible()
        }
    }

    fun delier() {
        if (!lie) return
        runCatching { contexte.unbindService(connexion) }
        lie = false
        service = null
        indisponible()
    }

    /** Relit la disponibilité et la liste des applis sur le PC. */
    fun rafraichir() {
        val s = service ?: return
        _etat.value = try {
            val dispo = s.pcAvailable()
            EtatPc(dispo, if (dispo) s.currentPcApps().orEmpty().filterNotNull().toSet() else emptySet())
        } catch (e: Exception) {
            Log.w(TAG, "OpenDesk indisponible", e)
            EtatPc()
        }
    }

    /** Remplace l'ensemble des applis envoyées au PC ; erreur ⇒ PC indisponible. */
    fun definirApplis(paquets: Set<String>) {
        val s = service ?: return
        try {
            s.setPcApps(paquets.toList())
            rafraichir()
        } catch (e: Exception) {
            Log.w(TAG, "setPcApps refusé", e)
            indisponible()
        }
    }

    private fun perdu() {
        service = null
        indisponible()
    }

    private fun indisponible() {
        _etat.value = EtatPc()
    }

    private companion object {
        const val TAG = "LiaisonOpenDesk"
        const val PAQUET = "org.opendesk.client"
        const val ACTION = "org.opendesk.client.ROUTING"
    }
}
