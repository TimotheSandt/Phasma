package com.phasma.volume.lien

import com.phasma.volume.shell.Main
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Dialogue ligne à ligne avec [Main], lancé par `app_process`. */
internal class LienProcessus(
    entree: InputStream,
    private val sortie: OutputStream,
    private val arret: () -> Unit,
) : Lien {
    override val nom = "processus lancé par Shizuku"
    private val lignes = LinkedBlockingQueue<String>()
    private val horsProtocole = ArrayDeque<String>()

    init {
        thread(name = "lien-processus", isDaemon = true) {
            runCatching {
                entree.bufferedReader().forEachLine { ligne ->
                    if (ligne.startsWith(Main.PREFIXE)) {
                        lignes.put(ligne.removePrefix(Main.PREFIXE))
                    } else {
                        synchronized(horsProtocole) {
                            horsProtocole.addLast(ligne)
                            if (horsProtocole.size > 8) horsProtocole.removeFirst()
                        }
                    }
                }
            }
            lignes.put(FIN)
        }
    }

    /** Premier message du service : prêt, ou l'erreur qui l'a empêché de démarrer. */
    fun attendrePret(): Reponse = lire()

    @Synchronized
    override fun executer(commande: JSONObject): Reponse = try {
        // Une réponse arrivée après son délai ne doit pas être prise pour celle-ci.
        if (lignes.peek() != FIN) lignes.clear()
        sortie.write((commande.toString() + "\n").toByteArray())
        sortie.flush()
        lire()
    } catch (e: Exception) {
        Reponse.echec("service arrêté : ${e.javaClass.simpleName}: ${e.message}")
    }

    private fun lire(): Reponse = when (val ligne = lignes.poll(DELAI_S, TimeUnit.SECONDS)) {
        null -> Reponse.echec("pas de réponse du service en $DELAI_S s${details()}")
        FIN -> {
            lignes.put(FIN)
            Reponse.echec("le service s'est arrêté${details()}")
        }
        else -> Reponse(JSONObject(ligne))
    }

    private fun details() = synchronized(horsProtocole) {
        if (horsProtocole.isEmpty()) "" else " : " + horsProtocole.joinToString(" | ")
    }

    override fun fermer() {
        runCatching { sortie.close() }
        runCatching { arret() }
    }

    private companion object {
        const val FIN = "\u0000fin"
        const val DELAI_S = 15L
    }
}
