package com.phasma.launcher.widgets.official.common

import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.official.OfficialSettingsSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import kotlin.random.Random

/** T-136: pure logic of the « Pour s'amuser » widgets. */
class FunLogicTest {
    private val friday = LocalDateTime.of(2026, 12, 4, 9, 5)

    @Test
    fun `the LED text fills its placeholders and shows the time when blank`() {
        assertEquals("09:05", LedText.render(null, friday))
        assertEquals("09:05", LedText.render("   ", friday))
        assertEquals("Bon vendredi 4 décembre, il est 09:05", LedText.render("Bon {jour} {DATE}, il est {Heure}", friday))
        assertEquals("Salut {nom}", LedText.render("Salut {nom}", friday))
        assertEquals(LedText.MAX_LENGTH, LedText.render("x".repeat(200), friday).length)
        assertTrue(LedText.live(null))
        assertTrue(LedText.live("Il est {heure}"))
        assertFalse(LedText.live("Bonjour"))
        assertEquals(LedText.Speed.NORMAL, LedText.speedOf("nope"))
        assertEquals(LedText.Speed.FAST, LedText.speedOf("FAST"))
    }

    @Test
    fun `throws stay in range and are stored per mode`() {
        val random = Random(42)
        repeat(500) {
            assertTrue(Dice.roll(Dice.Mode.ONE_DIE, random).single() in 1..6)
            assertEquals(2, Dice.roll(Dice.Mode.TWO_DICE, random).filter { it in 1..6 }.size)
            assertTrue(Dice.roll(Dice.Mode.COIN, random).single() in 0..1)
            assertTrue(Dice.roll(Dice.Mode.NUMBER, random).single() in 1..100)
        }
        // Every face comes out.
        assertEquals((1..6).toSet(), List(200) { Dice.roll(Dice.Mode.ONE_DIE, random).single() }.toSet())
        assertEquals("3 + 5 = 8", Dice.text(Dice.Mode.TWO_DICE, listOf(3, 5)))
        assertEquals("Pile", Dice.text(Dice.Mode.COIN, listOf(1)))
        assertEquals("Face", Dice.text(Dice.Mode.COIN, listOf(0)))

        val settings = mapOf(Dice.K_LAST to Dice.encode(Dice.Mode.TWO_DICE, listOf(3, 5)))
        assertEquals(listOf(3, 5), Dice.last(settings, Dice.Mode.TWO_DICE))
        assertNull(Dice.last(settings, Dice.Mode.ONE_DIE)) // another mode was thrown
        assertNull(Dice.last(mapOf(Dice.K_LAST to "TWO_DICE:3,x"), Dice.Mode.TWO_DICE))
        assertNull(Dice.last(mapOf(Dice.K_LAST to "garbage"), Dice.Mode.ONE_DIE))
        assertEquals(Dice.Mode.ONE_DIE, Dice.modeOf(null))
    }

    @Test
    fun `die faces have their number of pips, inside the grid`() {
        for (face in 1..6) {
            val pips = Dice.pips(face)
            assertEquals(face, pips.toSet().size)
            assertTrue(pips.all { (c, r) -> c in 0..2 && r in 0..2 })
        }
        assertTrue(Dice.pips(7).isEmpty())
    }

