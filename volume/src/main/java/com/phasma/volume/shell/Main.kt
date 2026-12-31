package com.phasma.volume.shell

import android.os.Looper
import kotlin.concurrent.thread

/**
 * Même service, lancé par `app_process` et piloté par l'entrée standard : une commande JSON par
 * ligne, une réponse par ligne précédée de [PREFIXE]. Sert de secours quand Shizuku n'arrive pas à
 * démarrer un UserService (Android 17), et d'accès direct par adb :
 * `CLASSPATH=<apk> app_process /system/bin com.phasma.volume.shell.Main`
 */
object Main {
    const val PREFIXE = "@@"

    @JvmStatic
    fun main(args: Array<String>) {
        @Suppress("DEPRECATION")
        Looper.prepareMainLooper()
        val service = try {
            ServiceAudio(ContexteShell.creer())
        } catch (e: Throwable) {
            println(PREFIXE + "{\"ok\":false,\"erreur\":" + org.json.JSONObject.quote(Reflexion.decrire(e)) + "}")
            return
        }
        println("$PREFIXE{\"ok\":true,\"pret\":true}")
        thread(name = "commandes") {
            // Fin de l'entrée : l'appli s'est arrêtée, on rend tout.
            generateSequence(::readLine).filter { it.isNotBlank() }.forEach { println(PREFIXE + service.executer(it)) }
            service.finir()
        }
        Looper.loop()
    }
}
