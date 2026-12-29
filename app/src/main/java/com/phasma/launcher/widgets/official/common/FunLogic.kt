package com.phasma.launcher.widgets.official.common

import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

/** Text of the « Panneau LED » widget (T-136): fixed text with live placeholders. Pure. */
object LedText {
    const val MAX_LENGTH = 120

    enum class Speed(val label: String, val dpPerSecond: Int) { SLOW("Lente", 30), NORMAL("Normale", 60), FAST("Rapide", 110) }

    fun speedOf(id: String?): Speed = Speed.entries.firstOrNull { it.name == id } ?: Speed.NORMAL

    /**
     * [template] with `{heure}`, `{date}` and `{jour}` replaced at [now] (case ignored); the time
     * alone when the template is blank.
     */
    fun render(template: String?, now: LocalDateTime): String {
        val text = template?.trim()?.take(MAX_LENGTH).orEmpty().ifEmpty { "{heure}" }
        val facts = DateFacts.of(now.toLocalDate())
        return text
            .replace(Regex("\\{heure}", RegexOption.IGNORE_CASE), "%02d:%02d".format(Locale.ROOT, now.hour, now.minute))
            .replace(Regex("\\{date}", RegexOption.IGNORE_CASE), "${now.dayOfMonth} ${facts.month}")
            .replace(Regex("\\{jour}", RegexOption.IGNORE_CASE), facts.weekday)
    }

    /** True when [text] changes with the minute (to redraw it then). */
    fun live(template: String?): Boolean = template.isNullOrBlank() || Regex("\\{(heure|date|jour)}", RegexOption.IGNORE_CASE).containsMatchIn(template)
}

/** Throws of the « Dé et pile ou face » widget (T-136). Pure (the [Random] is given). */
object Dice {
    enum class Mode(val label: String) { ONE_DIE("Un dé"), TWO_DICE("Deux dés"), COIN("Pile ou face"), NUMBER("Nombre de 1 à 100") }

    fun modeOf(id: String?): Mode = Mode.entries.firstOrNull { it.name == id } ?: Mode.ONE_DIE

    /** Settings key of the last throw (`MODE:3,5`), kept for the conditions and the next opening. */
    const val K_LAST = "dice.last"

    fun encode(mode: Mode, values: List<Int>): String = mode.name + ":" + values.joinToString(",")

    /** The last throw stored in [settings], or null when there is none or it was of another mode. */
    fun last(settings: Map<String, String>, mode: Mode): List<Int>? {
        val (name, list) = settings[K_LAST]?.split(':', limit = 2)?.takeIf { it.size == 2 } ?: return null
        if (name != mode.name) return null
        return list.split(',').map { it.toIntOrNull() ?: return null }.takeIf { it.isNotEmpty() }
    }

    /** The values of a throw: one or two dice faces (1 to 6), 0 / 1 for tails / heads, or 1 to 100. */
    fun roll(mode: Mode, random: Random): List<Int> = when (mode) {
        Mode.ONE_DIE -> listOf(random.nextInt(1, 7))
        Mode.TWO_DICE -> listOf(random.nextInt(1, 7), random.nextInt(1, 7))
        Mode.COIN -> listOf(random.nextInt(0, 2))
        Mode.NUMBER -> listOf(random.nextInt(1, 101))
    }

    fun text(mode: Mode, values: List<Int>): String = when (mode) {
        Mode.COIN -> if (values.firstOrNull() == 1) "Pile" else "Face"
        Mode.TWO_DICE -> "${values.joinToString(" + ")} = ${values.sum()}"
        else -> values.joinToString(" ")
    }

    /**
     * Pips of a die face on a 3 × 3 grid, as (column, row) from 0 to 2: 1 in the middle, 6 in two
     * columns of three.
     */
    fun pips(face: Int): List<Pair<Int, Int>> = when (face) {
        1 -> listOf(1 to 1)
        2 -> listOf(0 to 0, 2 to 2)
        3 -> listOf(0 to 0, 1 to 1, 2 to 2)
        4 -> listOf(0 to 0, 2 to 0, 0 to 2, 2 to 2)
        5 -> listOf(0 to 0, 2 to 0, 1 to 1, 0 to 2, 2 to 2)
        6 -> listOf(0 to 0, 0 to 1, 0 to 2, 2 to 0, 2 to 1, 2 to 2)
        else -> emptyList()
    }
}

/** The « Serpent » game (T-136) on a [width] × [height] grid, one [step] per tick. Pure. */
data class SnakeGame(
    val width: Int,
    val height: Int,
    /** Head first. */
    val body: List<Pair<Int, Int>>,
    val direction: Direction,
    val food: Pair<Int, Int>,
    val alive: Boolean = true,
    val score: Int = 0,
    /** Turn asked since the last step, applied at the next one. */
    val pending: Direction? = null,
) {
    enum class Direction(val dx: Int, val dy: Int) {
        UP(0, -1), DOWN(0, 1), LEFT(-1, 0), RIGHT(1, 0);

        fun opposite(other: Direction) = dx == -other.dx && dy == -other.dy
    }

    /** Asks a turn; going back on itself is ignored. */
    fun turn(to: Direction): SnakeGame = if (to.opposite(direction) || to == direction) this else copy(pending = to)

    /** One move: walls and the body end the game, food makes the snake grow and moves elsewhere. */
    fun step(random: Random): SnakeGame {
        if (!alive) return this
        val dir = pending ?: direction
        val head = body.first()
        val next = head.first + dir.dx to head.second + dir.dy
        val eats = next == food
        val moved = listOf(next) + if (eats) body else body.dropLast(1)
        val dead = next.first !in 0 until width || next.second !in 0 until height || next in moved.drop(1)
        if (dead) return copy(alive = false, direction = dir, pending = null)
        return copy(
            body = moved,
            direction = dir,
            pending = null,
            score = score + if (eats) 1 else 0,
            food = if (eats) freeCell(moved, random) ?: food else food,
        )
    }

    /** Pause between steps: faster as the snake grows, 90 ms at the quickest. */
    val tickMillis: Long get() = (220L - score * 6L).coerceAtLeast(90L)

    private fun freeCell(taken: List<Pair<Int, Int>>, random: Random): Pair<Int, Int>? {
        val free = (0 until width).flatMap { x -> (0 until height).map { y -> x to y } }.filterNot { it in taken }
        return if (free.isEmpty()) null else free[random.nextInt(free.size)]
    }

    companion object {
        /** Settings key of the best score. */
        const val K_BEST = "snake.best"

        fun best(settings: Map<String, String>): Int = settings[K_BEST]?.toIntOrNull()?.coerceAtLeast(0) ?: 0

        /** A new game: a snake of three in the middle, heading right, food somewhere free. */
        fun start(width: Int, height: Int, random: Random): SnakeGame {
            val y = height / 2
            val x = width / 2
            val body = listOf(x to y, x - 1 to y, x - 2 to y)
            val game = SnakeGame(width, height, body, Direction.RIGHT, food = 0 to 0)
            return game.copy(food = game.freeCell(body, random) ?: (0 to 0))
        }

        /** Direction of a swipe of ([dx], [dy]), or null when too short. */
        fun swipe(dx: Float, dy: Float, minimum: Float): Direction? = when {
            maxOf(abs(dx), abs(dy)) < minimum -> null
            abs(dx) > abs(dy) -> if (dx > 0) Direction.RIGHT else Direction.LEFT
            else -> if (dy > 0) Direction.DOWN else Direction.UP
        }
    }
}
