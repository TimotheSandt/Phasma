package com.phasma.launcher.launcher.categories

import java.security.MessageDigest
import kotlin.math.exp
import kotlin.math.ln

/**
 * Features of an app for the learned classifier (T-70 step 3): words of the label (`w:`),
 * segments of the package name (`p:`) and the declared Android category (`c:`). Lowercase,
 * without accents, each at most once.
 */
object AppFeatures {

    /** Segments that say nothing about an app: domains and generic words. */
    private val PACKAGE_STOPWORDS = setOf(
        "com", "org", "net", "io", "fr", "de", "co", "uk", "me", "www", "android", "app", "apps",
        "mobile", "free", "pro", "lite", "the",
    )

    /**
     * Names of makers and platforms ([AppCategorizer.GENERIC_PREFIXES]: google, samsung…): shared
     * by apps of every kind, they would carry a correction across natures (review of #70).
     */
    private val GENERIC_BRANDS: Set<String> = AppCategorizer.GENERIC_PREFIXES.mapTo(HashSet()) { it.substringAfter('.') }

    fun of(label: String, packageName: String, androidCategory: Int): List<String> = buildList {
        WORD_SPLIT.split(AppCategoryRules.fold(label))
            .filter { it.length >= 2 && !it.all(Char::isDigit) && it !in GENERIC_BRANDS }
            .forEach { add("w:$it") }
        AppCategoryRules.packageSegments(packageName)
            .filter { it.length >= 2 && it !in PACKAGE_STOPWORDS && it !in GENERIC_BRANDS && !it.all(Char::isDigit) }
            .forEach { add("p:$it") }
        if (androidCategory != AppCategoryRules.ANDROID_UNDEFINED) add("c:$androidCategory")
    }.distinct()

    private val WORD_SPLIT = Regex("[^\\p{L}\\p{N}]+")
}

/** One training document: its [features], its [label] (a category id) and how much it counts. */
data class TrainingExample(val features: List<String>, val label: String, val weight: Double = 1.0)

/** Most likely label and its posterior probability (0..1). */
data class Prediction(val label: String, val probability: Double)

/**
 * Multinomial naive Bayes model (T-70), plain data so it can be saved as JSON
 * ([ClassifierStore]). [featureCounts]: label → feature → weighted count; [labelWeights]: label →
 * sum of the weights of its examples (the prior). [trainingKey] identifies the examples it was
 * trained on: [NaiveBayes.keyOf].
 */
data class NaiveBayesModel(
    val alpha: Double,
    val labelWeights: Map<String, Double>,
    val featureCounts: Map<String, Map<String, Double>>,
    val trainingKey: String,
) {
    /** Every feature seen in training. */
    val vocabulary: Set<String> by lazy { featureCounts.values.flatMapTo(HashSet()) { it.keys } }

    private val featureTotals: Map<String, Double> by lazy { featureCounts.mapValues { it.value.values.sum() } }

    /**
     * Posterior of each label for [features], highest first. Features never seen in training are
     * ignored; with none left (or an empty model) there is no evidence and the result is empty.
     */
    fun posteriors(features: List<String>): List<Prediction> {
        val known = features.distinct().filter { it in vocabulary }
        if (known.isEmpty() || labelWeights.isEmpty()) return emptyList()
        val totalWeight = labelWeights.values.sum()
        val v = vocabulary.size
        val logScores = labelWeights.keys.sorted().associateWith { label ->
            val counts = featureCounts[label].orEmpty()
            val denominator = (featureTotals[label] ?: 0.0) + alpha * v
            ln(labelWeights.getValue(label) / totalWeight) +
                known.sumOf { f -> ln(((counts[f] ?: 0.0) + alpha) / denominator) }
        }
        val max = logScores.values.max()
        val unnormalized = logScores.mapValues { exp(it.value - max) }
        val sum = unnormalized.values.sum()
        return unnormalized.map { (label, p) -> Prediction(label, p / sum) }
            .sortedWith(compareByDescending<Prediction> { it.probability }.thenBy { it.label })
    }

    /** Best label when its posterior is at least [threshold]; null otherwise (the app goes to "Autres"). */
    fun predict(features: List<String>, threshold: Double): Prediction? =
        posteriors(features).firstOrNull()?.takeIf { it.probability >= threshold }
}

/** Training of [NaiveBayesModel], pure and deterministic (same examples, same model). */
object NaiveBayes {

    /** Laplace smoothing: small, so one correction weighs enough against the default rules (Q-36). */
    const val DEFAULT_ALPHA = 0.5

    fun train(examples: List<TrainingExample>, alpha: Double = DEFAULT_ALPHA): NaiveBayesModel {
        val labelWeights = sortedMapOf<String, Double>()
        val featureCounts = sortedMapOf<String, MutableMap<String, Double>>()
        for (example in examples) {
            if (example.weight <= 0.0 || example.features.isEmpty()) continue
            labelWeights.merge(example.label, example.weight, Double::plus)
            val counts = featureCounts.getOrPut(example.label) { sortedMapOf() }
            example.features.distinct().forEach { counts.merge(it, example.weight, Double::plus) }
        }
        return NaiveBayesModel(alpha, labelWeights, featureCounts.mapValues { it.value.toMap() }, keyOf(examples, alpha))
    }

    /**
     * SHA-256 of the examples (order ignored) and [alpha]: a saved model whose key matches the
     * current examples is up to date and needs no new training.
     */
    fun keyOf(examples: List<TrainingExample>, alpha: Double = DEFAULT_ALPHA): String {
        val canonical = examples
            .map { e -> "${e.label}|${e.weight}|${e.features.distinct().sorted().joinToString(",")}" }
            .sorted()
            .joinToString("\n", prefix = "alpha=$alpha\n")
        return MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
