package com.phasma.launcher.screenstates

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.time.DayOfWeek
import java.util.Locale

/**
 * What makes a Screen State active (spec 01 §2.5, T-45). Stored as JSON in
 * `ScreenStateEntity.triggerJson` and read with [StateTriggerCodec].
 */
sealed interface StateTrigger {

    /** Only the user activates and deactivates it. Also the meaning of the legacy `"{}"`. */
    data object Manual : StateTrigger

    /** A field of a JSON widget reaches a value (`eq`, `gt`, `lt`, `contains`). */
    data class Api(val condition: ApiCondition) : StateTrigger

    /** Active during the time slots. */
    data class Scheduled(val schedule: Schedule) : StateTrigger

    /** The schedule opens a window, the API condition confirms the activation. */
    data class Combined(val schedule: Schedule, val condition: ApiCondition) : StateTrigger

    /** Active while a matching event of the phone's calendar is in progress (T-93). */
    data class Calendar(val condition: CalendarCondition) : StateTrigger

    /**
     * Several conditions (T-102): [all] = every part met (ET), else at least one (OU). Parts are
     * [Api], [Scheduled], [Combined] or [Calendar] (never nested, never manual).
     */
    data class Conditions(val all: Boolean, val parts: List<StateTrigger>) : StateTrigger {
        init {
            require(parts.isNotEmpty()) { "no condition" }
            require(parts.all { it is Api || it is Scheduled || it is Combined || it is Calendar }) { "unsupported condition" }
        }
    }

    /** Stored JSON that cannot be read: never evaluated (behaves like [Manual]), kept for the editor. */
    data class Invalid(val reason: String) : StateTrigger

    /** True when the evaluator watches this trigger. */
    val isAutomatic: Boolean get() = this is Api || this is Scheduled || this is Combined || this is Calendar || this is Conditions

    /**
     * True when the trigger has a time window (schedule slots or calendar events): closing it ends
     * the event of a suspended state at once, without the API grace delay (Q-16).
     */
    val hasWindow: Boolean get() = scheduleOrNull != null || this is Calendar || (this is Conditions && parts.any { it.hasWindow })

    /** Schedule part, if any: closing it ends the event of a suspended state (Q-16). */
    val scheduleOrNull: Schedule?
        get() = when (this) {
            is Scheduled -> schedule
            is Combined -> schedule
            else -> null
        }
}

/**
 * Condition on one field of one JSON widget: `widget_data[widgetId].valuesJson[field] <operator> value`.
 * Operators and the non-numeric rule: [TriggerConditions].
 */
data class ApiCondition(
    val widgetId: String,
    val field: String,
    val operator: String,
    val value: String,
)

/**
 * Calendar condition (T-93): an event whose title or location contains [keyword] (comma-separated
 * alternatives, case and accents ignored; blank = any event) is in progress, or starts within
 * [leadMinutes]. All-day events count only with [includeAllDay].
 */
data class CalendarCondition(
    val keyword: String = "",
    val leadMinutes: Int = 0,
    val includeAllDay: Boolean = false,
    /** Calendars counted (T-103, « groupes » : Travail, Famille…); empty = every visible calendar. */
    val calendarIds: Set<Long> = emptySet(),
) {
    init {
        require(leadMinutes in 0..MAX_LEAD_MINUTES) { "leadMinutes out of range: $leadMinutes" }
    }

    companion object {
        const val MAX_LEAD_MINUTES = 240
    }
}

/** Weekly time slots, in the device's time zone. Empty means never open. */
data class Schedule(val slots: List<TimeSlot>)

/**
 * A weekly time slot: from [startMinute] (included) to [endMinute] (excluded), minutes since midnight
 * (0..1439). If `endMinute <= startMinute` the slot crosses midnight and ends the next day;
 * `startMinute == endMinute` is a full 24 h. [days] are the days the slot **starts**.
 */
