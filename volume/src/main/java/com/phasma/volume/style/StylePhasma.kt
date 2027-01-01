package com.phasma.volume.style

/** Police des titres d'un style ; mêmes noms que `PhasmaTypeface` dans PHASMA. */
enum class PoliceStyle { DOTS, ROUNDED, SERIF, TECHNICAL, TIGHT, SYSTEM }

/**
 * Les styles de PHASMA, pour le panneau de volume et l'appli seule. Mêmes noms, accents, arrondis et
 * polices que `LauncherStyle` : un test de `:app` vérifie que les deux listes ne divergent pas.
 * Un panneau flotte sur n'importe quelle appli, donc les styles en verre gardent un fond presque plein.
 */
enum class StylePhasma(
    val nom: String,
    val accent: Int,
    val rayonDp: Int,
    val police: PoliceStyle,
    internal val fond: Long,
    internal val encre: Long,
    internal val discret: Long,
    internal val piste: Long,
    internal val bouton: Long,
    internal val ligne: Long? = null,
    internal val trame: Boolean = false,
) {
    MATRIX("Matrice", 0xFFE5302A.toInt(), 20, PoliceStyle.DOTS, 0xFF151515, 0xFFFFFFFF, 0xFFA8A8A8, 0xFF303030, 0xFF262626, trame = true),
    STRATA("Strates", 0xFFFF7A59.toInt(), 18, PoliceStyle.ROUNDED, 0xFF0C1411, 0xFFEAF2EE, 0xFF9DB0A8, 0xFF24352F, 0xFF182420, 0xFF2A3B35),
    SPECTRE("Spectre", 0xFF9FE3FF.toInt(), 26, PoliceStyle.SERIF, 0xF00E1120, 0xFFFFFFFF, 0xFFCDD3E6, 0x33FFFFFF, 0x24FFFFFF, 0x42FFFFFF),
    INSTRUMENT("Instrument", 0xFFFF5A1F.toInt(), 10, PoliceStyle.TECHNICAL, 0xFFF4F3F0, 0xFF141414, 0xFF5C5B57, 0xFFDBD8D1, 0xFFE7E5DF, 0xFFCBC8C1),
    INDEX("Index", 0xFFFFFFFF.toInt(), 14, PoliceStyle.TIGHT, 0xFF0B22A8, 0xFFFFFFFF, 0xFFC7D0FF, 0xFF2C46D2, 0xFF1B36C4),
    GLASSY("Verre dépoli", 0xFFE5302A.toInt(), 20, PoliceStyle.DOTS, 0xF0202028, 0xFFFFFFFF, 0xFFC2C2CA, 0x2EFFFFFF, 0x1FFFFFFF, 0x4DFFFFFF),
    OPAQUE("Opaque", 0xFFE5302A.toInt(), 20, PoliceStyle.DOTS, 0xFF1F1F24, 0xFFFFFFFF, 0xFFB4B4BC, 0xFF3A3A42, 0xFF2E2E35),
}

/** Style avec ses retouches (accent, arrondi, police), prêt à dessiner. */
data class Apparence(
    val style: StylePhasma = StylePhasma.MATRIX,
    val accent: Int = style.accent,
    val rayonDp: Int = style.rayonDp,
    val police: PoliceStyle = style.police,
)
