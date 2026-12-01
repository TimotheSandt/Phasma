package com.phasma.launcher.launcher.categories

/** A category of the drawer (row of `app_categories`). [builtInKey]: [BuiltInCategory.key], null for one the user added. */
data class AppCategory(val id: Long, val name: String, val position: Int, val builtInKey: String? = null) {
    val isOther: Boolean get() = builtInKey == BuiltInCategory.OTHER.key
}

/**
 * A correction by the user (row of `app_category_overrides`): [packageName] goes to [categoryId].
 * [label] and [androidCategory] are kept so the classifier still learns from it once the app is
 * uninstalled (installing a similar app later).
 */
data class CategoryCorrection(
    val packageName: String,
    val categoryId: Long,
    val label: String,
    val androidCategory: Int = AppCategoryRules.ANDROID_UNDEFINED,
)

/** What the categorizer needs to know about an installed app. */
data class CategorizableApp(
    val packageName: String,
    val label: String,
    val androidCategory: Int = AppCategoryRules.ANDROID_UNDEFINED,
) {
    val features: List<String> get() = AppFeatures.of(label, packageName, androidCategory)
}

/** Why an app is in its category. */
enum class AssignmentSource { CORRECTION, BASE, LEARNED, FALLBACK }

data class CategoryAssignment(val categoryId: Long, val source: AssignmentSource)

/**
 * Category of each app (T-70), pure. Order (QUESTIONS.md Q-14 and Q-36):
 * 1. the user's correction, always;
 * 2. the base rules ([AppCategoryRules]), when their category still exists;
 * 3. the learned model, when its posterior reaches [THRESHOLD];
 * 4. "Autres".
 */
object AppCategorizer {

    /** Weight of a correction in training, against 1 for an app classified by the rules. */
    const val CORRECTION_WEIGHT = 3.0

    /** Below this posterior, the model's guess is not used and the app goes to "Autres". */
    const val THRESHOLD = 0.6

    fun otherId(categories: List<AppCategory>): Long? = categories.firstOrNull { it.isOther }?.id

    /** Category id given by the base rules, null when they say nothing or their category was deleted. */
    fun baseCategoryId(app: CategorizableApp, categories: List<AppCategory>): Long? {
        val builtIn = AppCategoryRules.base(app.packageName, app.androidCategory) ?: return null
        return categories.firstOrNull { it.builtInKey == builtIn.key }?.id
    }

    /**
     * Training set: every correction whose category still exists (weight [CORRECTION_WEIGHT],
     * installed or not), then every installed app without correction that the base rules classify
     * (weight 1). Apps placed by the model itself are not used: it would only learn its own guesses.
     */
    fun trainingExamples(
        apps: List<CategorizableApp>,
        categories: List<AppCategory>,
        corrections: List<CategoryCorrection>,
    ): List<TrainingExample> {
        val ids = categories.mapTo(HashSet()) { it.id }
        val corrected = corrections.filter { it.categoryId in ids }
        val correctedPackages = corrected.mapTo(HashSet()) { it.packageName }
        val fromCorrections = corrected.map {
            TrainingExample(AppFeatures.of(it.label, it.packageName, it.androidCategory), it.categoryId.toString(), CORRECTION_WEIGHT)
        }
        val fromRules = apps.distinctBy { it.packageName }
            .filter { it.packageName !in correctedPackages }
            .mapNotNull { app -> baseCategoryId(app, categories)?.let { TrainingExample(app.features, it.toString()) } }
        return (fromCorrections + fromRules).filter { it.features.isNotEmpty() }
    }

    /** Category of every app, by package name. Empty when there is no category at all (not seeded yet). */
    fun assign(
        apps: List<CategorizableApp>,
        categories: List<AppCategory>,
        corrections: List<CategoryCorrection>,
        model: NaiveBayesModel?,
        threshold: Double = THRESHOLD,
    ): Map<String, CategoryAssignment> {
        val other = otherId(categories) ?: categories.firstOrNull()?.id ?: return emptyMap()
        val ids = categories.mapTo(HashSet()) { it.id }
        val byPackage = corrections.filter { it.categoryId in ids }.associateBy { it.packageName }
        return apps.associate { app ->
            app.packageName to assignOne(app, categories, byPackage[app.packageName], model, threshold, ids, other)
        }
    }

    private fun assignOne(
        app: CategorizableApp,
        categories: List<AppCategory>,
        correction: CategoryCorrection?,
        model: NaiveBayesModel?,
        threshold: Double,
        ids: Set<Long>,
        other: Long,
    ): CategoryAssignment {
        correction?.let { return CategoryAssignment(it.categoryId, AssignmentSource.CORRECTION) }
        baseCategoryId(app, categories)?.let { return CategoryAssignment(it, AssignmentSource.BASE) }
        val learned = model?.predict(app.features, threshold)?.label?.toLongOrNull()?.takeIf { it in ids }
        return if (learned != null) CategoryAssignment(learned, AssignmentSource.LEARNED)
        else CategoryAssignment(other, AssignmentSource.FALLBACK)
    }

    /** Categories in display order: by position, "Autres" always last. */
    fun ordered(categories: List<AppCategory>): List<AppCategory> =
        categories.sortedWith(compareBy<AppCategory> { it.isOther }.thenBy { it.position }.thenBy { it.id })
}

/** Drawer filtering (T-70): search on the label, then the selected category (null = "Toutes"). */
object AppDrawerFilter {

    fun <T> filter(
        apps: List<T>,
        query: String,
        categoryId: Long?,
        assignment: Map<String, CategoryAssignment>,
        label: (T) -> String,
        packageName: (T) -> String,
    ): List<T> = apps.filter { app ->
        label(app).contains(query.trim(), ignoreCase = true) &&
            (categoryId == null || assignment[packageName(app)]?.categoryId == categoryId)
    }

    /** Number of apps per category, for the chips. */
    fun <T> counts(apps: List<T>, assignment: Map<String, CategoryAssignment>, packageName: (T) -> String): Map<Long, Int> =
        apps.mapNotNull { assignment[packageName(it)]?.categoryId }.groupingBy { it }.eachCount()
}

/** Validation of a category name typed by the user (T-70). */
object CategoryNames {

    const val MAX_LENGTH = 30

    sealed interface Result {
        data class Valid(val name: String) : Result
        data object Empty : Result
        data object TooLong : Result
        data object Duplicate : Result
    }

    /** Trimmed [name] if it is not empty, not too long and not already used (case and accents ignored), except by [exceptId]. */
    fun validate(name: String, existing: List<AppCategory>, exceptId: Long? = null): Result {
        val trimmed = name.trim().replace(Regex("\\s+"), " ")
        if (trimmed.isEmpty()) return Result.Empty
        if (trimmed.length > MAX_LENGTH) return Result.TooLong
        val folded = AppCategoryRules.fold(trimmed)
        if (existing.any { it.id != exceptId && AppCategoryRules.fold(it.name) == folded }) return Result.Duplicate
        return Result.Valid(trimmed)
    }

    fun message(result: Result): String? = when (result) {
        is Result.Valid -> null
        Result.Empty -> "Le nom ne peut pas être vide"
        Result.TooLong -> "${MAX_LENGTH} caractères au plus"
        Result.Duplicate -> "Une catégorie porte déjà ce nom"
    }
}
