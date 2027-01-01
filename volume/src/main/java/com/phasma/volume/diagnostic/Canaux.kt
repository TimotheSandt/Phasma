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
private val ADRESSE_MELANGE = Regex("""^\s*- device address: (\S+?)mix""")

/**
 * Captures d'autres applis qui détournent le son avant notre règle, par identifiant de politique
 * (`-277991447:ap:71`). Android s'arrête à la première règle qui convient, dans l'ordre d'arrivée :
 * celles qui suivent la nôtre (RENDER seul) ne gênent pas, celles qui laissent entendre le son non plus.
 */
fun capturesDevant(rapport: String): List<String> {
    val captures = mutableListOf<String>()
    var drapeaux: String? = null
    var dansMelange = false
    rapport.lineSequence().forEach { ligne ->
        if (MELANGE.containsMatchIn(ligne)) { dansMelange = true; drapeaux = null }
        if (!dansMelange) return@forEach
        DRAPEAUX.find(ligne)?.let { drapeaux = it.groupValues[1] }
        if (drapeaux == "MIX_ROUTE_FLAG_RENDER") return captures
        ADRESSE_MELANGE.find(ligne)?.let { if (drapeaux == "MIX_ROUTE_FLAG_LOOP_BACK") captures += it.groupValues[1] }
    }
    return captures
}

private val INSCRIPTION = Regex("""registerAudioPolicy for \S+ u/pid:(\d+)/(\d+) with config:reg:(\S+:ap:\d+)""")

/** Processus du compte shell ([uid]) qui ont posé ces politiques, d'après le journal de `dumpsys audio`. */
fun auteurs(politiques: Collection<String>, journal: String, uid: Int): Set<Int> = INSCRIPTION.findAll(journal)
    .filter { it.groupValues[1].toInt() == uid && it.groupValues[3] in politiques }
    .mapTo(LinkedHashSet()) { it.groupValues[2].toInt() }
