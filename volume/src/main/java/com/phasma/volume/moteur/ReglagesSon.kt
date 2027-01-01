package com.phasma.volume.moteur

import android.media.AudioManager
import kotlin.math.roundToInt

/** Les volumes que montre Android, dans son ordre. */
enum class Flux(val type: Int, val nom: String) {
    MULTIMEDIA(AudioManager.STREAM_MUSIC, "Multimédia"),
    APPEL(AudioManager.STREAM_VOICE_CALL, "Appel"),
    SONNERIE(AudioManager.STREAM_RING, "Sonnerie"),
    NOTIFICATION(AudioManager.STREAM_NOTIFICATION, "Notification"),
    ALARME(AudioManager.STREAM_ALARM, "Alarme"),
}

data class Niveau(val index: Int = 0, val min: Int = 0, val max: Int = 15) {
    val fraction: Float get() = index / max.toFloat()

    /** Cran le plus proche d'une position du curseur, de 0 à 1. */
    fun cran(fraction: Float): Int = (fraction * max).roundToInt().coerceIn(min, max)
}

enum class ModeSonnerie(val mode: Int, val nom: String) {
    SONNERIE(AudioManager.RINGER_MODE_NORMAL, "Sonnerie"),
    VIBREUR(AudioManager.RINGER_MODE_VIBRATE, "Vibreur"),
    SILENCE(AudioManager.RINGER_MODE_SILENT, "Silence"),
    ;

    companion object {
        fun depuis(mode: Int) = entries.firstOrNull { it.mode == mode } ?: SONNERIE
    }
}

/** Réglages du son du téléphone, hors applis. */
data class ReglagesSon(
    val niveaux: Map<Flux, Niveau> = emptyMap(),
    val sonnerie: ModeSonnerie = ModeSonnerie.SONNERIE,
    val nePasDeranger: Boolean = false,
    /** null : le téléphone ne les propose pas, ou Shizuku est arrêté. */
    val sousTitres: Boolean? = null,
) {
    fun niveau(flux: Flux): Niveau = niveaux[flux] ?: Niveau()
}
