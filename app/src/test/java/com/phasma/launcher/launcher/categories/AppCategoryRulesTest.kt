package com.phasma.launcher.launcher.categories

import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppCategoryRulesTest {

    @Test
    fun `copied Android category values match ApplicationInfo`() {
        // Compile-time constants of the SDK: inlined, so readable on the JVM.
        assertEquals(-1, ApplicationInfo.CATEGORY_UNDEFINED)
        assertEquals(AppCategoryRules.ANDROID_UNDEFINED, ApplicationInfo.CATEGORY_UNDEFINED)
        val expected = mapOf(
            ApplicationInfo.CATEGORY_GAME to BuiltInCategory.GAMES,
            ApplicationInfo.CATEGORY_AUDIO to BuiltInCategory.AUDIO,
            ApplicationInfo.CATEGORY_VIDEO to BuiltInCategory.VIDEO,
            ApplicationInfo.CATEGORY_IMAGE to BuiltInCategory.PHOTO,
            ApplicationInfo.CATEGORY_SOCIAL to BuiltInCategory.SOCIAL,
            ApplicationInfo.CATEGORY_NEWS to BuiltInCategory.NEWS,
            ApplicationInfo.CATEGORY_MAPS to BuiltInCategory.MAPS,
            ApplicationInfo.CATEGORY_PRODUCTIVITY to BuiltInCategory.PRODUCTIVITY,
            ApplicationInfo.CATEGORY_ACCESSIBILITY to BuiltInCategory.TOOLS,
        )
        expected.forEach { (android, category) -> assertEquals("category $android", category, AppCategoryRules.fromAndroidCategory(android)) }
        assertNull(AppCategoryRules.fromAndroidCategory(ApplicationInfo.CATEGORY_UNDEFINED))
        assertNull(AppCategoryRules.fromAndroidCategory(42))
    }

    @Test
    fun `default list is the French one, Autres last`() {
        assertEquals(
            listOf(
                "Jeux", "Audio", "Vidéo", "Photo", "Social", "Actualités", "Cartes", "Productivité", "Outils",
                "Achats", "Finance", "Santé", "Autres",
            ),
            BuiltInCategory.entries.map { it.defaultName },
        )
        assertEquals(BuiltInCategory.OTHER, BuiltInCategory.ofKey("OTHER"))
        assertNull(BuiltInCategory.ofKey(null))
    }

    @Test
    fun `well-known packages and their sub-packages`() {
        assertEquals(BuiltInCategory.SOCIAL, AppCategoryRules.fromPackage("com.whatsapp"))
        assertEquals(BuiltInCategory.SOCIAL, AppCategoryRules.fromPackage("com.whatsapp.w4b"))
        assertEquals(BuiltInCategory.MAPS, AppCategoryRules.fromPackage("com.google.android.apps.maps"))
        assertEquals(BuiltInCategory.AUDIO, AppCategoryRules.fromPackage("com.spotify.music"))
        // A prefix only matches whole segments.
        assertNull(AppCategoryRules.fromPackage("com.whatsappclone"))
    }

    @Test
    fun `package segments give a category, the last matching segment wins`() {
        assertEquals(BuiltInCategory.TOOLS, AppCategoryRules.fromPackage("com.android.calculator2"))
        assertEquals(BuiltInCategory.FINANCE, AppCategoryRules.fromPackage("fr.ma_banque.mobile"))
        assertEquals(BuiltInCategory.GAMES, AppCategoryRules.fromPackage("com.music.games"))
        assertEquals(BuiltInCategory.HEALTH, AppCategoryRules.fromPackage("fr.Santé.suivi"))
        assertNull(AppCategoryRules.fromPackage("com.example.foo"))
        assertNull(AppCategoryRules.fromPackage("com.gamestop.app")) // not a whole segment
    }

    @Test
    fun `declared Android category comes before the package rules`() {
        assertEquals(BuiltInCategory.VIDEO, AppCategoryRules.base("com.example.music", ApplicationInfo.CATEGORY_VIDEO))
        assertEquals(BuiltInCategory.AUDIO, AppCategoryRules.base("com.example.music", ApplicationInfo.CATEGORY_UNDEFINED))
        assertNull(AppCategoryRules.base("com.example.foo", ApplicationInfo.CATEGORY_UNDEFINED))
    }

    @Test
    fun `features are label words, package segments and the Android category`() {
        assertEquals(
            listOf("w:echecs", "w:club", "p:acme", "p:echecs", "c:0"),
            AppFeatures.of("Échecs Club 2", "com.acme.echecs", 0),
        )
        assertEquals(listOf("w:notes", "p:acme", "p:notes"), AppFeatures.of("Notes", "com.acme.notes", -1))
        assertEquals(emptyList<String>(), AppFeatures.of("", "com.android", -1))
        // Maker names say nothing about the app (review of #70).
        assertEquals(listOf("w:notes", "p:notes"), AppFeatures.of("Samsung Notes", "com.samsung.android.app.notes", 7).dropLast(1))
        assertEquals(listOf("w:traduction", "p:translate"), AppFeatures.of("Google Traduction", "com.google.android.apps.translate", -1))
    }
}
