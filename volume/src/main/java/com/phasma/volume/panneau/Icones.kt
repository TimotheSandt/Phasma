package com.phasma.volume.panneau

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.phasma.volume.diagnostic.GenreSortie
import com.phasma.volume.moteur.Flux
import com.phasma.volume.moteur.ModeSonnerie

/** Icônes au trait du panneau, celles du wireframe, dans une grille de 24. */
internal object Icones {
    val Note = icone("M9 18V5l11-2v13" + rond(6.5, 18.0, 2.5) + rond(17.5, 16.0, 2.5))
    val Appel = icone("M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A15 15 0 0 1 3 6a2 2 0 0 1 2-2z")
    val Cloche = icone("M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 21h4")
    val Vibreur = icone(cadre(8.0, 4.0, 8.0, 16.0, 2.0) + "M4 9v6M20 9v6")
    val Silence = icone("M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM3 3l18 18")
    val NePasDeranger = icone(rond(12.0, 12.0, 8.5) + "M8 12h8")
    val Alarme = icone(rond(12.0, 13.0, 7.0) + "M12 9v4l3 2M4 5l3-2M20 5l-3-2")
    val Message = icone("M4 5h16v11H9l-5 4z")
    val Son = icone("M4 9v6h4l5 4V5L8 9zM16.5 8.5a5 5 0 0 1 0 7")
    val Muet = icone("M4 9v6h4l5 4V5L8 9zM16.5 9.5l5 5M21.5 9.5l-5 5")
    val HautParleur = icone(cadre(6.0, 3.0, 12.0, 18.0, 2.5) + rond(12.0, 14.0, 2.5) + "M11 6.5h2")
    val Bluetooth = icone("M7 7l10 10-5 4V3l5 4L7 17")
    val Casque = icone("M4 16v-3a8 8 0 0 1 16 0v3" + cadre(3.0, 14.0, 4.0, 6.0, 1.5) + cadre(17.0, 14.0, 4.0, 6.0, 1.5))
    val Usb = icone("M12 21V4M9 7l3-3 3 3M12 17l-5-3v-3M12 14l5-3V8" + rond(12.0, 20.0, 1.0))
    val SousTitres = icone(cadre(3.0, 5.0, 18.0, 14.0, 2.0) + "M7 11h4M13 11h4M7 15h7")
    val Reglages = icone("M4 7h9M17 7h3M4 17h3M11 17h9" + rond(15.0, 7.0, 2.0) + rond(9.0, 17.0, 2.0))
    val Suite = icone("M9 5l7 7-7 7")
    val Bruit = icone("M7 10a5 5 0 0 1 10 0c0 4-4 4-4 8a2.5 2.5 0 0 1-4.5 1.5M10 10a2 2 0 0 1 4 0")
    val Pc = icone(cadre(3.0, 4.0, 18.0, 12.0, 2.0) + "M9 20h6M12 16v4")
    val Spatial = icone(rond(12.0, 12.0, 3.0) + "M5.5 7a8.5 8.5 0 0 0 0 10M18.5 7a8.5 8.5 0 0 1 0 10")

    fun de(flux: Flux) = when (flux) {
        Flux.MULTIMEDIA -> Note
        Flux.APPEL -> Appel
        Flux.SONNERIE -> Cloche
        Flux.NOTIFICATION -> Message
        Flux.ALARME -> Alarme
    }

    fun de(mode: ModeSonnerie) = when (mode) {
        ModeSonnerie.SONNERIE -> Cloche
        ModeSonnerie.VIBREUR -> Vibreur
        ModeSonnerie.SILENCE -> Silence
    }

    fun de(sortie: GenreSortie?) = when (sortie) {
        GenreSortie.BLUETOOTH -> Bluetooth
        GenreSortie.FILAIRE -> Casque
        GenreSortie.USB -> Usb
        GenreSortie.TELEPHONE, null -> HautParleur
    }

    private fun rond(x: Double, y: Double, r: Double) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    private fun cadre(x: Double, y: Double, l: Double, h: Double, r: Double) =
        "M${x + r} ${y}h${l - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 ${-r} ${r}h${2 * r - l}a$r $r 0 0 1 ${-r} ${-r}v${2 * r - h}a$r $r 0 0 1 $r ${-r}z"

    private fun icone(trace: String): ImageVector = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            addPathNodes(trace),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}
