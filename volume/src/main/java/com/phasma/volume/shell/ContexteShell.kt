package com.phasma.volume.shell

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.os.Process

/**
 * Contexte système présenté sous le nom du paquet du compte shell : Android vérifie que le nom de
 * paquet annoncé correspond bien à l'uid de l'appelant (2000).
 */
internal class ContexteShell(base: Context) : ContextWrapper(base) {
    override fun getPackageName(): String = PAQUET
    override fun getOpPackageName(): String = PAQUET
    override fun getApplicationContext(): Context = this

    @SuppressLint("NewApi")
    override fun getAttributionSource(): AttributionSource =
        AttributionSource.Builder(Process.myUid()).setPackageName(PAQUET).build()

    companion object {
        const val PAQUET = "com.android.shell"

        /** À appeler sur un fil qui a un Looper (exigé par ActivityThread quand il n'existe pas). */
        @SuppressLint("PrivateApi")
        fun creer(): ContexteShell {
            val classe = Class.forName("android.app.ActivityThread")
            val fil = Reflexion.appelerStatique(classe, "currentActivityThread")
                ?: Reflexion.appelerStatique(classe, "systemMain")!!
            return ContexteShell(Reflexion.appeler(fil, "getSystemContext") as Context)
        }

    }
}
