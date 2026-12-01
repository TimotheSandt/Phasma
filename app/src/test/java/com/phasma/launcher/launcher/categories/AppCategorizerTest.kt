package com.phasma.launcher.launcher.categories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCategorizerTest {

    /** The default list, ids 1..13 in order (Jeux = 1 … Autres = 13). */
    private val defaults = BuiltInCategory.entries.mapIndexed { i, c -> AppCategory(i + 1L, c.defaultName, i, c.key) }
    private fun id(c: BuiltInCategory) = defaults.first { it.builtInKey == c.key }.id
    private val other = id(BuiltInCategory.OTHER)

    /** A small phone: apps the rules know (Android category or package name) and unknown ones. */
    private val known = listOf(
        CategorizableApp("com.king.candy", "Candy Saga", androidCategory = 0),
        CategorizableApp("com.chess.app", "Chess", androidCategory = 0),
        CategorizableApp("com.spotify.music", "Spotify"),
        CategorizableApp("fm.radio.player", "Radio FM", androidCategory = 1),
        CategorizableApp("com.whatsapp", "WhatsApp"),
        CategorizableApp("org.telegram.messenger", "Telegram"),
        CategorizableApp("com.google.android.apps.maps", "Maps"),
        CategorizableApp("com.android.calculator2", "Calculatrice"),
        CategorizableApp("com.android.deskclock", "Horloge"),
        CategorizableApp("com.google.android.gm", "Gmail"),
    )
    // Neither name nor package says anything to the rules ("notes" or "chat" would).
    private val acmeNotes = CategorizableApp("com.acme.carnet", "Acme Carnet")
    private val acmeChat = CategorizableApp("com.acme.memo", "Acme Memo")
    /** Another developer, same words as "Acme Carnet": only the model links them. */
    private val acmeLike = CategorizableApp("net.tiers.carnet", "Acme Carnet Plus")
    private val unknown = CategorizableApp("com.example.thing", "Truc")

    private fun run(
        apps: List<CategorizableApp>,
        corrections: List<CategoryCorrection> = emptyList(),
        categories: List<AppCategory> = defaults,
    ): Map<String, CategoryAssignment> {
        val model = NaiveBayes.train(AppCategorizer.trainingExamples(apps, categories, corrections))
        return AppCategorizer.assign(apps, categories, corrections, model)
    }

    @Test
    fun `base rules place known apps, the rest goes to Autres`() {
        val result = run(known + unknown)
        assertEquals(CategoryAssignment(id(BuiltInCategory.GAMES), AssignmentSource.BASE), result["com.chess.app"])
        assertEquals(CategoryAssignment(id(BuiltInCategory.SOCIAL), AssignmentSource.BASE), result["com.whatsapp"])
        assertEquals(CategoryAssignment(id(BuiltInCategory.TOOLS), AssignmentSource.BASE), result["com.android.calculator2"])
        assertEquals(CategoryAssignment(other, AssignmentSource.FALLBACK), result[unknown.packageName])
    }

    @Test
    fun `a correction always wins, even over the declared category`() {
        val correction = CategoryCorrection("com.chess.app", id(BuiltInCategory.PRODUCTIVITY), "Chess", 0)
        val result = run(known, listOf(correction))
        assertEquals(CategoryAssignment(id(BuiltInCategory.PRODUCTIVITY), AssignmentSource.CORRECTION), result["com.chess.app"])
    }

    @Test
    fun `R-44 - a neighbour of a corrected app is classified the same`() {
        // Before: nothing says what "Acme Memo" is.
        assertEquals(other, run(known + acmeNotes + acmeChat)[acmeChat.packageName]?.categoryId)

        // The user puts "Acme Carnet" in Social, then installs "Acme Memo" (same developer).
        val corrections = listOf(CategoryCorrection(acmeNotes.packageName, id(BuiltInCategory.SOCIAL), acmeNotes.label))
        val result = run(known + acmeNotes + acmeChat, corrections)
        assertEquals(CategoryAssignment(id(BuiltInCategory.SOCIAL), AssignmentSource.CORRECTION), result[acmeNotes.packageName])
        assertEquals(CategoryAssignment(id(BuiltInCategory.SOCIAL), AssignmentSource.NEIGHBOR), result[acmeChat.packageName])
        // Another developer with the same words is learned by the model.
        assertEquals(
            CategoryAssignment(id(BuiltInCategory.SOCIAL), AssignmentSource.LEARNED),
            run(known + acmeNotes + acmeLike, corrections)[acmeLike.packageName],
        )
        // An unrelated app still goes to "Autres".
        assertEquals(other, run(known + acmeNotes + unknown, corrections)[unknown.packageName]?.categoryId)
    }

    @Test
    fun `a correction is still learned after its app is uninstalled`() {
        val corrections = listOf(CategoryCorrection(acmeNotes.packageName, id(BuiltInCategory.SOCIAL), acmeNotes.label))
        assertEquals(id(BuiltInCategory.SOCIAL), run(known + acmeChat, corrections)[acmeChat.packageName]?.categoryId)
    }

    @Test
    fun `learned guess under the threshold goes to Autres`() {
        val corrections = listOf(CategoryCorrection(acmeNotes.packageName, id(BuiltInCategory.SOCIAL), acmeNotes.label))
        val apps = known + acmeNotes + acmeLike
        val model = NaiveBayes.train(AppCategorizer.trainingExamples(apps, defaults, corrections))
        val strict = AppCategorizer.assign(apps, defaults, corrections, model, threshold = 0.999)
        assertEquals(CategoryAssignment(other, AssignmentSource.FALLBACK), strict[acmeLike.packageName])
        // No model yet (first start): same.
        val none = AppCategorizer.assign(apps, defaults, corrections, model = null)
        assertEquals(CategoryAssignment(other, AssignmentSource.FALLBACK), none[acmeLike.packageName])
    }

    @Test
    fun `training set - corrections weigh 5, rules 1, model guesses and corrected apps not twice`() {
        val corrections = listOf(
            CategoryCorrection("com.chess.app", id(BuiltInCategory.SOCIAL), "Chess", 0),
            CategoryCorrection("gone.app", 999L, "Gone"), // category deleted: ignored
        )
        val examples = AppCategorizer.trainingExamples(known + unknown, defaults, corrections)
        val chess = examples.filter { "p:chess" in it.features }
        assertEquals(listOf(TrainingExample(listOf("w:chess", "p:chess", "c:0"), id(BuiltInCategory.SOCIAL).toString(), AppCategorizer.CORRECTION_WEIGHT)), chess)
        assertTrue(examples.none { "w:truc" in it.features }) // unknown app: not a training example
        assertTrue(examples.none { "w:gone" in it.features })
        assertEquals(known.size, examples.size)
    }

    @Test
    fun `deleted default category - its apps are learned or fall back to Autres`() {
        val withoutGames = defaults.filter { it.builtInKey != BuiltInCategory.GAMES.key }
        val result = run(known, categories = withoutGames)
        assertEquals(other, result["com.chess.app"]?.categoryId)
        // A correction to a deleted category is ignored.
        val gone = run(known, listOf(CategoryCorrection("com.whatsapp", id(BuiltInCategory.GAMES), "WhatsApp")), withoutGames)
        assertEquals(CategoryAssignment(id(BuiltInCategory.SOCIAL), AssignmentSource.BASE), gone["com.whatsapp"])
    }

    @Test
    fun `renamed default category keeps its rules, added category is learned`() {
        val renamed = defaults.map { if (it.builtInKey == BuiltInCategory.GAMES.key) it.copy(name = "Jeux vidéo") else it }
        assertEquals(id(BuiltInCategory.GAMES), run(known, categories = renamed)["com.chess.app"]?.categoryId)

        val work = AppCategory(100L, "Travail", 13)
        val categories = defaults + work
        val corrections = listOf(CategoryCorrection(acmeNotes.packageName, work.id, acmeNotes.label))
        assertEquals(work.id, run(known + acmeNotes + acmeChat, corrections, categories)[acmeChat.packageName]?.categoryId)
    }

    @Test
    fun `no category at all gives no assignment, display order puts Autres last`() {
        assertTrue(AppCategorizer.assign(known, emptyList(), emptyList(), null).isEmpty())
        val shuffled = listOf(defaults.last().copy(position = 0), AppCategory(50L, "Travail", 20)) + defaults.dropLast(1)
        val ordered = AppCategorizer.ordered(shuffled)
        assertEquals("Autres", ordered.last().name)
        assertEquals("Jeux", ordered.first().name)
        assertEquals("Travail", ordered[ordered.size - 2].name)
    }
}
