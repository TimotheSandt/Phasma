package com.phasma.launcher.widgets.official.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.phasma.launcher.core.theme.LocalLauncherTheme
import com.phasma.launcher.core.theme.Motion
import com.phasma.launcher.widgets.official.OfficialCard
import com.phasma.launcher.widgets.official.OfficialSettingsHandle
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import com.phasma.launcher.widgets.official.WidgetMuted
import com.phasma.launcher.widgets.official.WidgetText
import com.phasma.launcher.widgets.official.rememberNow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Milliseconds of animation while [running] and the app is in the foreground; read it in a draw
 * lambda so only the drawing is redone each frame.
 */
@Composable
private fun rememberFrameMillis(running: Boolean): LongState {
    val millis = remember { mutableLongStateOf(0L) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(running, lifecycle) {
        if (!running) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameMillis { it }
            while (true) {
                withFrameMillis { t ->
                    millis.longValue += t - last
                    last = t
                }
            }
        }
    }
    return millis
}

/**
 * « Panneau LED » (T-136): a text that scrolls on a dot board, with `{heure}`, `{date}` and
 * `{jour}` kept up to date. A touch stops or restarts the scrolling.
 */
@Composable
internal fun LedBoardWidget(settings: Map<String, String>?, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val template = settings?.get(OfficialSettingsSpec.LED_TEXT)
    val speed = LedText.speedOf(settings?.get(OfficialSettingsSpec.LED_SPEED))
    val now = rememberNow(if (LedText.live(template)) 60_000 else 3_600_000)
    val text = LedText.render(template, LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault()))
    val accent = LocalLauncherTheme.current.accent
    var paused by remember { mutableStateOf(false) }
    val elapsed = rememberFrameMillis(running = !paused)
    OfficialCard(
        modifier,
        onClick = { paused = !paused },
        clickLabel = if (paused) "Reprendre le défilement" else "Arrêter le défilement",
        onSettings = onSettings,
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(10.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.6f))
                .semantics { contentDescription = "Panneau : $text" },
        ) {
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            val fontSize = with(density) { (maxHeight * 0.58f).toSp() }
            val layout = remember(text, fontSize, accent) {
                measurer.measure(
                    text,
                    TextStyle(color = accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = fontSize),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            val pitch = with(density) { 3.dp.toPx() }
            val pxPerSecond = with(density) { speed.dpPerSecond.dp.toPx() }
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val textWidth = layout.size.width.toFloat()
                val x = if (textWidth <= w) (w - textWidth) / 2 else w - (elapsed.longValue / 1000f * pxPerSecond) % (w + textWidth)
                drawText(layout, topLeft = Offset(x, (size.height - layout.size.height) / 2))
                // The board's dots: dark lines between them, over the text.
                val line = Color.Black.copy(alpha = 0.85f)
                var gx = 0f
                while (gx < w) {
                    drawLine(line, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = pitch / 3)
                    gx += pitch
                }
                var gy = 0f
                while (gy < size.height) {
                    drawLine(line, Offset(0f, gy), Offset(w, gy), strokeWidth = pitch / 3)
                    gy += pitch
                }
            }
        }
    }
}

