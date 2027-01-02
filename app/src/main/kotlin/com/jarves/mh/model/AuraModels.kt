package com.jarves.mh.model

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

enum class ModelTier(val badge: String) {
    TURBO("Turbo · 6GB Best"),
    BALANCED("Balanced · 6GB Safe"),
    MULTIMODAL("Vision · 6GB Heavy"),
    CUSTOM("Imported Local"),
}

enum class RamFit { OPTIMAL, TIGHT, HEAVY }

enum class BackendPreference(val label: String) {
    AUTO("Auto"),
    GPU("GPU"),
    CPU("CPU"),
}

data class LocalModelSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val fileName: String,
    val downloadUrl: String,
    val expectedSizeBytes: Long,
    val minRamGb: Int,
    val recommendedRamGb: Int,
    val tier: ModelTier,
    val supportsVision: Boolean = false,
    val defaultContextTokens: Int = 2048,
    val isCustomImport: Boolean = false,
    val customAbsolutePath: String? = null,
)

data class ModelDownloadProgress(
    val modelId: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val active: Boolean = false,
    val error: String? = null,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class AiPersonaChat(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val purpose: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val useGlobalMemory: Boolean = true,
    val temperature: Double = 0.7,
)

enum class DeviceActionType(val buttonLabel: String) {
    SET_ALARM("Set Alarm"),
    SET_TIMER("Start Timer"),
    ADD_CALENDAR_EVENT("Add to Calendar"),
    DRAFT_MESSAGE("Open Draft"),
}

data class PendingDeviceAction(
    val id: String = UUID.randomUUID().toString(),
    val type: DeviceActionType,
    val title: String,
    val subtitle: String,
    val hour: Int? = null,
    val minute: Int? = null,
    val seconds: Int? = null,
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val textPayload: String? = null,
    val recipientHint: String? = null,
    val executed: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type.name)
        put("title", title)
        put("subtitle", subtitle)
        hour?.let { put("hour", it) }
        minute?.let { put("minute", it) }
        seconds?.let { put("seconds", it) }
        startMillis?.let { put("startMillis", it) }
        endMillis?.let { put("endMillis", it) }
        textPayload?.let { put("textPayload", it) }
        recipientHint?.let { put("recipientHint", it) }
        put("executed", executed)
    }

    companion object {
        fun fromJson(obj: JSONObject): PendingDeviceAction? = runCatching {
            val type = DeviceActionType.valueOf(obj.getString("type"))
            PendingDeviceAction(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                type = type,
                title = obj.optString("title", type.buttonLabel),
                subtitle = obj.optString("subtitle", ""),
                hour = if (obj.has("hour") && !obj.isNull("hour")) obj.getInt("hour") else null,
                minute = if (obj.has("minute") && !obj.isNull("minute")) obj.getInt("minute") else null,
                seconds = if (obj.has("seconds") && !obj.isNull("seconds")) obj.getInt("seconds") else null,
                startMillis = if (obj.has("startMillis") && !obj.isNull("startMillis")) obj.getLong("startMillis") else null,
                endMillis = if (obj.has("endMillis") && !obj.isNull("endMillis")) obj.getLong("endMillis") else null,
                textPayload = if (obj.has("textPayload") && !obj.isNull("textPayload")) obj.getString("textPayload") else null,
                recipientHint = if (obj.has("recipientHint") && !obj.isNull("recipientHint")) obj.getString("recipientHint") else null,
                executed = obj.optBoolean("executed", false),
            )
        }.getOrNull()

        fun encodeList(actions: List<PendingDeviceAction>): String? {
            if (actions.isEmpty()) return null
            val arr = JSONArray()
            actions.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun decodeList(raw: String?): List<PendingDeviceAction> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let(::fromJson)?.let(::add)
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

data class LocalNoteItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String = "",
    val isTask: Boolean = false,
    val completed: Boolean = false,
    val pinned: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class ChatTurn(
    val id: String = UUID.randomUUID().toString(),
    val chatId: String,
    val fromUser: Boolean,
    val text: String,
    val imagePath: String? = null,
    val tokensPerSec: Float = 0f,
    val ttftMillis: Long = 0L,
    val feedback: Int = 0, // -1 = needs tweak, 0 = none, +1 = approved
    val learnedNote: String? = null,
    val actions: List<PendingDeviceAction> = emptyList(),
    val createdAtMillis: Long = System.currentTimeMillis(),
)

enum class RuleCategory(val label: String) {
    PROCEDURE("Procedure"),
    STYLE("Style"),
    PREFERENCE("Preference"),
    FACT("Memory"),
}

data class LearnedRule(
    val id: String = UUID.randomUUID().toString(),
    val chatId: String?, // null = global across all chats
    val category: RuleCategory,
    val content: String,
    val pinned: Boolean = false,
    val confidence: Int = 1,
    val source: String = "auto", // "auto", "feedback", "manual"
    val createdAtMillis: Long = System.currentTimeMillis(),
)

data class TrainingExample(
    val id: String = UUID.randomUUID().toString(),
    val chatId: String?, // null = global
    val userPrompt: String,
    val idealResponse: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

data class StyleProfile(
    val totalUserTurns: Int = 0,
    val avgUserWords: Float = 0f,
    val casualScore: Float = 0f, // 0..1
    val conciseScore: Float = 0.5f, // 0..1 (higher = shorter replies)
    val structuredScore: Float = 0.3f, // 0..1 (higher = bullets/steps)
    val hinglishScore: Float = 0f, // 0..1
    val customToneTag: String = "",
)

data class EvolutionStatus(
    val level: Int,
    val title: String,
    val xp: Int,
    val nextLevelXp: Int,
    val progress: Float,
)

data class LearningOutcome(
    val updatedStyle: StyleProfile,
    val newRules: List<LearnedRule>,
    val reinforcedRuleIds: List<String>,
    val summaryBadge: String?,
)

enum class EnginePhase {
    NO_MODEL,
    IDLE,
    LOADING,
    READY,
    GENERATING,
    ERROR,
}

data class EngineStatus(
    val phase: EnginePhase = EnginePhase.NO_MODEL,
    val loadedModelId: String? = null,
    val loadedModelName: String? = null,
    val activeBackend: String = "",
    val message: String = "Download a local model to begin",
    val lastTokensPerSec: Float = 0f,
    val lastTtftMillis: Long = 0L,
)
