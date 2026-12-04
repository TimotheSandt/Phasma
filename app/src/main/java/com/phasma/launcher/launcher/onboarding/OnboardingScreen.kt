package com.phasma.launcher.launcher.onboarding

import android.content.ActivityNotFoundException
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phasma.launcher.wallpaper.DownloadState

private const val TAG = "Onboarding"

/**
 * Onboarding (T-63), drawn over the home while it is not finished. Each step says why, has its
 * action and "Plus tard", and is checked again when PHASMA comes back to the foreground.
 * [onAddWidget] starts the home's add-widget flow (picker → bind dialog), on the page shown.
 */
@Composable
fun OnboardingHost(
    viewModel: OnboardingViewModel,
    onAddWidget: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val current = screen ?: return
    // Back from a system screen (or from another app): what was granted meanwhile.
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    val context = LocalContext.current
    val systemScreen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.refresh()
    }
    fun open(step: OnboardingStep, intent: Intent) {
        viewModel.onAttempt(step)
        try {
            systemScreen.launch(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No system screen for $step", e)
            Toast.makeText(context, "Écran système introuvable sur ce téléphone", Toast.LENGTH_LONG).show()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xF20A0A1A))
            // Takes every touch, system bar areas included: the home underneath is not usable meanwhile.
            .pointerInput(Unit) { detectTapGestures { } }
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (current) {
            is OnboardingScreen.Step -> StepContent(
                screen = current,
                viewModel = viewModel,
                onAction = {
                    when (current.step) {
                        OnboardingStep.DEFAULT_LAUNCHER -> open(current.step, viewModel.defaultLauncherIntent())
                        OnboardingStep.OVERLAY -> open(current.step, viewModel.overlayIntent())
                        OnboardingStep.WIDGETS -> {
                            viewModel.onAttempt(current.step)
                            onAddWidget()
                        }
                        OnboardingStep.DEPTH_MODEL -> viewModel.downloadDepthModel()
                    }
                },
                onHomeSettings = { open(OnboardingStep.DEFAULT_LAUNCHER, viewModel.homeSettingsIntent()) },
            )
            is OnboardingScreen.Summary -> SummaryContent(
                screen = current,
                onReview = viewModel::reviewPostponed,
                onFinish = viewModel::finish,
            )
        }
    }
}

private class StepText(val title: String, val why: String, val action: String)

/** [depthMegabytes]: size of the depth model this phone would download (T-118). */
private fun textOf(step: OnboardingStep, depthMegabytes: Int = 0): StepText = when (step) {
    OnboardingStep.DEFAULT_LAUNCHER -> StepText(
        title = "PHASMA comme écran d'accueil",
        why = "Pour que le bouton Accueil ouvre PHASMA, et que son écran de verrouillage puisse " +
            "s'afficher quand vous allumez l'écran. Vous pourrez revenir à votre ancien launcher " +
            "dans les réglages d'Android.",
        action = "Choisir PHASMA",
    )
    OnboardingStep.OVERLAY -> StepText(
        title = "Affichage par-dessus les autres apps",
        why = "L'écran de verrouillage de PHASMA s'ouvre quand l'écran s'éteint, même si une autre " +
            "app était au premier plan : Android demande pour cela l'autorisation « Afficher " +
            "par-dessus les autres applis ». Le déverrouillage reste celui d'Android (code, empreinte).",
        action = "Ouvrir le réglage",
    )
    OnboardingStep.WIDGETS -> StepText(
        title = "Widgets Android",
        why = "Pour placer les widgets de vos apps (horloge, météo, agenda…) sur l'accueil, Android " +
            "demande d'autoriser PHASMA à créer des widgets. Ajoutez-en un maintenant et cochez " +
            "« Toujours autoriser » : les suivants s'ajouteront sans question.",
        action = "Ajouter un widget",
    )
    OnboardingStep.DEPTH_MODEL -> StepText(
        title = "Profondeur 3D du fond d'écran",
        why = "PHASMA découpe votre fond d'écran en couches de profondeur, sur le téléphone, avec un " +
            "modèle d'IA (Depth Anything 3, ou MiDaS si le téléphone a peu de mémoire) de " +
            "$depthMegabytes Mo à télécharger une seule fois. Rien n'est envoyé : seul le " +
            "modèle est téléchargé. Le Wi-Fi est conseillé.",
        action = "Télécharger ($depthMegabytes Mo)",
    )
}

