package com.phasma.launcher.launcher.categories

import org.junit.Assert.assertEquals
import org.junit.Test

class AppDrawerFilterTest {

    private data class App(val packageName: String, val label: String)

    private val apps = listOf(App("a", "Agenda"), App("b", "Banque"), App("c", "Calculatrice"), App("d", "Candy"))
    private val assignment = mapOf(
        "a" to CategoryAssignment(1, AssignmentSource.BASE),
        "b" to CategoryAssignment(2, AssignmentSource.CORRECTION),
        "c" to CategoryAssignment(1, AssignmentSource.LEARNED),
        "d" to CategoryAssignment(3, AssignmentSource.FALLBACK),
    )

    private fun filter(query: String, category: Long?) =
        AppDrawerFilter.filter(apps, query, category, assignment, App::label, App::packageName).map { it.packageName }

    @Test
    fun `Toutes keeps every app in order, a category keeps its apps`() {
        assertEquals(listOf("a", "b", "c", "d"), filter("", null))
        assertEquals(listOf("a", "c"), filter("", 1))
        assertEquals(listOf("b"), filter("", 2))
        assertEquals(emptyList<String>(), filter("", 42))
    }

    @Test
    fun `search and category combine, search ignores case and surrounding spaces`() {
        assertEquals(listOf("c", "d"), filter("ca", null))
        assertEquals(listOf("c"), filter(" CA ", 1))
        assertEquals(emptyList<String>(), filter("banque", 1))
    }

    @Test
    fun `an app without assignment only shows under Toutes`() {
        val withNew = apps + App("e", "Éditeur")
        assertEquals(listOf("e"), AppDrawerFilter.filter(withNew, "di", null, assignment, App::label, App::packageName).map { it.packageName })
        assertEquals(listOf("a", "c"), AppDrawerFilter.filter(withNew, "", 1, assignment, App::label, App::packageName).map { it.packageName })
    }

    @Test
    fun `apps per category keep their order, an app not classified yet is in none`() {
        val byCategory = AppDrawerFilter.byCategory(apps + App("e", "Éditeur"), assignment, App::packageName)
        assertEquals(mapOf(1L to 2, 2L to 1, 3L to 1), byCategory.mapValues { it.value.size })
        assertEquals(listOf("a", "c"), byCategory.getValue(1L).map { it.packageName })
        assertEquals(null, byCategory.values.flatten().firstOrNull { it.packageName == "e" })
    }

    @Test
    fun `category names - trimmed, not empty, not too long, unique ignoring case and accents`() {
        val existing = listOf(AppCategory(1, "Santé", 0, "HEALTH"), AppCategory(2, "Jeux", 1, "GAMES"))
        assertEquals(CategoryNames.Result.Valid("Travail perso"), CategoryNames.validate("  Travail   perso ", existing))
        assertEquals(CategoryNames.Result.Empty, CategoryNames.validate("   ", existing))
        assertEquals(CategoryNames.Result.TooLong, CategoryNames.validate("x".repeat(31), existing))
        assertEquals(CategoryNames.Result.Valid("x".repeat(30)), CategoryNames.validate("x".repeat(30), existing))
        assertEquals(CategoryNames.Result.Duplicate, CategoryNames.validate("sante", existing))
        assertEquals(CategoryNames.Result.Duplicate, CategoryNames.validate("JEUX", existing))
        // Renaming a category to itself (other case) is allowed.
        assertEquals(CategoryNames.Result.Valid("jeux"), CategoryNames.validate("jeux", existing, exceptId = 2))
    }
}
