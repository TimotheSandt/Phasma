package com.phasma.volume.lien

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.phasma.volume.IServiceAudio
import com.phasma.volume.shell.Main
import com.phasma.volume.shell.ServiceShizuku
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

enum class EtatShizuku { PAS_INSTALLE, PAS_LANCE, PAS_AUTORISE, PRET }

/** Obtient un [Lien] par Shizuku : UserService d'abord, simple processus sinon. */
class ConnexionShizuku(private val contexte: Context) {

    /** Pourquoi le UserService n'a pas démarré, si on a dû s'en passer. */
    var echecUserService: String? = null
        private set

    fun etat(): EtatShizuku = when {
        // Le binder d'abord : une variante de Shizuku peut porter un autre nom de paquet.
        Shizuku.pingBinder() ->
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) EtatShizuku.PRET else EtatShizuku.PAS_AUTORISE
        installe() -> EtatShizuku.PAS_LANCE
        else -> EtatShizuku.PAS_INSTALLE
    }

    private fun installe() = runCatching { contexte.packageManager.getPackageInfo(PAQUET, 0) }.isSuccess

    /** Prévient quand Shizuku démarre ou répond à la demande d'autorisation, et quand il s'arrête. */
    fun suivre(surChangement: () -> Unit, surArret: () -> Unit): AutoCloseable {
        val recu = Shizuku.OnBinderReceivedListener { surChangement() }
        val mort = Shizuku.OnBinderDeadListener { surArret() }
        val reponse = Shizuku.OnRequestPermissionResultListener { _, _ -> surChangement() }
        Shizuku.addBinderReceivedListenerSticky(recu)
        Shizuku.addBinderDeadListener(mort)
        Shizuku.addRequestPermissionResultListener(reponse)
        return AutoCloseable {
            Shizuku.removeBinderReceivedListener(recu)
            Shizuku.removeBinderDeadListener(mort)
            Shizuku.removeRequestPermissionResultListener(reponse)
        }
    }

    fun demanderAutorisation() = Shizuku.requestPermission(1)

    /** « Shizuku v13, compte shell (2000) » pour le rapport. */
    fun description(): String = "API ${Shizuku.getVersion()}, uid ${Shizuku.getUid()}"

    /** Bloquant : à appeler hors du fil principal. [surPerte] est appelé si le service s'arrête. */
    fun connecter(surPerte: () -> Unit): Lien {
        echecUserService = null
        val parService = runCatching { parUserService(surPerte) }
        parService.getOrNull()?.let { return it }
        echecUserService = parService.exceptionOrNull()?.let { "${it.javaClass.simpleName}: ${it.message}" }
        return parProcessus()
    }

    private fun parUserService(surPerte: () -> Unit): Lien {
        val args = Shizuku.UserServiceArgs(ComponentName(contexte.packageName, ServiceShizuku::class.java.name))
            .daemon(false)
            .processNameSuffix("audio")
            .version(VERSION_SERVICE)
        val attendu = CompletableFuture<IServiceAudio>()
        val connexion = object : ServiceConnection {
            override fun onServiceConnected(nom: ComponentName?, binder: IBinder?) {
                if (binder != null && binder.pingBinder()) {
                    attendu.complete(IServiceAudio.Stub.asInterface(binder))
                } else {
                    attendu.completeExceptionally(IllegalStateException("Shizuku a rendu un service mort"))
                }
            }

            override fun onServiceDisconnected(nom: ComponentName?) {
                attendu.completeExceptionally(IllegalStateException("le UserService s'est arrêté au démarrage"))
                surPerte()
            }
        }
        Shizuku.bindUserService(args, connexion)
        val service = try {
            attendu.get(DELAI_SERVICE_S, TimeUnit.SECONDS)
        } catch (e: Exception) {
            runCatching { Shizuku.unbindUserService(args, connexion, true) }
            if (e is TimeoutException) throw IllegalStateException("le UserService n'a pas démarré en $DELAI_SERVICE_S s")
            throw e.cause ?: e
        }
        return object : Lien {
            override val nom = "UserService de Shizuku"
            override fun executer(commande: JSONObject): Reponse = try {
                Reponse(JSONObject(service.executer(commande.toString())))
            } catch (e: Exception) {
                Reponse.echec("service injoignable : ${e.javaClass.simpleName}: ${e.message}")
            }

            override fun fermer() {
                runCatching { Shizuku.unbindUserService(args, connexion, true) }
            }
        }
    }

    /**
     * Sur Android 17, Shizuku 13.6.0 échoue à créer un UserService (RikkaApps/Shizuku, ticket 2800).
     * On lance alors notre propre point d'entrée. `newProcess` est privée dans l'API 13 et doit
     * disparaître dans l'API 14 : c'est un secours, pas le chemin normal.
     */
    private fun parProcessus(): Lien {
        val methode = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java,
        ).apply { isAccessible = true }
        val commande = arrayOf(
            "app_process", "-Djava.class.path=${contexte.applicationInfo.sourceDir}", "/system/bin",
            "--nice-name=phasma_volume", Main::class.java.name,
        )
        val processus = methode.invoke(null, commande, null, null) as Process
        val lien = LienProcessus(processus.inputStream, processus.outputStream) { processus.destroy() }
        val pret = lien.attendrePret()
        if (!pret.ok) {
            lien.fermer()
            throw IllegalStateException("ni UserService ($echecUserService) ni processus (${pret.erreur})")
        }
        return lien
    }

    private companion object {
        const val PAQUET = "moe.shizuku.privileged.api"
        const val VERSION_SERVICE = 1
        const val DELAI_SERVICE_S = 10L
    }
}
