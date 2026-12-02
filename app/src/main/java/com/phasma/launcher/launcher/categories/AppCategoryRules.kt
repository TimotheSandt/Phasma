package com.phasma.launcher.launcher.categories

import java.text.Normalizer
import java.util.Locale

/**
 * Default categories of the app drawer (T-70, QUESTIONS.md Q-14). [key] is stable and stored in
 * Room (`app_categories.builtInKey`): the user may rename a default category, its rules keep
 * pointing at it. [OTHER] is the fallback and cannot be deleted.
 */
enum class BuiltInCategory(val key: String, val defaultName: String) {
    GAMES("GAMES", "Jeux"),
    AUDIO("AUDIO", "Audio"),
    VIDEO("VIDEO", "Vidéo"),
    PHOTO("PHOTO", "Photo"),
    SOCIAL("SOCIAL", "Social"),
    NEWS("NEWS", "Actualités"),
    MAPS("MAPS", "Cartes"),
    PRODUCTIVITY("PRODUCTIVITY", "Productivité"),
    TOOLS("TOOLS", "Outils"),
    SHOPPING("SHOPPING", "Achats"),
    FINANCE("FINANCE", "Finance"),
    HEALTH("HEALTH", "Santé"),
    OTHER("OTHER", "Autres"),
    ;

