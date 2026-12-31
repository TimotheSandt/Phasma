package com.phasma.volume.shell

import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.phasma.volume.IServiceAudio
import java.util.concurrent.FutureTask

/** Service lancé par Shizuku (`bindUserService`), créé par son nom de classe. */
class ServiceShizuku : IServiceAudio.Stub() {
    private val service: ServiceAudio by lazy {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            ServiceAudio(ContexteShell.creer())
        } else {
            val tache = FutureTask { ServiceAudio(ContexteShell.creer()) }
            Handler(Looper.getMainLooper()).post(tache)
            tache.get()
        }
    }

    override fun executer(commande: String): String {
        // Sinon Android croit que c'est l'appli, sans droits, qui agit : AudioPolicy vérifie
        // l'appelant du binder et non ce processus (checkCallingOrSelfPermission).
        val appelant = Binder.clearCallingIdentity()
        return try {
            service.executer(commande)
        } finally {
            Binder.restoreCallingIdentity(appelant)
        }
    }

    // Shizuku ne l'arrête pas toujours : après une mise à jour, un ancien service restait actif.
    override fun attacher(client: IBinder) {
        client.linkToDeath({ service.finir() }, 0)
    }

    override fun destroy() {
        service.finir()
    }
}
