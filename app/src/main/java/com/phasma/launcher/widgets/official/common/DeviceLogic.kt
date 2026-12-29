package com.phasma.launcher.widgets.official.common

import java.util.Locale
import kotlin.math.roundToInt

/** Storage, memory and uptime of the « Appareil » widget (T-131). Pure. */
data class DeviceStats(
    val storageTotal: Long,
    val storageFree: Long,
    val ramTotal: Long,
    val ramAvailable: Long,
    val uptimeMillis: Long,
) {
    val storageUsedPercent: Int get() = percent(storageTotal - storageFree, storageTotal)
    val ramUsedPercent: Int get() = percent(ramTotal - ramAvailable, ramTotal)
    val uptimeHours: Long get() = uptimeMillis / 3_600_000

    /** `3 j 4 h`, `5 h 12`, `12 min`. */
    val uptimeText: String
        get() {
            val minutes = uptimeMillis / 60_000
            return when {
                minutes >= 24 * 60 -> "${minutes / (24 * 60)} j ${minutes / 60 % 24} h"
                minutes >= 60 -> "${minutes / 60} h ${"%02d".format(Locale.ROOT, minutes % 60)}"
                else -> "$minutes min"
            }
        }

    companion object {
        private fun percent(part: Long, whole: Long): Int =
            if (whole <= 0) 0 else (part * 100.0 / whole).roundToInt().coerceIn(0, 100)

        /** Decimal gigabytes as the phone's settings count them: `71`, `7,4`, `0,3`. */
        fun gb(bytes: Long): String {
            val g = bytes / 1e9
            return if (g >= 10) g.roundToInt().toString() else "%.1f".format(Locale.FRENCH, g)
        }

        /** Same, with a dot (for the « plus grand que » conditions). */
        fun gbPlain(bytes: Long): String {
            val g = bytes / 1e9
            return if (g >= 10) g.roundToInt().toString() else "%.1f".format(Locale.ROOT, g)
        }
    }
}

/** Network of the « Connexion » widget (T-131). Pure. */
data class ConnectionInfo(
    val type: NetType,
    val metered: Boolean,
    val vpn: Boolean,
    val airplane: Boolean,
) {
    enum class NetType(val label: String) { WIFI("Wi-Fi"), MOBILE("Mobile"), ETHERNET("Ethernet"), OTHER("Autre"), NONE("Aucun") }

    val connected: Boolean get() = type != NetType.NONE

    companion object {
        /** From the default network's transports (null network: none). A VPN reports its underlying transport too. */
        fun of(hasNetwork: Boolean, wifi: Boolean, cellular: Boolean, ethernet: Boolean, vpn: Boolean, notMetered: Boolean, airplane: Boolean) =
            ConnectionInfo(
                type = when {
                    !hasNetwork -> NetType.NONE
                    wifi -> NetType.WIFI
                    ethernet -> NetType.ETHERNET
                    cellular -> NetType.MOBILE
                    else -> NetType.OTHER
                },
                metered = hasNetwork && !notMetered,
                vpn = hasNetwork && vpn,
                airplane = airplane,
            )
    }
}

/** Ringer of the « Réglages rapides » widget (T-131). Pure. */
enum class Ringer(val label: String) {
    NORMAL("normale"), VIBRATE("vibreur"), SILENT("silencieux");

    /** Next mode of a tap: normal, vibrate, then silent only when Ne pas déranger may be changed ([canSilence]). */
    fun next(canSilence: Boolean): Ringer = when (this) {
        NORMAL -> VIBRATE
        VIBRATE -> if (canSilence) SILENT else NORMAL
        SILENT -> NORMAL
    }
}

/** Heading of the « Boussole » widget (T-131). Pure. */
object Compass {
    val DIRECTIONS = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")

    fun normalize(degrees: Float): Float = ((degrees % 360f) + 360f) % 360f

    /** Nearest of the eight directions (`NE` for 30°). */
    fun direction(degrees: Float): String = DIRECTIONS[((normalize(degrees) + 22.5f) / 45f).toInt() % 8]

    /** One step of a low-pass filter from [previous] toward [next], the short way round the circle. */
    fun smooth(previous: Float?, next: Float, alpha: Float = 0.2f): Float {
        if (previous == null) return normalize(next)
        var delta = normalize(next) - normalize(previous)
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return normalize(previous + alpha * delta)
    }
}