    companion object {
        fun ofKey(key: String?): BuiltInCategory? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Base classification (T-70 step 1), pure: the category the developer declared
 * (`ApplicationInfo.category`, Android 8+), then rules on the package name. Null when neither
 * says anything: the learned classifier ([NaiveBayes]) is then tried.
 */
object AppCategoryRules {

    /** `ApplicationInfo.CATEGORY_UNDEFINED`. */
    const val ANDROID_UNDEFINED = -1

    /**
     * `ApplicationInfo.CATEGORY_*` values (API 26; `ACCESSIBILITY` is API 31), copied so the
     * rules stay plain Kotlin (checked in `AppCategoryRulesTest`).
     */
    private val ANDROID: Map<Int, BuiltInCategory> = mapOf(
        0 to BuiltInCategory.GAMES, // CATEGORY_GAME
        1 to BuiltInCategory.AUDIO, // CATEGORY_AUDIO
        2 to BuiltInCategory.VIDEO, // CATEGORY_VIDEO
        3 to BuiltInCategory.PHOTO, // CATEGORY_IMAGE
        4 to BuiltInCategory.SOCIAL, // CATEGORY_SOCIAL
        5 to BuiltInCategory.NEWS, // CATEGORY_NEWS
        6 to BuiltInCategory.MAPS, // CATEGORY_MAPS
        7 to BuiltInCategory.PRODUCTIVITY, // CATEGORY_PRODUCTIVITY
        8 to BuiltInCategory.TOOLS, // CATEGORY_ACCESSIBILITY
    )

    /** Well-known packages (the package itself or any package below it). */
    private val PACKAGES: Map<String, BuiltInCategory> = mapOf(
        "com.whatsapp" to BuiltInCategory.SOCIAL,
        "com.instagram.android" to BuiltInCategory.SOCIAL,
        "com.facebook.katana" to BuiltInCategory.SOCIAL,
        "com.facebook.orca" to BuiltInCategory.SOCIAL,
        "com.snapchat.android" to BuiltInCategory.SOCIAL,
        "com.discord" to BuiltInCategory.SOCIAL,
        "org.telegram.messenger" to BuiltInCategory.SOCIAL,
        "org.thoughtcrime.securesms" to BuiltInCategory.SOCIAL,
        "com.twitter.android" to BuiltInCategory.SOCIAL,
        "com.reddit.frontpage" to BuiltInCategory.SOCIAL,
        "com.spotify.music" to BuiltInCategory.AUDIO,
        "deezer.android.app" to BuiltInCategory.AUDIO,
        "com.netflix.mediaclient" to BuiltInCategory.VIDEO,
        "com.google.android.youtube" to BuiltInCategory.VIDEO,
        "com.google.android.apps.photos" to BuiltInCategory.PHOTO,
        "com.google.android.apps.maps" to BuiltInCategory.MAPS,
        "com.waze" to BuiltInCategory.MAPS,
        "com.google.android.gm" to BuiltInCategory.PRODUCTIVITY,
        "com.google.android.calendar" to BuiltInCategory.PRODUCTIVITY,
        "com.google.android.keep" to BuiltInCategory.PRODUCTIVITY,
        "com.android.chrome" to BuiltInCategory.TOOLS,
        "com.android.vending" to BuiltInCategory.TOOLS,
        "com.amazon.mshop.android.shopping" to BuiltInCategory.SHOPPING,
        "com.ebay.mobile" to BuiltInCategory.SHOPPING,
        "fr.leboncoin" to BuiltInCategory.SHOPPING,
        "fr.vinted" to BuiltInCategory.SHOPPING,
        "com.paypal.android.p2pmobile" to BuiltInCategory.FINANCE,
        "com.google.android.apps.fitness" to BuiltInCategory.HEALTH,
    )

    /** Whole segments of a package name (split on `.`, `_`, `-`) that give a category. */
    private val SEGMENTS: Map<String, BuiltInCategory> = buildMap {
        fun put(category: BuiltInCategory, vararg words: String) = words.forEach { put(it, category) }
        put(BuiltInCategory.GAMES, "game", "games", "gaming", "puzzle", "chess")
        put(BuiltInCategory.AUDIO, "music", "musique", "audio", "podcast", "podcasts", "radio")
        put(BuiltInCategory.VIDEO, "video", "videos", "tv", "movies", "films")
        put(BuiltInCategory.PHOTO, "camera", "camera2", "gallery", "gallery3d", "photo", "photos")
        put(BuiltInCategory.SOCIAL, "social", "chat", "messenger", "messaging", "mms")
        put(BuiltInCategory.NEWS, "news", "actualites", "journal")
        put(BuiltInCategory.MAPS, "maps", "map", "navigation", "gps", "transit")
        put(BuiltInCategory.PRODUCTIVITY, "calendar", "notes", "office", "docs", "email", "mail", "tasks", "todo")
        put(
            BuiltInCategory.TOOLS,
            "calculator", "calculator2", "clock", "deskclock", "settings", "filemanager", "files",
            "documentsui", "flashlight", "weather", "contacts", "dialer", "browser", "vpn",
        )
        put(BuiltInCategory.SHOPPING, "shop", "shopping")
        put(BuiltInCategory.FINANCE, "bank", "banking", "banque", "wallet", "paypal", "finance", "crypto", "bourse")
        put(BuiltInCategory.HEALTH, "health", "fitness", "sante", "medical", "workout")
    }

    /** Base category of an app, or null: declared category first, then the package name. */
    fun base(packageName: String, androidCategory: Int): BuiltInCategory? =
        fromAndroidCategory(androidCategory) ?: fromPackage(packageName)

    fun fromAndroidCategory(androidCategory: Int): BuiltInCategory? = ANDROID[androidCategory]

    fun fromPackage(packageName: String): BuiltInCategory? {
        val pkg = packageName.lowercase(Locale.ROOT)
        PACKAGES.entries.firstOrNull { (prefix, _) -> pkg == prefix || pkg.startsWith("$prefix.") }?.let { return it.value }
        // Last matching segment wins: the app's own name comes after the developer's domain.
        return packageSegments(pkg).lastOrNull { it in SEGMENTS }?.let(SEGMENTS::get)
    }

    /** Lowercase segments of a package name, accents removed (`com.ma_banque` → com, ma, banque). */
    fun packageSegments(packageName: String): List<String> =
        fold(packageName).split('.', '_', '-').filter { it.isNotEmpty() }

    /** Lowercase without accents: « Santé » → « sante ». */
    fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(DIACRITICS, "").lowercase(Locale.ROOT)

    private val DIACRITICS = Regex("\\p{Mn}+")
}
