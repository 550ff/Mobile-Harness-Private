package com.jarves.mh.training

import com.jarves.mh.model.AiPersonaChat
import com.jarves.mh.model.ChatTurn
import com.jarves.mh.model.EvolutionStatus
import com.jarves.mh.model.LearnedRule
import com.jarves.mh.model.LearningOutcome
import com.jarves.mh.model.RuleCategory
import com.jarves.mh.model.StyleProfile
import com.jarves.mh.model.TrainingExample
import java.util.Locale

enum class QuickFeedbackAction(val label: String, val ruleText: String, val conciseDelta: Float = 0f, val casualDelta: Float = 0f, val structuredDelta: Float = 0f) {
    SHORTER("Shorter", "Keep responses very short and concise unless asked for details.", conciseDelta = 0.25f),
    DIRECT("Direct", "Answer directly from sentence 1 with zero filler or intro fluff.", conciseDelta = 0.15f),
    STEPS("Steps", "Organize actionable answers into crisp numbered steps.", structuredDelta = 0.30f),
    CASUAL("Casual", "Match a natural, grounded peer tone instead of stiff corporate language.", casualDelta = 0.28f),
    DETAILED("Detailed", "Give thorough explanations with concrete examples.", conciseDelta = -0.25f),
}

/**
 * Pure on-device Self-Training & Adaptation Engine.
 *
 * Starts from a blank slate (zero hardcoded personality) and upgrades the AI locally
 * as the user chats, gives feedback, teaches procedures, or rewrites ideal replies:
 * 1. Observes speaking style (brevity, casualness, structure, Hinglish/English mix).
 * 2. Automatically extracts routines, procedures, preferences, and facts from natural chat.
 * 3. Retrieves the most relevant user-trained Q&A examples per turn via local token overlap.
 * 4. Compiles a compact, fast-prefill system prompt suited for 6 GB mobile RAM.
 */
object SelfTrainingEngine {

    private val CASUAL_TOKENS = setOf(
        "bro", "bhai", "yaar", "dude", "man", "lol", "lmao", "bruh", "nah", "yeah", "yep",
        "pls", "plz", "u", "ur", "idk", "tbh", "rn", "btw", "wanna", "gonna", "kinda",
    )

    private val HINGLISH_TOKENS = setOf(
        "bhai", "yaar", "hai", "nahi", "kya", "kar", "karna", "mera", "meri", "bata",
        "batao", "samajh", "thik", "theek", "aur", "acha", "achha", "bohot", "bahut",
        "abhi", "kal", "aaj", "pehle", "baad", "chahiye", "kr", "hoga",
    )

    private val STOP_WORDS = setOf(
        "a", "an", "the", "is", "are", "was", "were", "be", "to", "of", "and", "or", "in",
        "on", "at", "for", "with", "it", "this", "that", "i", "me", "my", "you", "your",
        "we", "do", "does", "did", "can", "could", "will", "would", "just", "so", "please",
    )

    private data class ExtractionPattern(
        val regex: Regex,
        val category: RuleCategory,
        val globalByDefault: Boolean,
        val prefix: String = "",
    )

    private val EXTRACTION_PATTERNS = listOf(
        ExtractionPattern(
            Regex("""(?i)\b(?:remember(?:\s+that)?|don'?t\s+forget(?:\s+that)?)\s+([^.!?\n]{6,160})"""),
            RuleCategory.FACT,
            globalByDefault = true,
        ),
        ExtractionPattern(
            Regex("""(?i)\b(?:call\s+me|my\s+name\s+is)\s+([A-Za-z][A-Za-z0-9 _.-]{1,36})"""),
            RuleCategory.FACT,
            globalByDefault = true,
            prefix = "User prefers to be called: ",
        ),
        ExtractionPattern(
            Regex("""(?i)\b(?:my\s+(?:daily\s+)?routine(?:\s+is)?|every\s+(?:morning|day|night|evening|weekday|weekend)\s+i|usually\s+i|after\s+[a-z]+\s+i)\s+([^.!?\n]{6,160})"""),
            RuleCategory.PROCEDURE,
            globalByDefault = false,
            prefix = "Routine: ",
        ),
        ExtractionPattern(
            Regex("""(?i)\b(?:my\s+(?:procedure|workflow|process|habit)\s+(?:for\s+[^:.,\n]{2,40}\s+)?is\s*:?\s*)([^.!?\n]{6,160})"""),
            RuleCategory.PROCEDURE,
            globalByDefault = false,
            prefix = "Procedure: ",
        ),
        ExtractionPattern(
            Regex("""(?i)\b(?:when(?:ever)?\s+i\s+(?:say|ask|type|write)\s+[^.!?\n]{6,160})"""),
            RuleCategory.PROCEDURE,
            globalByDefault = false,
        ),
        ExtractionPattern(
            Regex("""(?i)\b(?:always\s+(?:reply|answer|respond|format|use|keep|give|start|write)|from\s+now\s+on\s+|never\s+(?:reply|answer|use|add|say|write))\s*([^.!?\n]{4,140})"""),
            RuleCategory.STYLE,
            globalByDefault = false,
        ),
        ExtractionPattern(
            Regex("""(?i)\b(?:i\s+prefer|i\s+like\s+(?:it|my\s+answers?|responses?)|i\s+hate\s+when|i\s+don'?t\s+like)\s+([^.!?\n]{5,140})"""),
            RuleCategory.PREFERENCE,
            globalByDefault = true,
        ),
    )