data class TimeSlot(
    val days: Set<DayOfWeek>,
    val startMinute: Int,
    val endMinute: Int,
) {
    init {
        require(startMinute in 0 until MINUTES_PER_DAY) { "startMinute out of range: $startMinute" }
        require(endMinute in 0 until MINUTES_PER_DAY) { "endMinute out of range: $endMinute" }
    }

    companion object {
        const val MINUTES_PER_DAY = 24 * 60
    }
}

/**
 * JSON form of [StateTrigger] (documented in docs/ARCHITECTURE.md, Screen States):
 * ```
 * {"type":"manual"}
 * {"type":"api","condition":{"widgetId":"w1","field":"status","operator":"eq","value":"active"}}
 * {"type":"schedule","slots":[{"days":["SATURDAY","SUNDAY"],"start":"13:30","end":"16:00"}]}
 * {"type":"combined","slots":[…],"condition":{…}}
 * {"type":"calendar","calendar":{"keyword":"Réunion","lead":10,"allDay":false,"calendars":[3,7]}}
 * {"type":"all","conditions":[{"type":"api",…},{"type":"calendar",…}]}   // "any" for OU (T-102)
 * ```
 * An empty object `{}` (default column value) is [StateTrigger.Manual].
 */
object StateTriggerCodec {

    private val OPERATORS = setOf("eq", "gt", "lt", "contains")
    private val TIME = Regex("""^(\d{2}):(\d{2})$""")

    fun decode(json: String): StateTrigger = try {
        val root = JsonParser.parseString(json.ifBlank { "{}" })
        if (!root.isJsonObject) throw IllegalArgumentException("not a JSON object")
        val obj = root.asJsonObject
        when (val type = obj.string("type")) {
            null -> if (obj.size() == 0) StateTrigger.Manual else throw IllegalArgumentException("missing type")
            "manual" -> StateTrigger.Manual
            "api" -> StateTrigger.Api(condition(obj))
            "schedule" -> StateTrigger.Scheduled(schedule(obj))
            "combined" -> StateTrigger.Combined(schedule(obj), condition(obj))
            "calendar" -> StateTrigger.Calendar(calendar(obj))
            "all", "any" -> StateTrigger.Conditions(type == "all", parts(obj))
            else -> throw IllegalArgumentException("unknown type: $type")
        }
    } catch (e: JsonParseException) {
        StateTrigger.Invalid(e.message ?: "invalid JSON")
    } catch (e: IllegalArgumentException) {
        StateTrigger.Invalid(e.message ?: "invalid trigger")
    } catch (e: IllegalStateException) {
        StateTrigger.Invalid(e.message ?: "invalid trigger")
    } catch (e: UnsupportedOperationException) {
        StateTrigger.Invalid(e.message ?: "invalid trigger")
    }

    fun encode(trigger: StateTrigger): String {
        val obj = JsonObject()
        when (trigger) {
            StateTrigger.Manual -> obj.addProperty("type", "manual")
            is StateTrigger.Api -> {
                obj.addProperty("type", "api")
                obj.add("condition", trigger.condition.toJson())
            }
            is StateTrigger.Scheduled -> {
                obj.addProperty("type", "schedule")
                obj.add("slots", trigger.schedule.toJson())
            }
            is StateTrigger.Combined -> {
                obj.addProperty("type", "combined")
                obj.add("slots", trigger.schedule.toJson())
                obj.add("condition", trigger.condition.toJson())
            }
            is StateTrigger.Calendar -> {
                obj.addProperty("type", "calendar")
                obj.add(
                    "calendar",
                    JsonObject().apply {
                        addProperty("keyword", trigger.condition.keyword)
                        addProperty("lead", trigger.condition.leadMinutes)
                        addProperty("allDay", trigger.condition.includeAllDay)
                        if (trigger.condition.calendarIds.isNotEmpty()) {
                            add("calendars", JsonArray().apply { trigger.condition.calendarIds.sorted().forEach { add(it) } })
                        }
                    },
                )
            }
            is StateTrigger.Conditions -> {
                obj.addProperty("type", if (trigger.all) "all" else "any")
                obj.add("conditions", JsonArray().apply { trigger.parts.forEach { add(JsonParser.parseString(encode(it))) } })
            }
            is StateTrigger.Invalid -> throw IllegalArgumentException("cannot store an invalid trigger: ${trigger.reason}")
        }
        return obj.toString()
    }