@Composable
private fun StepContent(
    screen: OnboardingScreen.Step,
    viewModel: OnboardingViewModel,
    onAction: () -> Unit,
    onHomeSettings: () -> Unit,
) {
    val text = textOf(screen.step, viewModel.depthMegabytes)
    Text("Étape ${screen.index + 1} sur ${screen.count}", color = Color.White.copy(alpha = 0.7f))
    Text(
        text.title,
        color = Color.White,
        fontSize = 26.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.semantics { heading() },
    )
    Text(text.why, color = Color.White.copy(alpha = 0.9f), fontSize = 16.sp)
    if (screen.notGrantedOnReturn) {
        Text(
            "Ce n'est pas encore accordé. Vous pouvez réessayer, ou passer à la suite.",
            color = Color(0xFFFFC107),
        )
    }

    if (screen.step == OnboardingStep.DEPTH_MODEL) {
        DepthModelStep(viewModel, onDownload = onAction, onLater = { viewModel.postpone(screen.step) })
        return
    }

    Spacer(Modifier.height(8.dp))
    Button(onClick = onAction, modifier = Modifier.fillMaxWidth()) { Text(text.action) }
    if (screen.step == OnboardingStep.DEFAULT_LAUNCHER && screen.notGrantedOnReturn) {
        // The role dialog may not show again once refused: the system settings always work.
        OutlinedButton(onClick = onHomeSettings, modifier = Modifier.fillMaxWidth()) {
            Text("Ouvrir les réglages d'Android")
        }
    }
    TextButton(onClick = { viewModel.postpone(screen.step) }, modifier = Modifier.fillMaxWidth()) {
        Text("Plus tard", color = Color.White)
    }
}

@Composable
private fun DepthModelStep(viewModel: OnboardingViewModel, onDownload: () -> Unit, onLater: () -> Unit) {
    val state by viewModel.depthModelState.collectAsStateWithLifecycle()
    val network by viewModel.network.collectAsStateWithLifecycle()
    val megabytes = viewModel.depthMegabytes
    when (val download = state) {
        is DownloadState.Downloading -> {
            Text("Téléchargement : ${(download.progress * 100).toInt()} %", color = Color.White)
            LinearProgressIndicator(progress = { download.progress }, modifier = Modifier.fillMaxWidth())
            Text(
                "Le téléchargement continue si vous passez à la suite.",
                color = Color.White.copy(alpha = 0.7f),
            )
            TextButton(onClick = onLater, modifier = Modifier.fillMaxWidth()) {
                Text("Continuer", color = Color.White)
            }
        }
        // Completed: the step is granted, the flow has already moved on.
        else -> {
            when (network) {
                NetworkKind.UNMETERED -> Text("Connexion Wi-Fi (ou sans limite) détectée.", color = Color.White.copy(alpha = 0.8f))
                NetworkKind.METERED -> Text(
                    "Vous n'êtes pas en Wi-Fi : $megabytes Mo seront pris sur vos données mobiles.",
                    color = Color(0xFFFFC107),
                )
                NetworkKind.NONE -> Text("Pas de connexion pour l'instant.", color = Color(0xFFFFC107))
            }
            if (download is DownloadState.Error) {
                Text("Le téléchargement a échoué : ${download.message}", color = Color(0xFFFF8A80))
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                Text(
                    when {
                        download is DownloadState.Error -> "Réessayer ($megabytes Mo)"
                        network == NetworkKind.METERED -> "Télécharger quand même ($megabytes Mo)"
                        else -> "Télécharger ($megabytes Mo)"
                    }
                )
            }
            TextButton(onClick = onLater, modifier = Modifier.fillMaxWidth()) {
                Text("Plus tard", color = Color.White)
            }
        }
    }
}

@Composable
private fun SummaryContent(screen: OnboardingScreen.Summary, onReview: () -> Unit, onFinish: () -> Unit) {
    Text(
        "PHASMA est prêt",
        color = Color.White,
        fontSize = 26.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        "Ce qui est reporté pourra être fait plus tard (Réglages, « Relancer l'accueil " +
            "de PHASMA »).",
        color = Color.White.copy(alpha = 0.8f),
    )
    screen.statuses.forEach { (step, status) ->
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(textOf(step).title, color = Color.White, modifier = Modifier.weight(1f))
            Text(
                when (status) {
                    StepStatus.GRANTED -> "Fait"
                    StepStatus.POSTPONED -> "Plus tard"
                    StepStatus.PENDING -> "À faire"
                },
                color = if (status == StepStatus.GRANTED) Color(0xFF81C784) else MaterialTheme.colorScheme.secondary,
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Button(onClick = onFinish, modifier = Modifier.fillMaxWidth()) { Text("Terminer") }
    if (screen.statuses.values.any { it != StepStatus.GRANTED }) {
        OutlinedButton(onClick = onReview, modifier = Modifier.fillMaxWidth()) {
            Text("Revoir les étapes reportées")
        }
    }
}
