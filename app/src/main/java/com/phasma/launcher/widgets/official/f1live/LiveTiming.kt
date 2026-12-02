package com.phasma.launcher.widgets.official.f1live

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.Base64
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/**
 * SignalR Core JSON protocol, as the F1 live timing feed speaks it (T-95). Pure, tested on the JVM.
 * Records end with the 0x1E separator.
 */
object SignalR {
    const val SEPARATOR = '\u001e'
    const val HANDSHAKE = "{\"protocol\":\"json\",\"version\":1}\u001e"
    const val PING = "{\"type\":6}\u001e"

    /** Topics asked to the feed. `.z` topics come compressed ([inflate]). */
    val TOPICS = listOf(
        "Heartbeat", "DriverList", "TimingData", "TimingAppData", "TimingStats", "LapCount", "SessionInfo",
        "SessionStatus", "TrackStatus", "ExtrapolatedClock", "RaceControlMessages", "ChampionshipPrediction", "TopThree",
    )

    fun subscribe(invocationId: String = "1"): String {
        val args = JsonArray().apply { add(JsonArray().apply { TOPICS.forEach(::add) }) }
        val obj = JsonObject().apply {
            addProperty("type", 1)
            addProperty("invocationId", invocationId)
            addProperty("target", "Subscribe")
            add("arguments", args)
        }
        return obj.toString() + SEPARATOR
    }

    /** One message received. */
    sealed interface Message {
        /** Handshake answer (`{}`), or with an error. */
        data class Handshake(val error: String?) : Message
        /** `feed` invocation: one topic update, with the feed's time. */
        data class Feed(val topic: String, val data: JsonElement, val at: Instant?) : Message
        /** Completion of Subscribe: the full current state of each topic. */
        data class Snapshot(val topics: Map<String, JsonElement>) : Message
        data object Ping : Message
        data class Close(val error: String?) : Message
        data class Other(val type: Int) : Message
    }

    /** Messages of one WebSocket text frame (several records may be glued together). */
    fun parse(frame: String): List<Message> = frame.split(SEPARATOR).filter { it.isNotBlank() }.mapNotNull(::parseRecord)

    private fun parseRecord(record: String): Message? {
        val obj = try {
            JsonParser.parseString(record).takeIf(JsonElement::isJsonObject)?.asJsonObject
        } catch (e: JsonParseException) {
            null
        } ?: return null
        val type = obj.get("type")?.takeIf { it.isJsonPrimitive }?.asInt
            ?: return Message.Handshake(obj.get("error")?.takeIf { it.isJsonPrimitive }?.asString)
        return when (type) {
            1 -> {
                if (obj.get("target")?.asString?.equals("feed", ignoreCase = true) != true) return Message.Other(1)
                val args = obj.getAsJsonArray("arguments") ?: return null
                if (args.size() < 2) return null
                val topic = args[0].asString
                Message.Feed(topic, decode(topic, args[1]), args.takeIf { it.size() > 2 }?.get(2)?.takeIf { it.isJsonPrimitive }?.asString?.let(::instant))
            }
            3 -> {
                val result = obj.get("result")?.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return Message.Snapshot(emptyMap())
                Message.Snapshot(result.entrySet().associate { (topic, value) -> topic to decode(topic, value) })
            }
            6 -> Message.Ping
            7 -> Message.Close(obj.get("error")?.takeIf { it.isJsonPrimitive }?.asString)
            else -> Message.Other(type)
        }
    }

    /** A `.z` topic is base64 of raw deflate of JSON; others are JSON as is. */
    fun decode(topic: String, value: JsonElement): JsonElement {
        if (!topic.endsWith(".z") || !value.isJsonPrimitive) return value
        return try {
            JsonParser.parseString(inflate(value.asString))
        } catch (e: IllegalArgumentException) {
            JsonNull.INSTANCE
        } catch (e: DataFormatException) {
            JsonNull.INSTANCE
        } catch (e: JsonParseException) {
            JsonNull.INSTANCE
        }
    }

    fun inflate(base64: String): String {
        val inflater = Inflater(true)
        try {
            inflater.setInput(Base64.getDecoder().decode(base64))
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_INFLATED) throw DataFormatException("too large")
            }
            return out.toString(Charsets.UTF_8.name())
        } finally {
            inflater.end()
        }
    }

    private const val MAX_INFLATED = 4 * 1024 * 1024

    private fun instant(text: String): Instant? = try {
        Instant.parse(text)
    } catch (e: DateTimeParseException) {
        null
    }
}

/**
 * Merge of the feed's partial updates into the full state of a topic (T-95), as the official
 * clients do: objects merged key by key; an object update applied to an array updates its items
 * by index (`{"Sectors":{"1":{…}}}`); `_deleted` lists keys to remove. Pure.
 */
object LiveMerge {

    fun merge(base: JsonElement?, update: JsonElement): JsonElement {
        if (base == null || base.isJsonNull) return update.deepCopy()
        if (update.isJsonObject && base.isJsonObject) {
            val result = base.asJsonObject.deepCopy()
            val u = update.asJsonObject
            u.get("_deleted")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { result.remove(it.asString) }
            for ((key, value) in u.entrySet()) {
                if (key == "_deleted") continue
                result.add(key, merge(result.get(key), value))
            }
            return result
        }
        if (update.isJsonObject && base.isJsonArray) {
            val result = base.asJsonArray.deepCopy()
            for ((key, value) in update.asJsonObject.entrySet()) {
                val index = key.toIntOrNull() ?: continue
                while (result.size() <= index) result.add(JsonNull.INSTANCE)
                result.set(index, merge(result.get(index), value))
            }
            return result
        }
        return update.deepCopy()
    }
}
