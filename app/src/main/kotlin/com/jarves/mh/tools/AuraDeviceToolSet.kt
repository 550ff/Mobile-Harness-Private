package com.jarves.mh.tools

import com.google.ai.edge.litertlm.Tool
import com.google.ai.edge.litertlm.ToolParam
import com.google.ai.edge.litertlm.ToolSet
import com.jarves.mh.data.AuraNotesStore
import com.jarves.mh.model.DeviceActionType
import com.jarves.mh.model.LocalNoteItem
import com.jarves.mh.model.PendingDeviceAction
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * LiteRT-LM Kotlin ToolSet providing real on-device tools to the local AI:
 * - Instant tools: exact math, unit conversions, local clock, local SQLite notes & tasks.
 * - Safe 1-tap Action Cards: alarms, timers, calendar events, and message drafts.
 *
 * Also exposes a lightweight deterministic helper [detectDirectAction] for unambiguous
 * user commands so even 0.8B models never miss a quick timer, alarm, or exact math formula.
 */
class AuraDeviceToolSet(
    private val notesStore: AuraNotesStore,
    private val clockProvider: () -> ZonedDateTime = { ZonedDateTime.now() },
) : ToolSet {

    private val pendingActions = CopyOnWriteArrayList<PendingDeviceAction>()
    private val notesChanged = AtomicBoolean(false)

    fun drainActions(): List<PendingDeviceAction> {
        val snapshot = pendingActions.toList()
        pendingActions.clear()
        return snapshot
    }

    fun consumeNotesMutated(): Boolean = notesChanged.getAndSet(false)

    fun resetTurnState() {
        pendingActions.clear()
        notesChanged.set(false)
    }

    @Tool(description = "Evaluate exact math expressions (+,-,*,/,^,%,sqrt,sin,cos,log,pi).")
    fun calculate_math(
        @ToolParam(description = "Expression e.g. (485*1.18)+50") expression: String,
    ): String {
        return ExactMathEvaluator.evaluate(expression).fold(
            onSuccess = { "${expression.trim()} = ${ExactMathEvaluator.formatNumber(it)}" },
            onFailure = { "Math error: ${it.message ?: "invalid expression"}" },
        )
    }

    @Tool(description = "Convert units (length, weight, temp, volume, data, speed, time, psi/bar).")
    fun convert_units(
        @ToolParam(description = "Numeric value") value: Double,
        @ToolParam(description = "Source unit e.g. km, lb, c, mb, psi") fromUnit: String,
        @ToolParam(description = "Target unit e.g. mi, kg, f, gb, bar") toUnit: String,
    ): String {
        return ExactMathEvaluator.convertUnit(value, fromUnit, toUnit).fold(
            onSuccess = { it },
            onFailure = { "Unit error: ${it.message ?: "unsupported unit"}" },
        )
    }

    @Tool(description = "Get the phone's current local date, day of week, and 24h/12h time.")
    fun get_current_time(): String {
        val now = clockProvider()
        val fmt = DateTimeFormatter.ofPattern("EEEE, yyyy-MM-dd HH:mm (h:mm a)", Locale.US)
        return now.format(fmt)
    }

    @Tool(description = "Save a local note or checkable task on the phone.")
    fun save_note(
        @ToolParam(description = "Short title") title: String,
        @ToolParam(description = "Optional details") body: String = "",
        @ToolParam(description = "True for a checkable task, false for a note") isTask: Boolean = false,
    ): String {
        val cleanTitle = title.trim().take(120)
        if (cleanTitle.isEmpty()) return "Error: title cannot be empty."
        val item = LocalNoteItem(
            title = cleanTitle,
            body = body.trim().take(1000),
            isTask = isTask,
        )
        notesStore.upsertNote(item)
        notesChanged.set(true)
        return if (isTask) "Saved task: $cleanTitle" else "Saved note: $cleanTitle"
    }

    @Tool(description = "List or search saved local notes and tasks.")
    fun list_notes(
        @ToolParam(description = "Optional search keyword, empty for recent") query: String = "",
        @ToolParam(description = "True to list only open tasks") onlyOpenTasks: Boolean = false,
    ): String {
        val items = notesStore.listNotes(query = query, onlyOpenTasks = onlyOpenTasks).take(12)
        if (items.isEmpty()) return "No matching notes or tasks saved."
        return items.joinToString("\n") { n ->
            val tag = when {
                n.isTask && n.completed -> "[done]"
                n.isTask -> "[todo]"
                else -> "[note]"
            }
            val snippet = n.body.take(80).let { if (it.isBlank()) "" else " — $it" }
            "$tag ${n.title}$snippet"
        }
    }

    @Tool(description = "Mark a saved local task completed by title or ID.")
    fun complete_task(
        @ToolParam(description = "Task title or ID") titleOrId: String,
    ): String {
        val done = notesStore.completeTaskByIdOrTitle(titleOrId)
            ?: return "No open task found matching '$titleOrId'."
        notesChanged.set(true)
        return "Marked task done: ${done.title}"
    }

    @Tool(description = "Prepare a 1-tap Set Alarm card for the user to confirm.")
    fun set_alarm(
        @ToolParam(description = "Hour in 24h format 0-23") hour24: Int,
        @ToolParam(description = "Minute 0-59") minute: Int,
        @ToolParam(description = "Optional alarm label") label: String = "Aura Alarm",
    ): String {
        if (hour24 !in 0..23 || minute !in 0..59) {
            return "Invalid alarm time: hour must be 0-23 and minute 0-59."
        }
        val cleanLabel = label.trim().ifBlank { "Aura Alarm" }.take(64)
        val formattedTime = formatClockTime(hour24, minute)
        pendingActions += PendingDeviceAction(
            type = DeviceActionType.SET_ALARM,
            title = cleanLabel,
            subtitle = "Alarm · $formattedTime",
            hour = hour24,
            minute = minute,
        )
        return "Prepared alarm card for $formattedTime ($cleanLabel). User can tap to set it."
    }

    @Tool(description = "Prepare a 1-tap Start Timer card for the user to confirm.")
    fun set_timer(
        @ToolParam(description = "Duration in seconds, greater than 0") seconds: Int,
        @ToolParam(description = "Optional timer label") label: String = "Aura Timer",
    ): String {
        if (seconds <= 0 || seconds > 86_400) {
            return "Invalid timer duration: must be between 1 and 86400 seconds."
        }
        val cleanLabel = label.trim().ifBlank { "Aura Timer" }.take(64)
        val durationText = formatDurationSeconds(seconds)
        pendingActions += PendingDeviceAction(
            type = DeviceActionType.SET_TIMER,
            title = cleanLabel,
            subtitle = "Timer · $durationText",
            seconds = seconds,
        )
        return "Prepared timer card for $durationText ($cleanLabel). User can tap to start it."
    }

    @Tool(description = "Prepare a 1-tap Add to Calendar card with local start time.")
    fun add_calendar_event(
        @ToolParam(description = "Event title") title: String,
        @ToolParam(description = "Local ISO datetime YYYY-MM-DDTHH:MM") startIso: String,
        @ToolParam(description = "Duration in minutes, default 60") durationMinutes: Int = 60,
        @ToolParam(description = "Optional description") notes: String = "",
    ): String {
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.isEmpty()) return "Error: event title cannot be empty."
        val safeMinutes = durationMinutes.coerceIn(5, 1440)
        val parsed = runCatching {
            LocalDateTime.parse(startIso.trim().take(16))
        }.getOrElse {
            return "Invalid startIso '$startIso'. Use format YYYY-MM-DDTHH:MM."
        }
        val zone = clockProvider().zone ?: ZoneId.systemDefault()
        val startMs = parsed.atZone(zone).toInstant().toEpochMilli()
        val endMs = startMs + safeMinutes * 60_000L
        val display = parsed.format(DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a", Locale.US))
        pendingActions += PendingDeviceAction(
            type = DeviceActionType.ADD_CALENDAR_EVENT,
            title = cleanTitle,
            subtitle = "$display (${safeMinutes}m)",
            startMillis = startMs,
            endMillis = endMs,
            textPayload = notes.trim().take(500).ifBlank { null },
        )
        return "Prepared calendar card: $cleanTitle on $display."
    }

    @Tool(description = "Prepare a 1-tap message draft card (never sends automatically).")
    fun draft_message(
        @ToolParam(description = "Draft message text") text: String,
        @ToolParam(description = "Optional recipient name or phone") recipientHint: String = "",
    ): String {
        val body = text.trim().take(1500)
        if (body.isEmpty()) return "Error: draft text cannot be empty."
        val to = recipientHint.trim().take(64)
        pendingActions += PendingDeviceAction(
            type = DeviceActionType.DRAFT_MESSAGE,
            title = if (to.isNotBlank()) "Draft to $to" else "Message Draft",
            subtitle = body.replace("\n", " ").take(72),
            textPayload = body,
            recipientHint = to.ifBlank { null },
        )
        return "Prepared draft card${if (to.isNotBlank()) " for $to" else ""}."
    }

    companion object {
        private val TIMER_REGEX = Regex(
            """(?i)\b(?:set|start)\s+(?:a\s+)?(\d{1,3})\s*(?:-\s*)?(sec|secs|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours)\s+timer(?:\s+(?:for|called|named)\s+(.{1,40}))?|\btimer\s+(?:for\s+)?(\d{1,3})\s*(sec|secs|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours)""",
        )
        private val ALARM_REGEX = Regex(
            """(?i)\b(?:set\s+(?:an?\s+)?alarm|wake\s+me(?:\s+up)?)\s+(?:for\s+|at\s+)?(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""",
        )

        /**
         * Lightweight fallback detector for unambiguous short commands so small 0.8B models
         * still deliver an instant 1-tap Action Card even if they skip JSON tool emission.
         */
        fun detectFallbackAction(userPrompt: String): PendingDeviceAction? {
            val trimmed = userPrompt.trim()
            if (trimmed.isEmpty()) return null

            TIMER_REGEX.find(trimmed)?.let { m ->
                val amount = (m.groupValues[1].ifEmpty { m.groupValues[4] }).toIntOrNull() ?: return@let
                val unit = (m.groupValues[2].ifEmpty { m.groupValues[5] }).lowercase(Locale.US)
                val label = m.groupValues[3].trim().ifBlank { "Aura Timer" }.take(64)
                val multiplier = when {
                    unit.startsWith("h") -> 3600
                    unit.startsWith("m") -> 60
                    else -> 1
                }
                val totalSeconds = amount * multiplier
                if (totalSeconds in 1..86_400) {
                    return PendingDeviceAction(
                        type = DeviceActionType.SET_TIMER,
                        title = label,
                        subtitle = "Timer · ${formatDurationSeconds(totalSeconds)}",
                        seconds = totalSeconds,
                    )
                }
            }

            ALARM_REGEX.find(trimmed)?.let { m ->
                val rawHour = m.groupValues[1].toIntOrNull() ?: return@let
                val minute = m.groupValues[2].toIntOrNull() ?: 0
                val ampm = m.groupValues[3].lowercase(Locale.US)
                val hour24 = when {
                    ampm == "pm" && rawHour in 1..11 -> rawHour + 12
                    ampm == "am" && rawHour == 12 -> 0
                    else -> rawHour
                }
                if (hour24 in 0..23 && minute in 0..59) {
                    return PendingDeviceAction(
                        type = DeviceActionType.SET_ALARM,
                        title = "Aura Alarm",
                        subtitle = "Alarm · ${formatClockTime(hour24, minute)}",
                        hour = hour24,
                        minute = minute,
                    )
                }
            }

            return null
        }

        /** Evaluates direct `= <expr>` or `calc <expr>` prompts instantly with zero LLM latency. */
        fun tryInstantMath(userPrompt: String): String? {
            val trimmed = userPrompt.trim()
            val expr = when {
                trimmed.startsWith("=") -> trimmed.removePrefix("=").trim()
                trimmed.startsWith("calc ", ignoreCase = true) -> trimmed.substring(5).trim()
                else -> return null
            }
            if (expr.isEmpty()) return null
            return ExactMathEvaluator.evaluate(expr).fold(
                onSuccess = { "$expr = **${ExactMathEvaluator.formatNumber(it)}**" },
                onFailure = { null },
            )
        }

        internal fun formatClockTime(hour24: Int, minute: Int): String {
            val suffix = if (hour24 < 12) "AM" else "PM"
            val hour12 = when {
                hour24 == 0 -> 12
                hour24 > 12 -> hour24 - 12
                else -> hour24
            }
            return String.format(Locale.US, "%d:%02d %s", hour12, minute, suffix)
        }

        internal fun formatDurationSeconds(seconds: Int): String {
            val hrs = seconds / 3600
            val mins = (seconds % 3600) / 60
            val secs = seconds % 60
            return buildList {
                if (hrs > 0) add("${hrs}h")
                if (mins > 0) add("${mins}m")
                if (secs > 0 || isEmpty()) add("${secs}s")
            }.joinToString(" ")
        }
    }
}