    /**
     * Observes a user message in real time, updating the StyleProfile and automatically
     * extracting routines, procedures, preferences, or facts without duplicating existing rules.
     */
    fun observeUserMessage(
        message: String,
        chatId: String,
        currentStyle: StyleProfile,
        existingRules: List<LearnedRule>,
        nowMillis: Long = System.currentTimeMillis(),
    ): LearningOutcome {
        val clean = message.trim()
        if (clean.isEmpty()) {
            return LearningOutcome(currentStyle, emptyList(), emptyList(), null)
        }

        val words = tokenize(clean)
        val wordCount = words.size.coerceAtLeast(1)
        val nextTurns = currentStyle.totalUserTurns + 1
        val alpha = if (nextTurns <= 5) 0.35f else 0.14f

        val newAvgWords = if (currentStyle.totalUserTurns == 0) {
            wordCount.toFloat()
        } else {
            currentStyle.avgUserWords * (1f - alpha) + wordCount * alpha
        }

        val casualHits = words.count { it in CASUAL_TOKENS }
        val casualSample = if (casualHits > 0) (0.65f + 0.15f * casualHits).coerceAtMost(1f) else 0.15f
        val newCasual = blend(currentStyle.casualScore, casualSample, alpha, currentStyle.totalUserTurns == 0)

        val hinglishHits = words.count { it in HINGLISH_TOKENS }
        val hinglishSample = if (hinglishHits >= 2) 0.9f else if (hinglishHits == 1) 0.55f else 0.05f
        val newHinglish = blend(currentStyle.hinglishScore, hinglishSample, alpha, currentStyle.totalUserTurns == 0)

        val lower = clean.lowercase(Locale.US)
        val wantsShort = "short" in lower || "brief" in lower || "quick" in lower || "tldr" in lower || "fast" in lower
        val wantsDetail = "detail" in lower || "explain deeply" in lower || "step by step" in lower || "thorough" in lower
        val conciseSample = when {
            wantsShort -> 0.95f
            wantsDetail -> 0.15f
            wordCount <= 12 -> 0.72f
            wordCount >= 45 -> 0.35f
            else -> currentStyle.conciseScore
        }
        val newConcise = blend(currentStyle.conciseScore, conciseSample, alpha, currentStyle.totalUserTurns == 0)

        val wantsSteps = "step" in lower || "list" in lower || "bullet" in lower || "routine" in lower || "plan" in lower
        val structuredSample = if (wantsSteps) 0.85f else currentStyle.structuredScore
        val newStructured = blend(currentStyle.structuredScore, structuredSample, alpha, currentStyle.totalUserTurns == 0)

        val updatedStyle = currentStyle.copy(
            totalUserTurns = nextTurns,
            avgUserWords = newAvgWords,
            casualScore = newCasual.coerceIn(0f, 1f),
            conciseScore = newConcise.coerceIn(0f, 1f),
            structuredScore = newStructured.coerceIn(0f, 1f),
            hinglishScore = newHinglish.coerceIn(0f, 1f),
        )

        val newRules = mutableListOf<LearnedRule>()
        val reinforcedIds = mutableListOf<String>()

        for (pattern in EXTRACTION_PATTERNS) {
            val match = pattern.regex.find(clean) ?: continue
            val rawCaptured = (match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() } ?: match.value)
                .replace(Regex("""\s+"""), " ")
                .trim(' ', '.', ',', ';', ':')
            if (rawCaptured.length < 4) continue

            val formatted = if (pattern.prefix.isNotEmpty() && !rawCaptured.startsWith(pattern.prefix, ignoreCase = true)) {
                (pattern.prefix + rawCaptured).take(170)
            } else {
                match.value.replace(Regex("""\s+"""), " ").trim(' ', '.', ',').take(170)
            }

            val duplicate = (existingRules + newRules).firstOrNull { existing ->
                tokenJaccard(existing.content, formatted) >= 0.65f
            }
            if (duplicate != null) {
                if (duplicate in existingRules && duplicate.id !in reinforcedIds) {
                    reinforcedIds += duplicate.id
                }
            } else {
                newRules += LearnedRule(
                    chatId = if (pattern.globalByDefault) null else chatId,
                    category = pattern.category,
                    content = formatted,
                    pinned = false,
                    confidence = 1,
                    source = "auto",
                    createdAtMillis = nowMillis,
                )
            }
            if (newRules.size >= 2) break
        }

