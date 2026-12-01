package com.phasma.launcher.launcher.categories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NaiveBayesTest {

    private fun ex(label: String, vararg features: String, weight: Double = 1.0) = TrainingExample(features.toList(), label, weight)

    private val toy = listOf(
        ex("games", "w:chess", "w:puzzle"),
        ex("games", "w:chess", "w:club"),
        ex("games", "w:puzzle", "w:quest"),
        ex("music", "w:radio", "w:music"),
        ex("music", "w:music", "w:player"),
        ex("music", "w:radio", "w:podcast"),
    )

    @Test
    fun `toy examples are classified as expected`() {
        val model = NaiveBayes.train(toy)
        assertEquals("games", model.predict(listOf("w:chess", "w:quest"), 0.6)?.label)
        assertEquals("music", model.predict(listOf("w:radio", "w:player"), 0.6)?.label)
        val posteriors = model.posteriors(listOf("w:chess"))
        assertEquals(1.0, posteriors.sumOf { it.probability }, 1e-9)
        assertTrue(posteriors.first().probability > 0.8)
    }

    @Test
    fun `training is deterministic and the key ignores example order`() {
        val a = NaiveBayes.train(toy)
        val b = NaiveBayes.train(toy.reversed())
        assertEquals(a.trainingKey, b.trainingKey)
        assertEquals(a.featureCounts, b.featureCounts)
        assertEquals(a.labelWeights, b.labelWeights)
        assertEquals(a.posteriors(listOf("w:chess", "w:radio")), b.posteriors(listOf("w:chess", "w:radio")))
        assertNotEquals(a.trainingKey, NaiveBayes.train(toy + ex("music", "w:jazz")).trainingKey)
        assertNotEquals(a.trainingKey, NaiveBayes.keyOf(toy, alpha = 1.0))
    }

    @Test
    fun `unknown features give no prediction`() {
        val model = NaiveBayes.train(toy)
        assertTrue(model.posteriors(listOf("w:weather")).isEmpty())
        assertNull(model.predict(listOf("w:weather"), 0.0))
        assertNull(NaiveBayes.train(emptyList()).predict(listOf("w:chess"), 0.0))
    }

    @Test
    fun `a correction moves an ambiguous app`() {
        val app = listOf("w:music", "w:quiz")
        val before = NaiveBayes.train(toy)
        assertEquals("music", before.predict(app, 0.5)?.label)
        // The user puts a "quiz" app in games, weighted like a correction (AppCategorizer.CORRECTION_WEIGHT).
        val after = NaiveBayes.train(toy + ex("games", "w:quiz", "w:trivia", weight = AppCategorizer.CORRECTION_WEIGHT))
        assertEquals("games", after.predict(app, 0.5)?.label)
    }

    @Test
    fun `below the threshold the model gives nothing`() {
        val model = NaiveBayes.train(toy)
        // One feature from each class: about 50 / 50.
        val mixed = listOf("w:chess", "w:radio")
        val best = model.posteriors(mixed).first()
        assertTrue("p = ${best.probability}", best.probability < 0.6)
        assertNull(model.predict(mixed, 0.6))
        assertEquals(best, model.predict(mixed, 0.0))
    }

    @Test
    fun `model survives a JSON round trip`() {
        val model = NaiveBayes.train(toy)
        val decoded = ClassifierStore.decode(ClassifierStore.encode(model))!!
        assertEquals(model, decoded)
        assertEquals(model.posteriors(listOf("w:chess")), decoded.posteriors(listOf("w:chess")))
    }
}
