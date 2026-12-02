package com.phasma.launcher.launcher.categories

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException

/**
 * Saved [NaiveBayesModel] of the drawer (T-70): one JSON file in the app's private storage
 * (`files/app_category_model.json`, QUESTIONS.md Q-36). Written to a temporary file then renamed,
 * so a crash mid-write leaves the previous model. Call off the main thread.
 */
class ClassifierStore(private val file: File) {

    /** The saved model, or null when there is none or it cannot be read (it is then trained again). */
    fun load(): NaiveBayesModel? = try {
        if (!file.exists()) null else decode(file.readText())
    } catch (e: IOException) {
        null
    } catch (e: RuntimeException) {
        null // corrupt or older format: retrained from the examples
    }

    fun save(model: NaiveBayesModel) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(encode(model))
        if (!tmp.renameTo(file)) {
            file.delete()
            if (!tmp.renameTo(file)) throw IOException("cannot replace ${file.name}")
        }
    }

    companion object {
        const val FILE_NAME = "app_category_model.json"
        private const val VERSION = 1

        fun encode(model: NaiveBayesModel): String = JsonObject().apply {
            addProperty("version", VERSION)
            addProperty("alpha", model.alpha)
            addProperty("trainingKey", model.trainingKey)
            add("labelWeights", JsonObject().apply { model.labelWeights.forEach { (k, v) -> addProperty(k, v) } })
            add(
                "featureCounts",
                JsonObject().apply {
                    model.featureCounts.forEach { (label, counts) ->
                        add(label, JsonObject().apply { counts.forEach { (f, c) -> addProperty(f, c) } })
                    }
                },
            )
        }.toString()

        fun decode(text: String): NaiveBayesModel? {
            val root = JsonParser.parseString(text).asJsonObject
            if (root.get("version")?.asInt != VERSION) return null
            return NaiveBayesModel(
                alpha = root.get("alpha").asDouble,
                labelWeights = root.getAsJsonObject("labelWeights").entrySet().associate { it.key to it.value.asDouble },
                featureCounts = root.getAsJsonObject("featureCounts").entrySet().associate { (label, counts) ->
                    label to counts.asJsonObject.entrySet().associate { it.key to it.value.asDouble }
                },
                trainingKey = root.get("trainingKey").asString,
            )
        }
    }
}