/** « Dé et pile ou face » (T-136): a touch throws; the last throw stays and feeds the conditions. */
@Composable
internal fun DiceWidget(handle: OfficialSettingsHandle, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val settings = handle.values.orEmpty()
    val mode = Dice.modeOf(settings[OfficialSettingsSpec.DICE_MODE])
    val shown = Dice.last(settings, mode)
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val accent = LocalLauncherTheme.current.accent
    fun roll() {
        val values = Dice.roll(mode, Random.Default)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            shake.snapTo(1f)
            shake.animateTo(0f, tween(Motion.SLOW))
        }
        handle.update { it + (Dice.K_LAST to Dice.encode(mode, values)) }
    }
    OfficialCard(modifier, onClick = { roll() }, clickLabel = "Lancer", onSettings = onSettings) {
        Column(Modifier.fillMaxSize().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Caption(mode.label, Modifier.align(Alignment.Start).padding(end = 22.dp))
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .graphicsLayer { rotationZ = sin(shake.value * 6 * PI).toFloat() * 18f * shake.value }
                    .semantics { contentDescription = shown?.let { "Résultat : ${Dice.text(mode, it)}" } ?: "Pas encore lancé" },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    shown == null -> Text("Touchez pour lancer", color = WidgetMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
                    mode == Dice.Mode.COIN -> Box(
                        Modifier
                            .fillMaxHeight(0.8f)
                            .aspectRatio(1f)
                            .background(accent.copy(alpha = 0.18f), CircleShape)
                            .border(2.dp, accent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(Dice.text(mode, shown).uppercase(), color = WidgetText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    mode == Dice.Mode.NUMBER -> Figure(shown.first().toString(), 40f)
                    else -> Row(Modifier.fillMaxHeight(0.7f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        shown.forEach { DieFace(it, Modifier.fillMaxHeight().aspectRatio(1f)) }
                    }
                }
            }
            if (shown != null && mode == Dice.Mode.TWO_DICE) Text(Dice.text(mode, shown), color = WidgetMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun DieFace(face: Int, modifier: Modifier) {
    val ink = WidgetText
    Canvas(modifier) {
        val side = size.minDimension
        drawRoundRect(ink, size = Size(side, side), cornerRadius = CornerRadius(side * 0.18f), style = Stroke(width = side * 0.06f))
        val cell = side / 4
        Dice.pips(face).forEach { (column, row) ->
            drawCircle(ink, radius = side * 0.085f, center = Offset(cell * (column + 1), cell * (row + 1)))
        }
    }
}

/**
 * « Serpent » (T-136): the classic game in the card. A touch starts, pauses and resumes; a swipe
 * turns while it runs (the swipe is then kept by the game, not by the home screen). The best score
 * is kept.
 */
@Composable
internal fun SnakeWidget(handle: OfficialSettingsHandle, modifier: Modifier = Modifier) {
    val best = SnakeGame.best(handle.values.orEmpty())
    var game by remember { mutableStateOf<SnakeGame?>(null) }
    var running by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val theme = LocalLauncherTheme.current
    val ink = WidgetText
    LaunchedEffect(running, lifecycle) {
        if (!running) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(game?.tickMillis ?: break)
                val next = game?.step(Random.Default) ?: break
                game = next
                if (!next.alive) {
                    handle.update { old -> if (next.score > SnakeGame.best(old)) old + (SnakeGame.K_BEST to next.score.toString()) else old }
                    running = false
                    break
                }
            }
        }
    }
    OfficialCard(modifier) {
        Column(Modifier.fillMaxSize().padding(10.dp)) {
            val score = game?.score ?: 0
            Caption("Serpent · $score" + if (best > 0) " · record $best" else "")
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(ink.copy(alpha = 0.06f)),
            ) {
                val columns = 16
                val rows = (columns * maxHeight.value / maxWidth.value).roundToInt().coerceIn(6, 32)
                val threshold = with(LocalDensity.current) { 24.dp.toPx() }
                val state = when {
                    game == null -> "Touchez pour jouer"
                    game?.alive == false -> "Perdu, score $score. Touchez pour rejouer"
                    !running -> "En pause. Touchez pour reprendre"
                    else -> "Score $score"
                }
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = "Serpent : $state" }
                        .clickable(role = Role.Button, onClickLabel = if (running) "Mettre en pause" else "Jouer") {
                            val g = game
                            when {
                                running -> {
                                    running = false
                                    // A record reached before a pause counts even if the game is left there.
                                    g?.let { paused -> handle.update { old -> if (paused.score > SnakeGame.best(old)) old + (SnakeGame.K_BEST to paused.score.toString()) else old } }
                                }
                                g != null && g.alive -> running = true
                                else -> {
                                    game = SnakeGame.start(columns, rows, Random.Default)
                                    running = true
                                }
                            }
                        }
                        .then(
                            if (running) {
                                Modifier.pointerInput(Unit) {
                                    var drag = Offset.Zero
                                    detectDragGestures(onDragStart = { drag = Offset.Zero }) { change, amount ->
                                        change.consume()
                                        drag += amount
                                        SnakeGame.swipe(drag.x, drag.y, threshold)?.let { direction ->
                                            game = game?.turn(direction)
                                            drag = Offset.Zero
                                        }
                                    }
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    val g = game ?: return@Canvas
                    val cell = minOf(size.width / g.width, size.height / g.height)
                    val left = (size.width - cell * g.width) / 2
                    val top = (size.height - cell * g.height) / 2
                    fun at(x: Int, y: Int) = Offset(left + x * cell, top + y * cell)
                    val gap = cell * 0.1f
                    drawCircle(theme.accent, radius = cell * 0.38f, center = at(g.food.first, g.food.second) + Offset(cell / 2, cell / 2))
                    g.body.forEachIndexed { i, (x, y) ->
                        drawRoundRect(
                            if (i == 0) theme.accent else ink.copy(alpha = if (g.alive) 0.9f else 0.4f),
                            topLeft = at(x, y) + Offset(gap, gap),
                            size = Size(cell - 2 * gap, cell - 2 * gap),
                            cornerRadius = CornerRadius(cell * 0.25f),
                        )
                    }
                }
                if (game == null || game?.alive == false || !running) {
                    Text(
                        state,
                        color = WidgetMuted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).padding(12.dp),
                    )
                }
            }
        }
    }
}
