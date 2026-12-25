package com.jarves.mh.runtime

import com.jarves.mh.model.ChatMessage
import com.jarves.mh.model.ChangeItem
import com.jarves.mh.model.ProviderKind
import com.jarves.mh.model.ProviderProfile
import com.jarves.mh.model.ProjectKind
import com.jarves.mh.model.RuntimeEvent
import com.jarves.mh.model.ToolRequest
import kotlinx.coroutines.flow.Flow

data class RuntimeLaunchConfig(
    val executable: String,
    val arguments: List<String>,
    val environment: Map<String, String>,
)

interface RuntimeBridge {
    val events: Flow<RuntimeEvent>
    suspend fun startSession(projectId: String, projectSlug: String, projectKind: ProjectKind, prompt: String, conversationHistory: List<ChatMessage>, provider: ProviderProfile): String    suspend fun respondToApproval(request: ToolRequest, approved: Boolean)
    suspend fun stopSession(sessionId: String)
    suspend fun stopActiveSession()
    suspend fun undoLastChanges(projectId: String): Boolean
    suspend fun acceptLastChanges(projectId: String)
    suspend fun loadPendingChanges(projectId: String): List<ChangeItem>
    suspend fun undoFileChange(projectId: String, path: String): Boolean
    suspend fun acceptFileChange(projectId: String, path: String): Boolean
}

/** Keeps recent context while preventing an old chat from becoming an unbounded prompt allocation. */
internal fun List<ChatMessage>.recentWithinCharacterBudget(maxCharacters: Int): List<ChatMessage> {
    if (maxCharacters <= 0 || isEmpty()) return emptyList()
    var remaining = maxCharacters
    val selected = ArrayDeque<ChatMessage>()
    for (message in asReversed()) {
        if (remaining <= 0) break
        val text = if (message.text.length <= remaining) message.text else message.text.takeLast(remaining)
        selected.addFirst(message.copy(text = text))
        remaining -= text.length
        if (text.length < message.text.length) break
    }
    return selected.toList()
}

/**
 * Self-hosted Custom API servers (llama.cpp, LM Studio, Strata…) often need no key, but the agent
 * CLIs refuse to start without one. Send a harmless placeholder that such servers ignore.
 */
internal fun localServerPlaceholderKey(profile: ProviderProfile): String =
    if (profile.kind == ProviderKind.CUSTOM && !isFreeLlmApiEndpoint(profile.baseUrl)) "no-key-required" else ""

internal fun isFreeLlmApiEndpoint(baseUrl: String): Boolean = runCatching {
    val uri = java.net.URI(baseUrl.trim())
    uri.host != null && uri.port in setOf(3001, 31415)
}.getOrDefault(false)

/** Only the in-app loopback instance is auto-started; LAN/Termux gateways stay user-managed. */
internal fun isEmbeddedFreeLlmApiEndpoint(baseUrl: String): Boolean = runCatching {
    val uri = java.net.URI(baseUrl.trim())
    val host = uri.host?.lowercase()?.removePrefix("[")?.removeSuffix("]")
    uri.scheme.equals("http", ignoreCase = true) &&
        host in setOf("localhost", "127.0.0.1", "::1") &&
        uri.port == 3001 &&
        uri.path.orEmpty().let { it.isBlank() || it == "/" || it.trimEnd('/') == "/v1" }
}.getOrDefault(false)

