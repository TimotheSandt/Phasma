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

private val MELANGE = Regex("""^\s*Audio Policy Mix \d+ """)
private val DRAPEAUX = Regex("""^\s*- Route Flags: (\S+)""")

/**
 * Nombre de captures posées par d'autres applis qui détournent le son des lecteurs. Android s'arrête
 * à la première règle qui convient, dans l'ordre d'arrivée : celles-ci passent donc avant les nôtres.
 * Une capture qui laisse aussi entendre le son (RENDER) ne gêne pas. À compter avant de poser une règle.
 */
fun capturesConcurrentes(rapport: String): Int {
    var dansMelange = false
    return rapport.lineSequence().count { ligne ->
        if (MELANGE.containsMatchIn(ligne)) dansMelange = true
        val drapeaux = if (dansMelange) DRAPEAUX.find(ligne)?.groupValues?.get(1) else null
        if (drapeaux != null) dansMelange = false
        drapeaux == "MIX_ROUTE_FLAG_LOOP_BACK"
    }
}
