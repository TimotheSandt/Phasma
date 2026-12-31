package com.phasma.volume.shell

import android.os.Handler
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

    override fun executer(commande: String): String = service.executer(commande)

    override fun destroy() {
        service.finir()
    }
}
