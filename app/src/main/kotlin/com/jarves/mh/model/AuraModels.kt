package com.jarves.mh.model

import java.util.UUID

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
