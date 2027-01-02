package com.jarves.mh.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarves.mh.data.AuraDatabase
import com.jarves.mh.engine.LocalAiEngineHost
import com.jarves.mh.engine.ModelCatalog
import com.jarves.mh.engine.ResumableModelDownloader
import com.jarves.mh.model.AiPersonaChat
import com.jarves.mh.model.BackendPreference
import com.jarves.mh.model.ChatTurn
import com.jarves.mh.model.EnginePhase
import com.jarves.mh.model.EngineStatus
import com.jarves.mh.model.EvolutionStatus
import com.jarves.mh.model.LearnedRule
import com.jarves.mh.model.LocalModelSpec
import com.jarves.mh.model.LocalNoteItem
import com.jarves.mh.model.ModelDownloadProgress
import com.jarves.mh.model.PendingDeviceAction
import com.jarves.mh.model.RuleCategory
import com.jarves.mh.model.StyleProfile
import com.jarves.mh.model.TrainingExample
import com.jarves.mh.tools.AndroidActionLauncher
import com.jarves.mh.tools.AuraDeviceToolSet
import com.jarves.mh.training.QuickFeedbackAction
import com.jarves.mh.training.SelfTrainingEngine
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AuraUiState(
    val chats: List<AiPersonaChat> = emptyList(),
    val activeChatId: String? = null,
    val messages: List<ChatTurn> = emptyList(),
    val streamingReply: String = "",
    val liveTokensPerSec: Float = 0f,
    val isGenerating: Boolean = false,
    val pendingImagePath: String? = null,
    val sharedSnippet: String? = null,
    val models: List<LocalModelSpec> = emptyList(),
    val installedModelIds: Set<String> = emptySet(),
    val downloads: Map<String, ModelDownloadProgress> = emptyMap(),
    val engineStatus: EngineStatus = EngineStatus(),
    val backendPreference: BackendPreference = BackendPreference.AUTO,
    val maxContextTokens: Int = 2048,
    val visionEnabled: Boolean = true,
    val toolsEnabled: Boolean = true,
    val airGapMode: Boolean = false,
    val deviceRamGb: Int = 6,
    val freeStorageBytes: Long = 0L,
    val styleProfile: StyleProfile = StyleProfile(),
    val rules: List<LearnedRule> = emptyList(),
    val examples: List<TrainingExample> = emptyList(),
    val notes: List<LocalNoteItem> = emptyList(),
    val evolution: EvolutionStatus = EvolutionStatus(1, "Blank Slate", 0, 40, 0f),
    val toastMessage: String? = null,
) {
    val activeChat: AiPersonaChat?
        get() = chats.firstOrNull { it.id == activeChatId }

    val loadedModelSpec: LocalModelSpec?
        get() = models.firstOrNull { it.id == engineStatus.loadedModelId }

    val openTaskCount: Int
        get() = notes.count { it.isTask && !it.completed }
}

class AuraViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val db = AuraDatabase(appContext)
    private val prefs = appContext.getSharedPreferences("aura_prefs", Context.MODE_PRIVATE)
    private val deviceToolSet = AuraDeviceToolSet(notesStore = db)

    private val _state = MutableStateFlow(AuraUiState())
    val state: StateFlow<AuraUiState> = _state.asStateFlow()

    private val downloadJobs = mutableMapOf<String, Job>()
    private var generationJob: Job? = null

    init {
        viewModelScope.launch {
            LocalAiEngineHost.status.collect { status ->
                _state.update { it.copy(engineStatus = status) }
            }
        }
        bootstrap()
    }

    private fun bootstrap() {
        viewModelScope.launch(Dispatchers.IO) {
            val ramGb = ModelCatalog.deviceTotalRamGb(appContext)
            val freeBytes = ModelCatalog.availableStorageBytes(appContext)
            val airGap = prefs.getBoolean("air_gap", false)
            val backend = runCatching {
                BackendPreference.valueOf(prefs.getString("backend", BackendPreference.AUTO.name).orEmpty())
            }.getOrDefault(BackendPreference.AUTO)
            val maxCtx = prefs.getInt("max_ctx", if (ramGb >= 8) 4096 else 2048)
            val visionOn = prefs.getBoolean("vision_enabled", true)
            val toolsOn = prefs.getBoolean("tools_enabled", true)

            var chats = db.listChats()
            if (chats.isEmpty()) {
                val starter = AiPersonaChat(
                    title = "My AI",
                    purpose = "Blank slate — adapts to my routines and style as we talk",
                )
                db.upsertChat(starter)
                chats = listOf(starter)
            }
            val activeId = prefs.getString("active_chat_id", null)
                ?.takeIf { id -> chats.any { it.id == id } }
                ?: chats.first().id

            val messages = db.listMessages(activeId)
            val style = db.loadStyleProfile()
            val rules = db.listRules()
            val examples = db.listExamples()
            val notes = db.listNotes()
            val models = ModelCatalog.discoverAllModels(appContext)
            val installed = models.filter { ModelCatalog.isInstalled(appContext, it) }.mapTo(mutableSetOf()) { it.id }

            _state.update {
                it.copy(
                    chats = chats,
                    activeChatId = activeId,
                    messages = messages,
                    models = models,
                    installedModelIds = installed,
                    backendPreference = backend,
                    maxContextTokens = maxCtx,
                    visionEnabled = visionOn,
                    toolsEnabled = toolsOn,
                    airGapMode = airGap,
                    deviceRamGb = ramGb,
                    freeStorageBytes = freeBytes,
                    styleProfile = style,
                    rules = rules,
                    examples = examples,
                    notes = notes,
                    evolution = SelfTrainingEngine.computeEvolution(style, rules.size, examples.size),
                )
            }

            val lastModelId = prefs.getString("last_model_id", null)
            val autoModel = models.firstOrNull { it.id == lastModelId && it.id in installed }
                ?: models.firstOrNull { it.id in installed }
            if (autoModel != null && LocalAiEngineHost.status.value.phase != EnginePhase.READY) {
                loadModel(autoModel)
            }
        }
    }

    fun consumeToast() {
        _state.update { it.copy(toastMessage = null) }
    }

    private fun showToast(message: String) {
        _state.update { it.copy(toastMessage = message) }
    }

    // --- System-Wide Capture (Share Sheet & ProcessText Handoff) ---

    fun receiveSharedText(text: String) {
        _state.update {
            it.copy(
                sharedSnippet = text.take(4_000),
                toastMessage = "Shared text captured locally",
            )
        }
    }

    fun clearSharedSnippet() {
        _state.update { it.copy(sharedSnippet = null) }
    }

    fun receiveSharedImage(uri: Uri) {
        attachImageUri(uri)
        val spec = _state.value.loadedModelSpec
        if (spec != null && !spec.supportsVision) {
            showToast("Photo attached · load Gemma 4 E2B for Vision")
        } else {
            showToast("Shared photo attached locally")
        }
    }

    fun ingestExternalTurn(userPrompt: String, assistantReply: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val chatId = _state.value.activeChatId ?: db.listChats().firstOrNull()?.id ?: return@launch
            val now = System.currentTimeMillis()
            db.upsertMessage(ChatTurn(chatId = chatId, fromUser = true, text = userPrompt, createdAtMillis = now))
            db.upsertMessage(ChatTurn(chatId = chatId, fromUser = false, text = assistantReply, createdAtMillis = now + 1))
            val msgs = db.listMessages(chatId)
            LocalAiEngineHost.invalidateConversation()
            _state.update { it.copy(messages = msgs, toastMessage = "Continued in Aura") }
        }
    }

    // --- Multi-Chat / Trainable AI Personas ---

    fun createChat(title: String, purpose: String, useGlobalMemory: Boolean = true) {
        val cleanTitle = title.trim().ifBlank { "AI Chat ${_state.value.chats.size + 1}" }.take(42)
        val chat = AiPersonaChat(
            title = cleanTitle,
            purpose = purpose.trim().take(160),
            useGlobalMemory = useGlobalMemory,
        )
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertChat(chat)
            prefs.edit().putString("active_chat_id", chat.id).apply()
            val updated = db.listChats()
            LocalAiEngineHost.invalidateConversation()
            _state.update {
                it.copy(
                    chats = updated,
                    activeChatId = chat.id,
                    messages = emptyList(),
                    pendingImagePath = null,
                )
            }
        }
    }

    fun openChat(chatId: String) {
        if (_state.value.isGenerating) {
            showToast("Stop the active reply first")
            return
        }
        if (_state.value.activeChatId == chatId) return
        viewModelScope.launch(Dispatchers.IO) {
            val msgs = db.listMessages(chatId)
            prefs.edit().putString("active_chat_id", chatId).apply()
            LocalAiEngineHost.invalidateConversation()
            _state.update {
                it.copy(
                    activeChatId = chatId,
                    messages = msgs,
                    pendingImagePath = null,
                )
            }
        }
    }

    fun renameChat(chatId: String, newTitle: String, newPurpose: String) {
        val existing = _state.value.chats.firstOrNull { it.id == chatId } ?: return
        val clean = newTitle.trim().take(42)
        if (clean.isEmpty()) return
        val updated = existing.copy(
            title = clean,
            purpose = newPurpose.trim().take(160),
            updatedAtMillis = System.currentTimeMillis(),
        )
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertChat(updated)
            val all = db.listChats()
            LocalAiEngineHost.invalidateConversation()
            _state.update { it.copy(chats = all) }
        }
    }

    fun deleteChat(chatId: String) {
        if (_state.value.isGenerating) {
            showToast("Stop the active reply first")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteChat(chatId)
            var remaining = db.listChats()
            if (remaining.isEmpty()) {
                val fresh = AiPersonaChat(title = "My AI", purpose = "Blank slate — learns as we talk")
                db.upsertChat(fresh)
                remaining = listOf(fresh)
            }
            val nextId = if (_state.value.activeChatId == chatId) remaining.first().id else (_state.value.activeChatId ?: remaining.first().id)
            prefs.edit().putString("active_chat_id", nextId).apply()
            val msgs = db.listMessages(nextId)
            val rules = db.listRules()
            val examples = db.listExamples()
            val style = _state.value.styleProfile
            LocalAiEngineHost.invalidateConversation()
            _state.update {
                it.copy(
                    chats = remaining,
                    activeChatId = nextId,
                    messages = msgs,
                    rules = rules,
                    examples = examples,
                    evolution = SelfTrainingEngine.computeEvolution(style, rules.size, examples.size),
                )
            }
        }
    }

    // --- Sending, Self-Training & Local Tool Execution ---

    fun setToolsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("tools_enabled", enabled).apply()
        LocalAiEngineHost.invalidateConversation()
        _state.update {
            it.copy(
                toolsEnabled = enabled,
                toastMessage = if (enabled) "Device tools enabled" else "Device tools paused (pure chat)",
            )
        }
    }

    fun attachImageUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val dir = File(appContext.filesDir, "attachments").apply { mkdirs() }
                val dest = File(dir, "img-${System.currentTimeMillis()}.jpg")
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Could not read selected image")
                dest.absolutePath
            }.onSuccess { path ->
                _state.update { it.copy(pendingImagePath = path) }
            }.onFailure { err ->
                showToast(err.message?.take(64) ?: "Image attach failed")
            }
        }
    }

    fun attachImageFilePath(path: String) {
        if (File(path).isFile) {
            _state.update { it.copy(pendingImagePath = path) }
        }
    }

    fun clearPendingImage() {
        _state.update { it.copy(pendingImagePath = null) }
    }

    fun sendMessage(rawPrompt: String) {
        val current = _state.value
        val chat = current.activeChat ?: return
        val text = rawPrompt.trim()
        val imagePath = current.pendingImagePath
        if ((text.isEmpty() && imagePath == null) || current.isGenerating) return

        val promptForModel = text.ifBlank { "Describe this image." }

        // Instant zero-latency exact math fast-path (`= 485 * 1.18` or `calc sqrt(144)`)
        if (current.toolsEnabled && imagePath == null) {
            AuraDeviceToolSet.tryInstantMath(promptForModel)?.let { solved ->
                viewModelScope.launch(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    val uTurn = ChatTurn(chatId = chat.id, fromUser = true, text = promptForModel, createdAtMillis = now)
                    val aTurn = ChatTurn(
                        chatId = chat.id,
                        fromUser = false,
                        text = solved,
                        learnedNote = "Instant math tool",
                        createdAtMillis = now + 1,
                    )
                    db.upsertMessage(uTurn)
                    db.upsertMessage(aTurn)
                    val msgs = db.listMessages(chat.id)
                    _state.update { it.copy(messages = msgs, sharedSnippet = null) }
                }
                return
            }
        }

        if (current.engineStatus.phase != EnginePhase.READY) {
            // Even without a model loaded, allow unambiguous offline timer/alarm Action Cards!
            if (current.toolsEnabled) {
                AuraDeviceToolSet.detectFallbackAction(promptForModel)?.let { action ->
                    viewModelScope.launch(Dispatchers.IO) {
                        val now = System.currentTimeMillis()
                        val uTurn = ChatTurn(chatId = chat.id, fromUser = true, text = promptForModel, createdAtMillis = now)
                        val aTurn = ChatTurn(
                            chatId = chat.id,
                            fromUser = false,
                            text = "Ready to run offline: ${action.subtitle}. Tap below to confirm.",
                            actions = listOf(action),
                            learnedNote = "Instant offline action",
                            createdAtMillis = now + 1,
                        )
                        db.upsertMessage(uTurn)
                        db.upsertMessage(aTurn)
                        val msgs = db.listMessages(chat.id)
                        _state.update { it.copy(messages = msgs, sharedSnippet = null) }
                    }
                    return
                }
            }
            showToast("Load a local model from Models first")
            return
        }

        generationJob = viewModelScope.launch {
            deviceToolSet.resetTurnState()

            val learning = withContext(Dispatchers.IO) {
                val outcome = SelfTrainingEngine.observeUserMessage(
                    message = promptForModel,
                    chatId = chat.id,
                    currentStyle = _state.value.styleProfile,
                    existingRules = _state.value.rules,
                )
                db.saveStyleProfile(outcome.updatedStyle)
                outcome.newRules.forEach { db.upsertRule(it) }
                outcome.reinforcedRuleIds.forEach { db.incrementRuleConfidence(it) }
                val refreshedRules = db.listRules()
                val userTurn = ChatTurn(
                    chatId = chat.id,
                    fromUser = true,
                    text = promptForModel,
                    imagePath = imagePath,
                    learnedNote = outcome.summaryBadge,
                )
                db.upsertMessage(userTurn)
                val updatedChat = chat.copy(updatedAtMillis = System.currentTimeMillis())
                db.upsertChat(updatedChat)
                Triple(outcome, refreshedRules, userTurn)
            }

            val (outcome, refreshedRules, userTurn) = learning
            val allExamples = _state.value.examples
            val priorMessages = _state.value.messages
            val updatedMessages = priorMessages + userTurn
            val toolsOn = _state.value.toolsEnabled

            _state.update {
                it.copy(
                    messages = updatedMessages,
                    pendingImagePath = null,
                    sharedSnippet = null,
                    isGenerating = true,
                    streamingReply = "",
                    liveTokensPerSec = 0f,
                    styleProfile = outcome.updatedStyle,
                    rules = refreshedRules,
                    evolution = SelfTrainingEngine.computeEvolution(outcome.updatedStyle, refreshedRules.size, allExamples.size),
                    chats = it.chats.map { c -> if (c.id == chat.id) c.copy(updatedAtMillis = System.currentTimeMillis()) else c }
                        .sortedByDescending { c -> c.updatedAtMillis },
                )
            }

            val systemPrompt = SelfTrainingEngine.buildSystemPrompt(
                chat = chat,
                style = outcome.updatedStyle,
                rules = refreshedRules,
                toolsEnabled = toolsOn,
            )
            val relevantExamples = SelfTrainingEngine.selectRelevantExamples(promptForModel, chat.id, allExamples, limit = 3)
            val historyPairs = SelfTrainingEngine.buildInitialHistoryPairs(
                examples = relevantExamples,
                recentTurns = priorMessages,
                maxHistoryTurns = 8,
            )
            val convSig = "${chat.id}|$toolsOn|${systemPrompt.hashCode()}|${relevantExamples.joinToString(",") { it.id }}"

            val result = LocalAiEngineHost.generateReply(
                conversationSignature = convSig,
                systemPrompt = systemPrompt,
                initialHistoryPairs = historyPairs,
                userText = promptForModel,
                imageFilePath = imagePath,
                temperature = chat.temperature,
                toolSet = if (toolsOn) deviceToolSet else null,
                onTokenChunk = { partial, liveTps ->
                    _state.update { it.copy(streamingReply = partial, liveTokensPerSec = liveTps) }
                },
            )

            val collectedActions = deviceToolSet.drainActions().toMutableList()
            val notesUpdated = deviceToolSet.consumeNotesMutated()
            if (toolsOn && collectedActions.isEmpty()) {
                AuraDeviceToolSet.detectFallbackAction(promptForModel)?.let { collectedActions += it }
            }

            result.onSuccess { gen ->
                val replyText = gen.fullText.ifBlank {
                    when {
                        collectedActions.isNotEmpty() -> "Action ready — tap below to confirm."
                        gen.cancelled -> "(Stopped)"
                        else -> "(Empty response)"
                    }
                }
                val aiTurn = ChatTurn(
                    chatId = chat.id,
                    fromUser = false,
                    text = replyText,
                    tokensPerSec = gen.tokensPerSec,
                    ttftMillis = gen.ttftMillis,
                    actions = collectedActions,
                )
                val refreshedNotes = withContext(Dispatchers.IO) {
                    db.upsertMessage(aiTurn)
                    if (notesUpdated) db.listNotes() else null
                }
                _state.update {
                    it.copy(
                        messages = it.messages + aiTurn,
                        notes = refreshedNotes ?: it.notes,
                        streamingReply = "",
                        liveTokensPerSec = gen.tokensPerSec,
                        isGenerating = false,
                    )
                }
            }.onFailure { err ->
                val errTurn = ChatTurn(
                    chatId = chat.id,
                    fromUser = false,
                    text = "Local engine error: ${err.message?.take(180) ?: "unknown error"}",
                    actions = collectedActions,
                )
                withContext(Dispatchers.IO) { db.upsertMessage(errTurn) }
                _state.update {
                    it.copy(
                        messages = it.messages + errTurn,
                        streamingReply = "",
                        isGenerating = false,
                    )
                }
            }
        }
    }

    fun executeDeviceAction(turnId: String, action: PendingDeviceAction) {
        val result = AndroidActionLauncher.execute(appContext, action)
        result.onSuccess { msg ->
            showToast(msg)
            viewModelScope.launch(Dispatchers.IO) {
                val targetTurn = _state.value.messages.firstOrNull { it.id == turnId } ?: return@launch
                val updatedActions = targetTurn.actions.map {
                    if (it.id == action.id) it.copy(executed = true) else it
                }
                val updatedTurn = targetTurn.copy(actions = updatedActions)
                db.upsertMessage(updatedTurn)
                val msgs = db.listMessages(targetTurn.chatId)
                _state.update { it.copy(messages = msgs) }
            }
        }.onFailure { err ->
            showToast(err.message?.take(72) ?: "No app available for this action")
        }
    }

    fun stopGenerating() {
        LocalAiEngineHost.cancelGeneration()
    }

    // --- Local Notes & Tasks ---

    fun addNote(title: String, body: String, isTask: Boolean) {
        val cleanTitle = title.trim().take(120)
        if (cleanTitle.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertNote(LocalNoteItem(title = cleanTitle, body = body.trim().take(1500), isTask = isTask))
            val notes = db.listNotes()
            _state.update { it.copy(notes = notes, toastMessage = if (isTask) "Task saved" else "Note saved") }
        }
    }

    fun toggleNoteCompleted(noteId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.toggleNoteCompleted(noteId)
            val notes = db.listNotes()
            _state.update { it.copy(notes = notes) }
        }
    }

    fun deleteNote(noteId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteNote(noteId)
            val notes = db.listNotes()
            _state.update { it.copy(notes = notes) }
        }
    }

    // --- Interactive Training & Feedback ---

    fun approveReply(turn: ChatTurn) {
        val prevUser = findPrecedingUserTurn(turn)
        viewModelScope.launch(Dispatchers.IO) {
            val updatedTurn = turn.copy(feedback = 1)
            db.upsertMessage(updatedTurn)
            if (prevUser != null && turn.text.isNotBlank()) {
                val ex = TrainingExample(
                    chatId = turn.chatId,
                    userPrompt = prevUser.text,
                    idealResponse = turn.text,
                )
                db.upsertExample(ex)
            }
            val examples = db.listExamples()
            val msgs = db.listMessages(turn.chatId)
            LocalAiEngineHost.invalidateConversation()
            _state.update {
                it.copy(
                    messages = msgs,
                    examples = examples,
                    evolution = SelfTrainingEngine.computeEvolution(it.styleProfile, it.rules.size, examples.size),
                    toastMessage = "Saved as ideal training example",
                )
            }
        }
    }

    fun applyQuickFeedback(turn: ChatTurn, action: QuickFeedbackAction) {
        viewModelScope.launch(Dispatchers.IO) {
            val (nextStyle, newRule) = SelfTrainingEngine.applyQuickFeedback(
                action = action,
                chatId = turn.chatId,
                currentStyle = _state.value.styleProfile,
                existingRules = _state.value.rules,
            )
            db.saveStyleProfile(nextStyle)
            newRule?.let { db.upsertRule(it) }
            db.upsertMessage(turn.copy(feedback = -1))
            val rules = db.listRules()
            val msgs = db.listMessages(turn.chatId)
            LocalAiEngineHost.invalidateConversation()
            _state.update {
                it.copy(
                    messages = msgs,
                    styleProfile = nextStyle,
                    rules = rules,
                    evolution = SelfTrainingEngine.computeEvolution(nextStyle, rules.size, it.examples.size),
                    toastMessage = "Trained: ${action.label}",
                )
            }
        }
    }

    fun trainIdealReply(turn: ChatTurn, correctedText: String, applyGlobally: Boolean) {
        val clean = correctedText.trim()
        if (clean.isEmpty()) return
        val prevUser = findPrecedingUserTurn(turn)
        viewModelScope.launch(Dispatchers.IO) {
            val updatedTurn = turn.copy(text = clean, feedback = 1, learnedNote = "Trained by you")
            db.upsertMessage(updatedTurn)
            if (prevUser != null) {
                db.upsertExample(
                    TrainingExample(
                        chatId = if (applyGlobally) null else turn.chatId,
                        userPrompt = prevUser.text,
                        idealResponse = clean,
                    ),
                )
            }
            val examples = db.listExamples()
            val msgs = db.listMessages(turn.chatId)
            LocalAiEngineHost.invalidateConversation()
            _state.update {
                it.copy(
                    messages = msgs,
                    examples = examples,
                    evolution = SelfTrainingEngine.computeEvolution(it.styleProfile, it.rules.size, examples.size),
                    toastMessage = "AI upgraded with your exact reply",
                )
            }
        }
    }

    fun addManualRule(content: String, category: RuleCategory, global: Boolean) {
        val clean = content.trim()
        if (clean.isEmpty()) return
        val chatId = if (global) null else _state.value.activeChatId
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertRule(
                LearnedRule(
                    chatId = chatId,
                    category = category,
                    content = clean.take(200),
                    pinned = true,
                    confidence = 3,
                    source = "manual",
                ),
            )
            val rules = db.listRules()
            LocalAiEngineHost.invalidateConversation()
            _state.update {
                it.copy(
                    rules = rules,
                    evolution = SelfTrainingEngine.computeEvolution(it.styleProfile, rules.size, it.examples.size),
                    toastMessage = "Saved ${category.label.lowercase()}",
                )
            }
        }
    }

    fun togglePinRule(rule: LearnedRule) {
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertRule(rule.copy(pinned = !rule.pinned))
            val rules = db.listRules()
            LocalAiEngineHost.invalidateConversation()
            _state.update { it.copy(rules = rules) }
        }
    }

    fun deleteRule(ruleId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteRule(ruleId)
            val rules = db.listRules()
            LocalAiEngineHost.invalidateConversation()
            _state.update {
                it.copy(
                    rules = rules,
                    evolution = SelfTrainingEngine.computeEvolution(it.styleProfile, rules.size, it.examples.size),
                )
            }
        }
    }

    fun addManualExample(prompt: String, ideal: String, global: Boolean) {
        val p = prompt.trim()
        val r = ideal.trim()
        if (p.isEmpty() || r.isEmpty()) return
        val chatId = if (global) null else _state.value.activeChatId
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertExample(TrainingExample(chatId = chatId, userPrompt = p.take(300), idealResponse = r.take(500)))
            val examples = db.listExamples()
            LocalAiEngineHost.invalidateConversation()
            _state.update {
                it.copy(
                    examples = examples,
                    evolution = SelfTrainingEngine.computeEvolution(it.styleProfile, it.rules.size, examples.size),
                    toastMessage = "Training example added",
                )
            }
        }
    }

    fun deleteExample(exampleId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteExample(exampleId)
            val examples = db.listExamples()
            LocalAiEngineHost.invalidateConversation()
            _state.update {
                it.copy(
                    examples = examples,
                    evolution = SelfTrainingEngine.computeEvolution(it.styleProfile, it.rules.size, examples.size),
                )
            }
        }
    }

    fun updateCustomTone(tag: String) {
        val next = _state.value.styleProfile.copy(customToneTag = tag.trim().take(80))
        viewModelScope.launch(Dispatchers.IO) {
            db.saveStyleProfile(next)
            LocalAiEngineHost.invalidateConversation()
            _state.update { it.copy(styleProfile = next, toastMessage = "Tone updated") }
        }
    }

    fun resetBrain() {
        viewModelScope.launch(Dispatchers.IO) {
            db.resetBrain()
            val freshStyle = StyleProfile()
            LocalAiEngineHost.invalidateConversation()
            _state.update {
                it.copy(
                    styleProfile = freshStyle,
                    rules = emptyList(),
                    examples = emptyList(),
                    evolution = SelfTrainingEngine.computeEvolution(freshStyle, 0, 0),
                    toastMessage = "Brain reset to blank slate",
                )
            }
        }
    }

    // --- Model Hub, Downloads & Air-Gap Controls ---

    fun setAirGapMode(enabled: Boolean) {
        prefs.edit().putBoolean("air_gap", enabled).apply()
        if (enabled) {
            downloadJobs.values.forEach { it.cancel() }
            downloadJobs.clear()
        }
        _state.update {
            it.copy(
                airGapMode = enabled,
                downloads = if (enabled) emptyMap() else it.downloads,
                toastMessage = if (enabled) "Air-Gap Mode ON · 100% offline" else "Air-Gap Mode OFF · Model downloads enabled",
            )
        }
    }

    fun setBackendPreference(pref: BackendPreference) {
        prefs.edit().putString("backend", pref.name).apply()
        _state.update { it.copy(backendPreference = pref) }
        val loaded = _state.value.loadedModelSpec
        if (loaded != null) loadModel(loaded)
    }

    fun setMaxContextTokens(tokens: Int) {
        val clamped = tokens.coerceIn(1024, 8192)
        prefs.edit().putInt("max_ctx", clamped).apply()
        _state.update { it.copy(maxContextTokens = clamped) }
        val loaded = _state.value.loadedModelSpec
        if (loaded != null) loadModel(loaded)
    }

    fun setVisionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("vision_enabled", enabled).apply()
        _state.update { it.copy(visionEnabled = enabled) }
        val loaded = _state.value.loadedModelSpec
        if (loaded != null && loaded.supportsVision) loadModel(loaded)
    }

    fun downloadModel(spec: LocalModelSpec) {
        if (_state.value.airGapMode) {
            showToast("Turn off Air-Gap Mode to download models")
            return
        }
        if (downloadJobs[spec.id]?.isActive == true) return
        val job = viewModelScope.launch {
            val dest = ModelCatalog.fileFor(appContext, spec)
            try {
                ResumableModelDownloader.download(spec, dest) { progress ->
                    _state.update { it.copy(downloads = it.downloads + (spec.id to progress)) }
                }
                refreshModels()
                showToast("${spec.name} ready")
                loadModel(spec)
            } catch (_: CancellationException) {
                _state.update { it.copy(downloads = it.downloads - spec.id) }
            } catch (err: Throwable) {
                _state.update {
                    it.copy(
                        downloads = it.downloads + (
                            spec.id to ModelDownloadProgress(
                                modelId = spec.id,
                                active = false,
                                error = err.message?.take(100) ?: "Download failed",
                            )
                        ),
                    )
                }
            } finally {
                downloadJobs.remove(spec.id)
            }
        }
        downloadJobs[spec.id] = job
    }

    fun cancelDownload(modelId: String) {
        downloadJobs.remove(modelId)?.cancel()
        _state.update { it.copy(downloads = it.downloads - modelId) }
    }

    fun importLocalModel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            showToast("Importing model file…")
            runCatching {
                val resolver = appContext.contentResolver
                var displayName = "imported-${UUID.randomUUID().toString().take(6)}.litertlm"
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            c.getString(idx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                    }
                }
                val cleanName = displayName.replace(Regex("""[^A-Za-z0-9._-]"""), "_").let {
                    if (it.endsWith(".litertlm", ignoreCase = true)) it else "$it.litertlm"
                }
                val dest = File(ModelCatalog.modelsDir(appContext), cleanName)
                resolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                        }
                    }
                } ?: error("Could not read model file")
                cleanName
            }.onSuccess { fileName ->
                refreshModels()
                showToast("Imported $fileName")
            }.onFailure { err ->
                showToast(err.message?.take(72) ?: "Import failed")
            }
        }
    }

    fun loadModel(spec: LocalModelSpec) {
        if (_state.value.isGenerating) {
            showToast("Stop the active reply first")
            return
        }
        viewModelScope.launch {
            val st = _state.value
            val ctxTokens = minOf(st.maxContextTokens, spec.defaultContextTokens.coerceAtLeast(2048))
            val res = LocalAiEngineHost.loadModel(
                context = appContext,
                spec = spec,
                backendPreference = st.backendPreference,
                maxContextTokens = ctxTokens,
                enableVision = st.visionEnabled,
            )
            res.onSuccess {
                prefs.edit().putString("last_model_id", spec.id).apply()
                showToast("${spec.name} loaded (${it.activeBackend})")
            }.onFailure { err ->
                showToast(err.message?.take(80) ?: "Failed to load model")
            }
        }
    }

    fun unloadModel() {
        viewModelScope.launch {
            LocalAiEngineHost.unload()
            showToast("Model unloaded · RAM freed")
        }
    }

    fun deleteModel(spec: LocalModelSpec) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_state.value.engineStatus.loadedModelId == spec.id) {
                LocalAiEngineHost.unload()
            }
            val file = ModelCatalog.fileFor(appContext, spec)
            file.delete()
            File(file.parentFile, "${file.name}.part").delete()
            refreshModels()
            showToast("Deleted ${spec.name}")
        }
    }

    private fun refreshModels() {
        val models = ModelCatalog.discoverAllModels(appContext)
        val installed = models.filter { ModelCatalog.isInstalled(appContext, it) }.mapTo(mutableSetOf()) { it.id }
        val freeBytes = ModelCatalog.availableStorageBytes(appContext)
        _state.update {
            it.copy(
                models = models,
                installedModelIds = installed,
                freeStorageBytes = freeBytes,
            )
        }
    }

    private fun findPrecedingUserTurn(aiTurn: ChatTurn): ChatTurn? {
        val list = _state.value.messages
        val idx = list.indexOfFirst { it.id == aiTurn.id }
        if (idx <= 0) return null
        return list.subList(0, idx).lastOrNull { it.fromUser }
    }
}
