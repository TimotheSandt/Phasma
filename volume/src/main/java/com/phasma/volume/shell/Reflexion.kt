package com.phasma.volume.shell

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * Appels aux API cachées d'Android. Ce code ne tourne que dans un processus du compte shell
 * (service Shizuku ou `app_process`), où les restrictions sur les API cachées ne s'appliquent pas.
 */
internal object Reflexion {

    /** Appelle [nom] sur [cible], en déballant l'exception d'origine pour garder l'erreur exacte. */
    fun appeler(cible: Any, nom: String, vararg args: Any?): Any? =
        invoquer(trouver(cible.javaClass, nom, args), cible, args)

    fun appelerStatique(classe: Class<*>, nom: String, vararg args: Any?): Any? =
        invoquer(trouver(classe, nom, args), null, args)

    fun existe(classe: Class<*>, nom: String, nbArgs: Int): Boolean =
        methodes(classe).any { it.name == nom && it.parameterCount == nbArgs }

    /** Cause d'origine, en une ligne : `SecurityException: message`. */
    fun decrire(erreur: Throwable): String {
        var cause = erreur
        while (cause is InvocationTargetException && cause.cause != null) cause = cause.cause!!
        val origine = cause.cause?.let { " (cause : ${it.javaClass.simpleName}: ${it.message})" }.orEmpty()
        return "${cause.javaClass.simpleName}: ${cause.message}$origine"
    }

    private fun methodes(classe: Class<*>): Sequence<Method> =
        generateSequence(classe) { it.superclass }.flatMap { it.declaredMethods.asSequence() }

    private fun trouver(classe: Class<*>, nom: String, args: Array<out Any?>): Method {
        val candidates = methodes(classe).filter { it.name == nom && it.parameterCount == args.size }.toList()
        return candidates.firstOrNull { m -> m.parameterTypes.indices.all { accepte(m.parameterTypes[it], args[it]) } }
            ?: throw NoSuchMethodException(
                "${classe.simpleName}.$nom/${args.size} absente de cette version d'Android" +
                    if (candidates.isEmpty()) "" else " (signatures : ${candidates.joinToString { it.toString() }})",
            )
    }

    private fun accepte(type: Class<*>, valeur: Any?): Boolean =
        if (valeur == null) !type.isPrimitive else (type.kotlin.javaObjectType).isInstance(valeur)

    private fun invoquer(methode: Method, cible: Any?, args: Array<out Any?>): Any? {
        methode.isAccessible = true
        return try {
            methode.invoke(cible, *args)
        } catch (e: InvocationTargetException) {
            throw e.cause ?: e
        }
    }
}
