package com.phasma.volume.diagnostic

private val CANAL = Regex("""IOProfile name:([^;]+);""")
private val SORTIE = Regex("""^\s*Devices: \{AUDIO_DEVICE_OUT_(\w+)""")
private val ACTIFS = Regex("""^\s*Global active count: (\d+)""")

/**
 * Résume `dumpsys media.audio_policy` : chaque canal de sortie ouvert qui joue, et l'appareil où il
 * est branché. Deux applis sur le même canal ne peuvent pas sortir à deux endroits.
 */
fun decrireCanaux(rapport: String): String {
    val canaux = mutableListOf<String>()
    var nom: String? = null
    var sortie = "?"
    rapport.lineSequence().forEach { ligne ->
        CANAL.find(ligne)?.let { nom = it.groupValues[1]; sortie = "?" }
        SORTIE.find(ligne)?.let { sortie = it.groupValues[1] }
        ACTIFS.find(ligne)?.let { a ->
            nom?.takeIf { a.groupValues[1] != "0" }?.let { canaux += "$it vers $sortie" }
            nom = null
        }
    }
    return canaux.joinToString()
}
