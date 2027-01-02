package com.jarves.mh.engine

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ToolSet
import com.google.ai.edge.litertlm.tool
import com.jarves.mh.model.BackendPreference
import com.jarves.mh.model.EnginePhase
import com.jarves.mh.model.EngineStatus
import com.jarves.mh.model.LocalModelSpec
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class GenerationResult(
    val fullText: String,
    val tokensPerSec: Float,
    val ttftMillis: Long,
    val cancelled: Boolean,
)

/**
 * Application-scoped single-owner controller for LiteRT-LM (0.20.0).
 *
 * Enforces every LiteRT-LM native lifecycle guarantee:
 * - Single dedicated background thread owns Engine & Conversation (never main thread).
 * - Engine is stored ONLY after initialize() succeeds; never closed if initialize() threw.
 * - Automatic GPU -> CPU fallback if a device lacks OpenCL or runs tight on VRAM.
 * - Registers Kotlin ToolSet via `tool(toolSet)` on ConversationConfig when tools are enabled.
 * - Conversation is reused across turns for instant KV-cache prefill, and rebuilt
 *   transparently when switching chats, toggling tools, or updating trained rules/examples.
 */
object LocalAiEngineHost {
    private val engineDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "aura-litert-lm").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val hostScope = CoroutineScope(SupervisorJob() + engineDispatcher)
    private val mutex = Mutex()

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var loadedModelPath: String? = null
    private var loadedModelSpec: LocalModelSpec? = null
    private var loadedContextTokens: Int = 0
    private var loadedBackendPref: BackendPreference = BackendPreference.AUTO
    private var loadedVisionEnabled: Boolean = false
    private var activeConversationSignature: String? = null
    @Volatile private var cancelRequested: Boolean = false
    @Volatile private var logLevelConfigured: Boolean = false

    private val mutableStatus = MutableStateFlow(EngineStatus())
    val status: StateFlow<EngineStatus> = mutableStatus.asStateFlow()

    fun isReady(): Boolean = engine != null && mutableStatus.value.phase == EnginePhase.READY

    suspend fun loadModel(
        context: Context,
        spec: LocalModelSpec,
        backendPreference: BackendPreference,
        maxContextTokens: Int,
        enableVision: Boolean,
    ): Result<EngineStatus> = withContext(engineDispatcher) {
        mutex.withLock {
            runCatching {
                val modelFile = ModelCatalog.fileFor(context, spec)
                require(modelFile.isFile && modelFile.length() > 0L) {
                    "Model file missing. Download ${spec.name} first."
                }
                val visionFlag = enableVision && spec.supportsVision
                if (engine != null &&
                    loadedModelPath == modelFile.absolutePath &&
                    loadedContextTokens == maxContextTokens &&
                    loadedBackendPref == backendPreference &&
                    loadedVisionEnabled == visionFlag
                ) {
                    return@runCatching mutableStatus.value
                }

                releaseLocked()
                configureLoggingOnce()

                mutableStatus.value = EngineStatus(
                    phase = EnginePhase.LOADING,
                    loadedModelId = spec.id,
                    loadedModelName = spec.name,
                    message = "Loading ${spec.name}…",
                )

                val cacheDir = File(context.cacheDir, "litert-cache").apply { mkdirs() }.absolutePath
                val (initializedEngine, resolvedBackendName) = initializeWithFallback(
                    modelPath = modelFile.absolutePath,
                    cacheDir = cacheDir,
                    preference = backendPreference,
                    maxContextTokens = maxContextTokens,
                    enableVision = visionFlag,
                )

                engine = initializedEngine
                loadedModelPath = modelFile.absolutePath
                loadedModelSpec = spec
                loadedContextTokens = maxContextTokens
                loadedBackendPref = backendPreference
                loadedVisionEnabled = visionFlag
                activeConversationSignature = null

                val readyStatus = EngineStatus(
                    phase = EnginePhase.READY,
                    loadedModelId = spec.id,
                    loadedModelName = spec.name,
                    activeBackend = resolvedBackendName,
                    message = "${spec.name} · $resolvedBackendName",
                )
                mutableStatus.value = readyStatus
                readyStatus
            }.onFailure { err ->
                mutableStatus.value = EngineStatus(
                    phase = EnginePhase.ERROR,
                    loadedModelId = spec.id,
                    loadedModelName = spec.name,
                    message = err.message?.take(120) ?: "Could not load ${spec.name}",
                )
            }
        }
    }

    /**
     * Streams a reply on the dedicated LiteRT-LM thread. Reuses KV-cache when the chat +
     * trained prompt + tool configuration signature hasn't changed; otherwise rebuilds cleanly.
     */
    suspend fun generateReply(
        conversationSignature: String,
        systemPrompt: String,
        initialHistoryPairs: List<Pair<Boolean, String>>,
        userText: String,
        imageFilePath: String?,
        temperature: Double,
        toolSet: ToolSet? = null,
        onTokenChunk: (partialText: String, liveTokPerSec: Float) -> Unit,
    ): Result<GenerationResult> = withContext(engineDispatcher) {
        mutex.withLock {
            val activeEngine = engine ?: return@withLock Result.failure(
                IllegalStateException("No local model loaded. Open Models to load one."),
            )
            cancelRequested = false
            val previousStatus = mutableStatus.value
            mutableStatus.value = previousStatus.copy(
                phase = EnginePhase.GENERATING,
                message = "Thinking locally…",
            )

            try {
                if (conversation == null || activeConversationSignature != conversationSignature) {
                    closeConversationLocked()
                    val initMessages = initialHistoryPairs.map { (fromUser, content) ->
                        if (fromUser) Message.user(content) else Message.model(content)
                    }
                    val registeredTools = if (toolSet != null) listOf(tool(toolSet)) else emptyList()
                    val config = ConversationConfig(
                        systemInstruction = Contents.of(systemPrompt),
                        initialMessages = initMessages,
                        tools = registeredTools,
                        samplerConfig = SamplerConfig(
                            topK = 32,
                            topP = 0.92,
                            temperature = temperature.coerceIn(0.1, 1.3),
                        ),
                    )
                    conversation = activeEngine.createConversation(config)
                    activeConversationSignature = conversationSignature
                }

                val activeConv = checkNotNull(conversation)
                val contents = if (!imageFilePath.isNullOrBlank() && loadedVisionEnabled && File(imageFilePath).isFile) {
                    Contents.of(
                        Content.ImageFile(imageFilePath),
                        Content.Text(userText.ifBlank { "Describe this image." }),
                    )
                } else {
                    Contents.of(Content.Text(userText))
                }

                val startedNs = System.nanoTime()
                var firstTokenNs = 0L
                var chunkCount = 0
                val builder = StringBuilder()

                try {
                    activeConv.sendMessageAsync(contents).collect { chunk ->
                        val piece = chunk.toString()
                        if (piece.isNotEmpty()) {
                            if (firstTokenNs == 0L) firstTokenNs = System.nanoTime()
                            chunkCount += 1
                            builder.append(piece)
                            val elapsedSec = ((System.nanoTime() - firstTokenNs).coerceAtLeast(1L)) / 1_000_000_000.0
                            val approxTokens = (builder.length / 4.0).coerceAtLeast(chunkCount.toDouble())
                            val tokPerSec = if (elapsedSec > 0.05) (approxTokens / elapsedSec).toFloat() else 0f
                            onTokenChunk(builder.toString(), tokPerSec)
                        }
                    }
                } catch (e: CancellationException) {
                    if (!cancelRequested) throw e
                }

                val totalMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(1L)
                val ttftMs = if (firstTokenNs > 0L) ((firstTokenNs - startedNs) / 1_000_000L).coerceAtLeast(1L) else totalMs
                val decodeSec = if (firstTokenNs > 0L) {
                    ((System.nanoTime() - firstTokenNs).coerceAtLeast(1L)) / 1_000_000_000.0
                } else {
                    totalMs / 1000.0
                }
                val finalTokens = (builder.length / 4.0).coerceAtLeast(chunkCount.toDouble())
                val finalTps = if (decodeSec > 0.02 && builder.isNotEmpty()) (finalTokens / decodeSec).toFloat() else 0f

                if (cancelRequested) {
                    closeConversationLocked()
                }

                mutableStatus.value = previousStatus.copy(
                    phase = EnginePhase.READY,
                    message = "${previousStatus.loadedModelName ?: "Local"} · ${previousStatus.activeBackend}",
                    lastTokensPerSec = finalTps,
                    lastTtftMillis = ttftMs,
                )

                Result.success(
                    GenerationResult(
                        fullText = builder.toString().trim(),
                        tokensPerSec = finalTps,
                        ttftMillis = ttftMs,
                        cancelled = cancelRequested,
                    ),
                )
            } catch (error: Throwable) {
                closeConversationLocked()
                mutableStatus.value = previousStatus.copy(
                    phase = EnginePhase.READY,
                    message = error.message?.take(100) ?: "Generation error",
                )
                Result.failure(error)
            }
        }
    }

    /**
     * One-shot ephemeral stream for system-wide `ProcessTextActivity` overlay so it never
     * corrupts the main app's cached chat conversation or reloads model weights.
     */
    suspend fun generateOneShot(
        systemPrompt: String,
        userText: String,
        onTokenChunk: (partialText: String) -> Unit,
    ): Result<String> = withContext(engineDispatcher) {
        mutex.withLock {
            val activeEngine = engine ?: return@withLock Result.failure(
                IllegalStateException("No local model loaded yet."),
            )
            cancelRequested = false
            val previousStatus = mutableStatus.value
            mutableStatus.value = previousStatus.copy(phase = EnginePhase.GENERATING, message = "Quick assist…")
            var tempConv: Conversation? = null
            try {
                // Temporarily close cached conversation to respect LiteRT-LM's 1-active-conversation memory budget on 6 GB RAM.
                closeConversationLocked()
                tempConv = activeEngine.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(systemPrompt),
                        samplerConfig = SamplerConfig(topK = 32, topP = 0.9, temperature = 0.6),
                    ),
                )
                val builder = StringBuilder()
                try {
                    tempConv.sendMessageAsync(Contents.of(Content.Text(userText))).collect { chunk ->
                        val piece = chunk.toString()
                        if (piece.isNotEmpty()) {
                            builder.append(piece)
                            onTokenChunk(builder.toString())
                        }
                    }
                } catch (e: CancellationException) {
                    if (!cancelRequested) throw e
                }
                mutableStatus.value = previousStatus.copy(phase = EnginePhase.READY)
                Result.success(builder.toString().trim())
            } catch (error: Throwable) {
                mutableStatus.value = previousStatus.copy(phase = EnginePhase.READY)
                Result.failure(error)
            } finally {
                tempConv?.let { runCatching { it.close() } }
            }
        }
    }

    fun cancelGeneration() {
        cancelRequested = true
        runCatching { conversation?.cancelProcess() }
    }

    fun invalidateConversation() {
        activeConversationSignature = null
    }

    suspend fun unload() = withContext(engineDispatcher) {
        cancelRequested = true
        runCatching { conversation?.cancelProcess() }
        mutex.withLock {
            releaseLocked()
            mutableStatus.value = EngineStatus(
                phase = EnginePhase.IDLE,
                message = "Model unloaded · RAM freed",
            )
        }
    }

    private fun initializeWithFallback(
        modelPath: String,
        cacheDir: String,
        preference: BackendPreference,
        maxContextTokens: Int,
        enableVision: Boolean,
    ): Pair<Engine, String> {
        val attempts: List<Pair<Backend, String>> = when (preference) {
            BackendPreference.CPU -> listOf(Backend.CPU() to "CPU")
            BackendPreference.GPU -> listOf(Backend.GPU() to "GPU", Backend.CPU() to "CPU")
            BackendPreference.AUTO -> listOf(Backend.GPU() to "GPU", Backend.CPU() to "CPU")
        }

        var lastError: Throwable? = null
        for ((backend, label) in attempts) {
            try {
                val cfg = EngineConfig(
                    modelPath = modelPath,
                    backend = backend,
                    visionBackend = if (enableVision) backend else null,
                    maxNumTokens = maxContextTokens,
                    cacheDir = cacheDir,
                )
                val candidate = Engine(cfg)
                candidate.initialize()
                return candidate to label
            } catch (err: Throwable) {
                lastError = err
            }
        }
        throw lastError ?: IllegalStateException("Failed to initialize LiteRT-LM engine")
    }

    private fun closeConversationLocked() {
        val conv = conversation
        conversation = null
        activeConversationSignature = null
        if (conv != null) {
            runCatching { conv.close() }
        }
    }

    private fun releaseLocked() {
        closeConversationLocked()
        val eng = engine
        engine = null
        loadedModelPath = null
        loadedModelSpec = null
        if (eng != null) {
            runCatching { eng.close() }
        }
    }

    private fun configureLoggingOnce() {
        if (!logLevelConfigured) {
            logLevelConfigured = true
            runCatching { Engine.setNativeMinLogSeverity(LogSeverity.ERROR) }
        }
    }
}