        val badge = when {
            newRules.size == 1 -> "Learned ${newRules.first().category.label.lowercase(Locale.US)}"
            newRules.size > 1 -> "Learned ${newRules.size} new rules"
            reinforcedIds.isNotEmpty() -> "Reinforced memory"
            else -> null
        }

        return LearningOutcome(
            updatedStyle = updatedStyle,
            newRules = newRules,
            reinforcedRuleIds = reinforcedIds,
            summaryBadge = badge,
        )
    }

    /** Applies 1-tap quick feedback to the style profile and creates/reinforces a style rule. */
    fun applyQuickFeedback(
        action: QuickFeedbackAction,
        chatId: String,
        currentStyle: StyleProfile,
        existingRules: List<LearnedRule>,
        nowMillis: Long = System.currentTimeMillis(),
    ): Pair<StyleProfile, LearnedRule?> {
        val nextStyle = currentStyle.copy(
            conciseScore = (currentStyle.conciseScore + action.conciseDelta).coerceIn(0f, 1f),
            casualScore = (currentStyle.casualScore + action.casualDelta).coerceIn(0f, 1f),
            structuredScore = (currentStyle.structuredScore + action.structuredDelta).coerceIn(0f, 1f),
        )
        val alreadyExists = existingRules.any { it.chatId == chatId && it.content.equals(action.ruleText, ignoreCase = true) }
        val rule = if (alreadyExists) {
            null
        } else {
            LearnedRule(
                chatId = chatId,
                category = RuleCategory.STYLE,
                content = action.ruleText,
                pinned = true,
                confidence = 2,
                source = "feedback",
                createdAtMillis = nowMillis,
            )
        }
        return nextStyle to rule
    }

    /**
     * Selects the top user-trained few-shot examples most relevant to the current prompt.
     * Prefers examples from the active chat, falling back to global trained examples.
     */
    fun selectRelevantExamples(
        prompt: String,
        chatId: String,
        allExamples: List<TrainingExample>,
        limit: Int = 3,
    ): List<TrainingExample> {
        if (allExamples.isEmpty() || limit <= 0) return emptyList()
        val scoped = allExamples.filter { it.chatId == chatId || it.chatId == null }
        if (scoped.isEmpty()) return emptyList()

        val queryTokens = significantTokens(prompt)
        return scoped
            .map { ex ->
                val overlap = if (queryTokens.isEmpty()) 0f else tokenOverlap(queryTokens, significantTokens(ex.userPrompt))
                val sameChatBonus = if (ex.chatId == chatId) 0.25f else 0f
                val recencyBonus = 0.05f
                ex to (overlap + sameChatBonus + recencyBonus)
            }
            .sortedWith(compareByDescending<Pair<TrainingExample, Float>> { it.second }.thenByDescending { it.first.createdAtMillis })
            .take(limit)
            .map { it.first }
    }

    /**
     * Compiles a tight, high-signal system instruction from the AI's blank-slate base +
     * auto-learned Style DNA + learned procedures/memories. Compact for fast mobile prefill.
     */
    fun buildSystemPrompt(
        chat: AiPersonaChat,
        style: StyleProfile,
        rules: List<LearnedRule>,
        maxRules: Int = 12,
    ): String = buildString {
        append("You are Aura, a private 100% offline AI running locally on the user's Android phone. ")
        append("You adapt and learn exclusively from this user. Never invent facts you don't know.")
        if (chat.purpose.isNotBlank()) {
            append("\nActive workspace: ${chat.title} — ${chat.purpose.trim().take(140)}")
        }

        val styleHints = buildList {
            if (style.totalUserTurns >= 2) {
                when {
                    style.conciseScore >= 0.65f -> add("Keep answers concise and direct; lead with the answer.")
                    style.conciseScore <= 0.30f -> add("Give thorough, detailed explanations.")
                }
                if (style.casualScore >= 0.55f) add("Use a warm, natural peer tone rather than stiff formality.")
                if (style.structuredScore >= 0.55f) add("Use clean bullets or numbered steps for procedures.")
                if (style.hinglishScore >= 0.45f) add("Match the user's English/Hinglish phrasing naturally when they use it.")
            }
            if (style.customToneTag.isNotBlank()) {
                add("User-set tone: ${style.customToneTag.trim().take(80)}.")
            }
        }
        if (styleHints.isNotEmpty()) {
            append("\n\nLearned style:")
            styleHints.forEach { append("\n- $it") }
        }

        val activeRules = rules
            .filter { it.chatId == chat.id || (chat.useGlobalMemory && it.chatId == null) }
            .sortedWith(
                compareByDescending<LearnedRule> { it.pinned }
                    .thenByDescending { it.chatId == chat.id }
                    .thenByDescending { it.confidence }
                    .thenByDescending { it.createdAtMillis },
            )
            .take(maxRules)

        if (activeRules.isNotEmpty()) {
            append("\n\nLearned routines, rules & memories:")
            activeRules.forEach { r ->
                append("\n- [${r.category.label}] ${r.content}")
            }
        }
    }.trim()

    /** Computes a clean, transparent evolution level from real locally learned items. */
    fun computeEvolution(
        style: StyleProfile,
        ruleCount: Int,
        exampleCount: Int,
    ): EvolutionStatus {
        val xp = style.totalUserTurns * 4 + ruleCount * 20 + exampleCount * 35
        val thresholds = listOf(0, 40, 120, 260, 480, 800, 1300, 2000)
        val titles = listOf(
            "Blank Slate",
            "Observing",
            "Adapting",
            "Trained",
            "Synchronized",
            "Personal Twin",
            "Autonomous",
            "Mastered",
        )
        var lvlIdx = 0
        for (i in thresholds.indices) {
            if (xp >= thresholds[i]) lvlIdx = i
        }
        val currentFloor = thresholds[lvlIdx]
        val nextCeiling = thresholds.getOrElse(lvlIdx + 1) { currentFloor + 1000 }
        val span = (nextCeiling - currentFloor).coerceAtLeast(1)
        val progress = ((xp - currentFloor).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        return EvolutionStatus(
            level = lvlIdx + 1,
            title = titles[lvlIdx],
            xp = xp,
            nextLevelXp = nextCeiling,
            progress = progress,
        )
    }

    /** Builds a short recent history window so KV-cache fits comfortably in 6 GB mobile RAM. */
    fun buildInitialHistoryPairs(
        examples: List<TrainingExample>,
        recentTurns: List<ChatTurn>,
        maxHistoryTurns: Int = 8,
    ): List<Pair<Boolean, String>> {
        val pairs = mutableListOf<Pair<Boolean, String>>()
        examples.forEach { ex ->
            pairs += true to ex.userPrompt.take(400)
            pairs += false to ex.idealResponse.take(600)
        }
        recentTurns
            .filter { it.text.isNotBlank() }
            .takeLast(maxHistoryTurns)
            .forEach { turn ->
                pairs += turn.fromUser to turn.text.take(900)
            }
        return pairs
    }

    internal fun tokenize(text: String): List<String> =
        Regex("""[a-zA-Z0-9']+""")
            .findAll(text.lowercase(Locale.US))
            .map { it.value }
            .toList()

    private fun significantTokens(text: String): Set<String> =
        tokenize(text).filter { it.length >= 2 && it !in STOP_WORDS }.toSet()

    internal fun tokenJaccard(a: String, b: String): Float {
        val setA = significantTokens(a)
        val setB = significantTokens(b)
        if (setA.isEmpty() || setB.isEmpty()) return 0f
        val inter = setA.intersect(setB).size.toFloat()
        val union = (setA.size + setB.size - inter).coerceAtLeast(1f)
        return inter / union
    }

    private fun tokenOverlap(query: Set<String>, candidate: Set<String>): Float {
        if (query.isEmpty() || candidate.isEmpty()) return 0f
        return query.intersect(candidate).size.toFloat() / query.size.toFloat()
    }

    private fun blend(old: Float, sample: Float, alpha: Float, first: Boolean): Float =
        if (first) sample else old * (1f - alpha) + sample * alpha
}