    private fun condition(obj: JsonObject): ApiCondition {
        val c = obj.get("condition")?.takeIf(JsonElement::isJsonObject)?.asJsonObject
            ?: throw IllegalArgumentException("missing condition")
        val operator = c.string("operator") ?: throw IllegalArgumentException("missing operator")
        require(operator in OPERATORS) { "unsupported operator: $operator" }
        return ApiCondition(
            widgetId = c.string("widgetId")?.takeIf(String::isNotBlank) ?: throw IllegalArgumentException("missing widgetId"),
            field = c.string("field")?.takeIf(String::isNotBlank) ?: throw IllegalArgumentException("missing field"),
            operator = operator,
            value = c.string("value") ?: throw IllegalArgumentException("missing value"),
        )
    }

    private fun calendar(obj: JsonObject): CalendarCondition {
        val c = obj.get("calendar")?.takeIf(JsonElement::isJsonObject)?.asJsonObject
            ?: throw IllegalArgumentException("missing calendar")
        val lead = c.get("lead")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
        val allDay = c.get("allDay")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
        val ids = c.get("calendars")?.takeIf(JsonElement::isJsonArray)?.asJsonArray?.map { it.asLong }?.toSet().orEmpty()
        return CalendarCondition(keyword = c.string("keyword").orEmpty(), leadMinutes = lead, includeAllDay = allDay, calendarIds = ids)
    }

    private fun parts(obj: JsonObject): List<StateTrigger> {
        val list = obj.get("conditions")?.takeIf(JsonElement::isJsonArray)?.asJsonArray ?: throw IllegalArgumentException("missing conditions")
        return list.map { element ->
            when (val part = decode(element.toString())) {
                is StateTrigger.Invalid -> throw IllegalArgumentException(part.reason)
                is StateTrigger.Conditions, StateTrigger.Manual -> throw IllegalArgumentException("unsupported condition")
                else -> part
            }
        }
    }

    private fun schedule(obj: JsonObject): Schedule {
        val slots = obj.get("slots")?.takeIf(JsonElement::isJsonArray)?.asJsonArray
            ?: throw IllegalArgumentException("missing slots")
        return Schedule(
            slots.map { element ->
                require(element.isJsonObject) { "slot is not an object" }
                val slot = element.asJsonObject
                val days = slot.get("days")?.takeIf(JsonElement::isJsonArray)?.asJsonArray
                    ?: throw IllegalArgumentException("missing days")
                TimeSlot(
                    days = days.map { DayOfWeek.valueOf(it.asString.uppercase()) }.toSet(),
                    startMinute = minutes(slot.string("start")),
                    endMinute = minutes(slot.string("end")),
                )
            },
        )
    }

    private fun minutes(text: String?): Int {
        val match = TIME.matchEntire(text ?: throw IllegalArgumentException("missing time"))
            ?: throw IllegalArgumentException("time must be HH:mm: $text")
        val (h, m) = match.destructured
        require(h.toInt() < 24 && m.toInt() < 60) { "time out of range: $text" }
        return h.toInt() * 60 + m.toInt()
    }

    private fun ApiCondition.toJson() = JsonObject().apply {
        addProperty("widgetId", widgetId)
        addProperty("field", field)
        addProperty("operator", operator)
        addProperty("value", value)
    }

    private fun Schedule.toJson() = JsonArray().apply {
        slots.forEach { slot ->
            add(
                JsonObject().apply {
                    add("days", JsonArray().apply { slot.days.sorted().forEach { add(it.name) } })
                    addProperty("start", slot.startMinute.asTime())
                    addProperty("end", slot.endMinute.asTime())
                },
            )
        }
    }

    private fun Int.asTime() = String.format(Locale.ROOT, "%02d:%02d", this / 60, this % 60)

    private fun JsonObject.string(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString
}
