package com.phasma.launcher.launcher.categories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Propagation of a correction on a phone of about 100 apps ([RealisticPhone], review of #70). */
class RealisticPhoneTest {

    private val categories = BuiltInCategory.entries.mapIndexed { i, c -> AppCategory(i + 1L, c.defaultName, i, c.key) }
    private fun id(c: BuiltInCategory) = categories.first { it.builtInKey == c.key }.id
    private val phone = RealisticPhone.apps

    private fun run(apps: List<CategorizableApp>, corrections: List<CategoryCorrection>): Map<String, CategoryAssignment> {
        val model = NaiveBayes.train(AppCategorizer.trainingExamples(apps, categories, corrections))
        return AppCategorizer.assign(apps, categories, corrections, model)
    }

    private fun correct(app: CategorizableApp, category: BuiltInCategory) =
        CategoryCorrection(app.packageName, id(category), app.label, app.androidCategory)

    @Test
    fun `the phone is realistic - about 100 apps, many unknown to the rules`() {
        assertTrue(phone.size >= 100)
        val unknown = phone.count { AppCategorizer.baseCategoryId(it, categories) == null }
        assertTrue("unknown: $unknown", unknown in 25..50)
    }

    @Test
    fun `R-44 - a correction goes to the other app of the same developer`() {
        val apps = phone + RealisticPhone.studioFirst + RealisticPhone.studioSecond
        val second = RealisticPhone.studioSecond.packageName
        assertEquals(id(BuiltInCategory.OTHER), run(apps, emptyList())[second]?.categoryId)

        val result = run(apps, listOf(correct(RealisticPhone.studioFirst, BuiltInCategory.GAMES)))
        assertEquals(CategoryAssignment(id(BuiltInCategory.GAMES), AssignmentSource.NEIGHBOR), result[second])
        // Installed after the correction: same result (the correction is stored with its label).
        val later = run(phone + RealisticPhone.studioSecond, listOf(correct(RealisticPhone.studioFirst, BuiltInCategory.GAMES)))
        assertEquals(id(BuiltInCategory.GAMES), later[second]?.categoryId)
    }

    @Test
    fun `neighbour rule passes before the declared category`() {
        val clash = phone.first { it.packageName == "com.supercell.clashroyale" }
        val result = run(phone, listOf(correct(clash, BuiltInCategory.SOCIAL)))
        assertEquals(CategoryAssignment(id(BuiltInCategory.SOCIAL), AssignmentSource.NEIGHBOR), result["com.supercell.brawlstars"])
        // Other games stay games.
        assertEquals(CategoryAssignment(id(BuiltInCategory.GAMES), AssignmentSource.BASE), result["com.king.candycrushsaga"])
    }

    @Test
    fun `a correction does not cross a generic prefix`() {
        val photos = phone.first { it.packageName == "com.google.android.apps.photos" }
        val result = run(phone, listOf(correct(photos, BuiltInCategory.SOCIAL)))
        assertEquals(AssignmentSource.CORRECTION, result[photos.packageName]?.source)
        for (pkg in listOf("com.google.android.apps.wellbeing", "com.google.android.apps.translate", "com.google.android.googlequicksearchbox")) {
            assertNotEquals(pkg, id(BuiltInCategory.SOCIAL), result[pkg]?.categoryId)
        }
        assertEquals(CategoryAssignment(id(BuiltInCategory.VIDEO), AssignmentSource.BASE), result["com.google.android.youtube"])

        val notes = phone.first { it.packageName == "com.samsung.android.app.notes" }
        val samsung = run(phone, listOf(correct(notes, BuiltInCategory.FINANCE)))
        assertNotEquals(id(BuiltInCategory.FINANCE), samsung["com.samsung.android.app.tips"]?.categoryId)
        assertNotEquals(id(BuiltInCategory.FINANCE), samsung["com.samsung.android.voc"]?.categoryId)
    }

    @Test
    fun `the model links another developer through one shared label word`() {
        val corrected = CategorizableApp("com.lunastudio.stellar", "Stellar Quest")
        val other = CategorizableApp("net.otherdev.arena", "Quest Arena")
        val result = run(phone + corrected + other, listOf(correct(corrected, BuiltInCategory.GAMES)))
        assertEquals(CategoryAssignment(id(BuiltInCategory.GAMES), AssignmentSource.LEARNED), result[other.packageName])
        // Nothing shared: "Autres".
        val stranger = CategorizableApp("net.nobody.thing", "Truc")
        assertEquals(id(BuiltInCategory.OTHER), run(phone + corrected + stranger, listOf(correct(corrected, BuiltInCategory.GAMES)))[stranger.packageName]?.categoryId)
    }

    @Test
    fun `developer prefix - two segments, generic ones refused`() {
        assertEquals("com.ubisoft", AppCategorizer.developerPrefix("com.ubisoft.hungrysharkevolution"))
        assertEquals("com.whatsapp", AppCategorizer.developerPrefix("com.whatsapp"))
        assertNull(AppCategorizer.developerPrefix("com.google.android.apps.maps"))
        assertNull(AppCategorizer.developerPrefix("com.sec.android.gallery3d"))
        assertNull(AppCategorizer.developerPrefix("com.android.chrome"))
        assertNull(AppCategorizer.developerPrefix("fr.app.truc"))
        assertNull(AppCategorizer.developerPrefix("single"))
    }

    @Test
    fun `two corrected neighbours - the closer package, then the majority, wins`() {
        val corrections = listOf(
            CategoryCorrection("com.ubisoft.rabbids", id(BuiltInCategory.PRODUCTIVITY), "Rabbids Coding"),
            CategoryCorrection("com.ubisoft.rabbids.party", id(BuiltInCategory.SOCIAL), "Rabbids Party"),
            CategoryCorrection("com.ubisoft.just", id(BuiltInCategory.AUDIO), "Just Dance"),
            CategoryCorrection("com.ubisoft.ac", id(BuiltInCategory.AUDIO), "AC"),
        )
        assertEquals(id(BuiltInCategory.SOCIAL), AppCategorizer.neighbourCategoryId(CategorizableApp("com.ubisoft.rabbids.party.two", "X"), corrections))
        assertEquals(id(BuiltInCategory.AUDIO), AppCategorizer.neighbourCategoryId(CategorizableApp("com.ubisoft.hungryshark", "X"), corrections))
        assertNull(AppCategorizer.neighbourCategoryId(CategorizableApp("com.king.candy", "X"), corrections))
    }
}