    @Test
    fun `the snake moves, eats, grows and dies on walls and on itself`() {
        val random = Random(1)
        var game = SnakeGame.start(10, 8, random)
        assertEquals(listOf(5 to 4, 4 to 4, 3 to 4), game.body)
        assertFalse(game.food in game.body)
        // Food right ahead: one step eats it and grows.
        game = game.copy(food = 6 to 4).step(random)
        assertEquals(1, game.score)
        assertEquals(listOf(6 to 4, 5 to 4, 4 to 4, 3 to 4), game.body)
        assertFalse(game.food in game.body)
        // Turning back on itself is ignored, a turn waits for the next step.
        assertEquals(game, game.turn(SnakeGame.Direction.LEFT))
        game = game.copy(food = 0 to 0).turn(SnakeGame.Direction.DOWN)
        assertEquals(SnakeGame.Direction.RIGHT, game.direction)
        game = game.step(random)
        assertEquals(6 to 5, game.body.first())
        assertEquals(4, game.body.size)
        // Into the bottom wall.
        game = game.step(random).step(random)
        assertEquals(6 to 7, game.body.first())
        game = game.step(random)
        assertFalse(game.alive)
        assertEquals(game, game.step(random))
        // Into its own body: a long snake turning in a square.
        val coiled = SnakeGame(10, 10, listOf(5 to 5, 4 to 5, 4 to 6, 5 to 6, 6 to 6), SnakeGame.Direction.RIGHT, food = 0 to 0)
        val bitten = coiled.turn(SnakeGame.Direction.DOWN).step(random) // head would go to 5,6 (still body)
        assertFalse(bitten.alive)
        // The tail leaves its cell in the same step: following it is allowed.
        val chasing = SnakeGame(10, 10, listOf(5 to 5, 5 to 6, 4 to 6, 4 to 5), SnakeGame.Direction.LEFT, food = 0 to 0)
        assertTrue(chasing.step(random).alive)
    }

    @Test
    fun `the game speeds up, swipes give directions, the record is read`() {
        val game = SnakeGame.start(16, 16, Random(3))
        assertEquals(220L, game.tickMillis)
        assertEquals(90L, game.copy(score = 40).tickMillis)
        assertNull(SnakeGame.swipe(5f, -3f, 24f))
        assertEquals(SnakeGame.Direction.RIGHT, SnakeGame.swipe(40f, 10f, 24f))
        assertEquals(SnakeGame.Direction.UP, SnakeGame.swipe(-10f, -40f, 24f))
        assertEquals(SnakeGame.Direction.LEFT, SnakeGame.swipe(-30f, 5f, 24f))
        assertEquals(SnakeGame.Direction.DOWN, SnakeGame.swipe(3f, 25f, 24f))
        assertEquals(12, SnakeGame.best(mapOf(SnakeGame.K_BEST to "12")))
        assertEquals(0, SnakeGame.best(mapOf(SnakeGame.K_BEST to "-4")))
        assertEquals(0, SnakeGame.best(emptyMap()))
        // A full board leaves the food where it was instead of failing.
        val full = SnakeGame(2, 1, listOf(0 to 0), SnakeGame.Direction.RIGHT, food = 1 to 0).step(Random(0))
        assertEquals(1, full.score)
        assertNotNull(full.food)
    }

    @Test
    fun `fields and settings of the fun widgets`() {
        assertEquals(listOf("led_text"), CommonFields.fieldsFor(OfficialWidgetKind.LED_BOARD).map { it.id })
        assertEquals(mapOf("dice_total" to "8"), CommonFields.dice(Dice.Mode.TWO_DICE, listOf(3, 5)))
        assertEquals(mapOf("coin" to "Pile"), CommonFields.dice(Dice.Mode.COIN, listOf(1)))
        assertEquals(mapOf("snake_best" to "7"), CommonFields.snake(7))
        // Dice and record are kept when the settings dialog saves: they are not dialog keys.
        assertFalse(Dice.K_LAST in OfficialSettingsSpec.keysOf(OfficialWidgetKind.DICE))
        assertTrue(OfficialSettingsSpec.keysOf(OfficialWidgetKind.SNAKE).isEmpty())
        assertNotNull(OfficialSettingsSpec.validate(OfficialWidgetKind.LED_BOARD, mapOf(OfficialSettingsSpec.LED_TEXT to "x".repeat(121))))
        assertNull(OfficialSettingsSpec.validate(OfficialWidgetKind.LED_BOARD, mapOf(OfficialSettingsSpec.LED_TEXT to "Il est {heure}")))
    }
}