object RuntimeLaunchConfigBuilder {
    fun build(
        profile: ProviderProfile,
        authToken: String? = null,
        localGatewayUrl: String? = null,
        localGatewayToken: String? = null,
    ): RuntimeLaunchConfig {
        val freeLlmApi = profile.kind == ProviderKind.CUSTOM && isFreeLlmApiEndpoint(profile.baseUrl)
        val environment = linkedMapOf(
            "DISABLE_AUTOUPDATER" to "1",
            // GitHub CLI is installed in the shared PRoot home. Keep authenticated Git
            // operations non-interactive so missing credentials fail clearly instead of hanging.
            "GH_PROMPT_DISABLED" to "1",
            "GH_NO_UPDATE_NOTIFIER" to "1",
            "GIT_TERMINAL_PROMPT" to "0",
            // Skip telemetry, error reporting and other background network calls. Each one costs
            // noticeable startup time inside PRoot, and none are needed on device.
            "CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC" to "1",
            "DISABLE_TELEMETRY" to "1",
            "DISABLE_ERROR_REPORTING" to "1",
        )
        when (profile.kind.protocol) {
            com.jarves.mh.model.ProviderProtocol.CLAUDE_LOGIN -> {
                require(!authToken.isNullOrBlank()) { "Enter a Claude subscription token first" }
                environment["CLAUDE_CODE_OAUTH_TOKEN"] = authToken
                // Claude Code gives API-key variables precedence over OAuth. Explicitly
                // clear them so a previous API provider can never shadow this token.
                environment["ANTHROPIC_API_KEY"] = ""
                environment["ANTHROPIC_AUTH_TOKEN"] = ""
            }
            com.jarves.mh.model.ProviderProtocol.ANTHROPIC -> {
                environment["ANTHROPIC_BASE_URL"] = profile.baseUrl.trimEnd('/')
                environment["ANTHROPIC_MODEL"] = profile.model
            }
            com.jarves.mh.model.ProviderProtocol.ANTHROPIC_GATEWAY -> {
                // Claude Code appends /v1/messages itself; accept base URLs entered with or
                // without /v1 so the agent hits the same endpoint as Test connection.
                environment["ANTHROPIC_BASE_URL"] = profile.baseUrl.trim().trimEnd('/').removeSuffix("/v1")
                environment["ANTHROPIC_MODEL"] = profile.model
            }
            com.jarves.mh.model.ProviderProtocol.OPENROUTER -> {
                environment["ANTHROPIC_BASE_URL"] = (localGatewayUrl ?: profile.resolvedBaseUrl).trimEnd('/')
                environment["ANTHROPIC_MODEL"] = profile.model
            }
            com.jarves.mh.model.ProviderProtocol.OPENAI_RESPONSES,
            com.jarves.mh.model.ProviderProtocol.OPENAI_CHAT,
            -> {
                require(!localGatewayUrl.isNullOrBlank()) { "A local format gateway is required for this provider" }
                environment["ANTHROPIC_BASE_URL"] = localGatewayUrl.trimEnd('/')
                environment["ANTHROPIC_MODEL"] = "claude-sonnet-4-6"
            }
        }
        val runtimeModel = environment["ANTHROPIC_MODEL"] ?: profile.model
        if (profile.kind.protocol != com.jarves.mh.model.ProviderProtocol.CLAUDE_LOGIN) {
            environment["ANTHROPIC_DEFAULT_OPUS_MODEL"] = runtimeModel
            environment["ANTHROPIC_DEFAULT_SONNET_MODEL"] = runtimeModel
            environment["ANTHROPIC_DEFAULT_HAIKU_MODEL"] = runtimeModel
            environment["ANTHROPIC_SMALL_MODEL"] = runtimeModel
            environment["ANTHROPIC_FAST_MODEL"] = runtimeModel
            environment["CLAUDE_CODE_SUBAGENT_MODEL"] = runtimeModel
            environment["CLAUDE_CODE_ENABLE_GATEWAY_MODEL_DISCOVERY"] = "1"
            environment["CLAUDE_CODE_DISABLE_TOKEN_COUNTING"] = "1"
            environment["DISABLE_TELEMETRY"] = "1"
            if (!authToken.isNullOrBlank()) {
                environment["ANTHROPIC_AUTH_TOKEN"] = authToken
                if (profile.kind == com.jarves.mh.model.ProviderKind.LLM_ROUTER) {
                    environment["ANTHROPIC_API_KEY"] = ""
                    environment["OPENROUTER_API_KEY"] = authToken
                } else {
                    environment["ANTHROPIC_API_KEY"] = authToken
                }
            }
            if (freeLlmApi) {
                // Keep the selected primary model, but route background work through the
                // gateway's cheaper Claude alias instead of silently using the Opus model
                // for every helper/sub-agent request.
                environment["ANTHROPIC_DEFAULT_OPUS_MODEL"] = "claude-opus-4-5"
                environment["ANTHROPIC_DEFAULT_SONNET_MODEL"] = "claude-sonnet-4-5"
                environment["ANTHROPIC_DEFAULT_HAIKU_MODEL"] = "claude-haiku-4-5"
                environment["ANTHROPIC_SMALL_MODEL"] = "claude-haiku-4-5"
                environment["ANTHROPIC_FAST_MODEL"] = "claude-haiku-4-5"
                environment["CLAUDE_CODE_SUBAGENT_MODEL"] = "claude-haiku-4-5"
                environment["CLAUDE_CODE_GATEWAY_MODEL_DISCOVERY_TIMEOUT_MS"] = "10000"
                // FreeLLMAPI applies these request-side hints only when compression is
                // enabled in its own settings; the server remains the authority.
                environment["ANTHROPIC_CUSTOM_HEADERS"] =
                    "X-FreeLLM-Compress: standard\nX-FreeLLM-Task-Type: code"
            }
        }

        if (
            profile.kind == ProviderKind.LLM_ROUTER &&
            !localGatewayUrl.isNullOrBlank() &&
            !localGatewayToken.isNullOrBlank()
        ) {
            // The local HTTP proxy is reachable on loopback; require a per-session
            // random secret so other local apps cannot spend the saved provider key.
            environment["ANTHROPIC_CUSTOM_HEADERS"] = "X-Forge-Gateway-Token: $localGatewayToken"
        }

        // An explicitly configured economy model is used for Claude Code
        // subagents and its Explore/Plan (Opus-alias) helpers. The main
        // ANTHROPIC_MODEL and default Sonnet model remain untouched.
        val backgroundModel = profile.backgroundModel.trim()
        if (backgroundModel.isNotEmpty()) {
            environment["ANTHROPIC_DEFAULT_OPUS_MODEL"] = backgroundModel
            environment["ANTHROPIC_DEFAULT_HAIKU_MODEL"] = backgroundModel
            environment["ANTHROPIC_SMALL_MODEL"] = backgroundModel
            environment["ANTHROPIC_FAST_MODEL"] = backgroundModel
            environment["CLAUDE_CODE_SUBAGENT_MODEL"] = backgroundModel
            environment["CLAUDE_CODE_SUBAGENT_MODEL_FORCE"] = "1"
        }

        return RuntimeLaunchConfig(
            executable = "/usr/local/bin/claude",
            arguments = listOf("-p", "--input-format", "stream-json", "--output-format", "stream-json", "--verbose"),
            environment = environment,
        )
    }
}
