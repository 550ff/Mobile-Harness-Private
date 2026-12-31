package com.jarves.mh.runtime

import android.content.Context
import android.system.Os
import com.jarves.mh.data.ApiKeyVault
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal const val GITHUB_MCP_SERVER_ID = "github"
internal const val GITHUB_MCP_DEFAULT_URL = "https://api.githubcopilot.com/mcp/"
internal const val GITHUB_MCP_READONLY_URL = "https://api.githubcopilot.com/mcp/readonly"

internal val GITHUB_TOOLSET_OPTIONS = listOf(
    "repos",
    "issues",
    "pull_requests",
    "actions",
    "code_security",
    "users",
)

internal data class ForgeGitHubPluginConfig(
    val enabled: Boolean = false,
    val readonly: Boolean = false,
    val toolsets: Set<String> = setOf("repos", "issues", "pull_requests", "actions"),
    val login: String? = null,
    val enableAgy: Boolean = true,
    val enableClaude: Boolean = true,
    val lastToolCount: Int = 0,
    val hasToken: Boolean = false,
)

internal data class ForgeCustomMcpServer(
    val name: String,
    val url: String,
    val bearerToken: String = "",
    val enabled: Boolean = true,
    val enableAgy: Boolean = true,
    val enableClaude: Boolean = true,
)

internal data class ForgeMcpProbeResult(
    val ok: Boolean,
    val tools: List<String> = emptyList(),
    val login: String? = null,
    val error: String? = null,
    val latencyMs: Long = 0L,
)

internal data class ForgePluginsSnapshot(
    val github: ForgeGitHubPluginConfig = ForgeGitHubPluginConfig(),
    val customServers: List<ForgeCustomMcpServer> = emptyList(),
    val syncedAgy: Boolean = false,
    val syncedClaude: Boolean = false,
)

/**
 * Direct remote Streamable HTTP MCP plugin manager (no local Git cloning required).
 * Stores tokens encrypted in Android Keystore via ApiKeyVault and writes chmod-600
 * native configs into:
 * - Antigravity CLI: ~/.gemini/config/mcp_config.json AND ~/.gemini/antigravity-cli/mcp_config.json
 * - Claude Code: ~/.claude.json (top-level mcpServers, preserving existing keys)
 */
internal object ForgeMcpPluginManager {
    private const val VAULT_GITHUB_PAT = "forge_mcp_github_pat"
    private const val VAULT_META_B64 = "forge_mcp_registry_v1"
    private const val INITIAL_PROTOCOL = "2025-11-25"
    private const val MAX_BODY_BYTES = 512 * 1024

    private val lock = Any()
    private val mutableSnapshot = MutableStateFlow(ForgePluginsSnapshot())
    val snapshot: StateFlow<ForgePluginsSnapshot> = mutableSnapshot.asStateFlow()

    fun refresh(context: Context): ForgePluginsSnapshot = synchronized(lock) {
        val loaded = loadLocked(context)
        mutableSnapshot.value = loaded
        loaded
    }

    fun getGitHubToken(context: Context): String? = synchronized(lock) {
        runCatching { ApiKeyVault(context).get(VAULT_GITHUB_PAT)?.trim()?.takeIf(String::isNotEmpty) }.getOrNull()
    }

    fun saveGitHubPlugin(
        context: Context,
        tokenInput: String?,
        enabled: Boolean,
        readonly: Boolean,
        toolsets: Set<String>,
        enableAgy: Boolean,
        enableClaude: Boolean,
        login: String? = null,
        lastToolCount: Int? = null,
    ): Result<ForgePluginsSnapshot> = runCatching {
        synchronized(lock) {
            val vault = ApiKeyVault(context)
            val current = loadLocked(context)
            val cleanedToken = tokenInput?.trim()
            if (!cleanedToken.isNullOrEmpty()) {
                vault.put(VAULT_GITHUB_PAT, cleanedToken)
            }
            val tokenPresent = !vault.get(VAULT_GITHUB_PAT).isNullOrBlank()
            val updatedGitHub = current.github.copy(
                enabled = enabled && tokenPresent,
                readonly = readonly,
                toolsets = toolsets.ifEmpty { setOf("repos", "issues", "pull_requests") },
                login = login ?: current.github.login,
                enableAgy = enableAgy,
                enableClaude = enableClaude,
                lastToolCount = lastToolCount ?: current.github.lastToolCount,
                hasToken = tokenPresent,
            )
            persistLocked(context, updatedGitHub, current.customServers)
            val synced = syncToRuntimesLocked(context, updatedGitHub, current.customServers)
            val next = ForgePluginsSnapshot(
                github = updatedGitHub,
                customServers = current.customServers,
                syncedAgy = synced.first,
                syncedClaude = synced.second,
            )
            mutableSnapshot.value = next
            next
        }
    }

    fun disconnectGitHub(context: Context): ForgePluginsSnapshot = synchronized(lock) {
        val vault = ApiKeyVault(context)
        runCatching { vault.remove(VAULT_GITHUB_PAT) }
        val current = loadLocked(context)
        val cleared = ForgeGitHubPluginConfig(enabled = false, hasToken = false)
        persistLocked(context, cleared, current.customServers)
        val synced = syncToRuntimesLocked(context, cleared, current.customServers)
        val next = ForgePluginsSnapshot(
            github = cleared,
            customServers = current.customServers,
            syncedAgy = synced.first,
            syncedClaude = synced.second,
        )
        mutableSnapshot.value = next
        next
    }

    fun toggleGitHubQuick(context: Context): ForgePluginsSnapshot = synchronized(lock) {
        val current = loadLocked(context)
        if (!current.github.hasToken) return@synchronized current
        val toggled = current.github.copy(enabled = !current.github.enabled)
        persistLocked(context, toggled, current.customServers)
        val synced = syncToRuntimesLocked(context, toggled, current.customServers)
        val next = ForgePluginsSnapshot(
            github = toggled,
            customServers = current.customServers,
            syncedAgy = synced.first,
            syncedClaude = synced.second,
        )
        mutableSnapshot.value = next
        next
    }

    fun addOrUpdateCustomServer(context: Context, server: ForgeCustomMcpServer): Result<ForgePluginsSnapshot> =
        runCatching {
            val cleanName = server.name.trim()
            require(cleanName.matches(Regex("[A-Za-z0-9_-]{1,32}"))) {
                "Name must be 1–32 letters, numbers, _ or -"
            }
            require(!cleanName.equals(GITHUB_MCP_SERVER_ID, ignoreCase = true)) {
                "Name 'github' is reserved for the built-in GitHub plugin"
            }
            val cleanUrl = validateRemoteMcpUrl(server.url)
            synchronized(lock) {
                val current = loadLocked(context)
                val updated = current.customServers
                    .filterNot { it.name.equals(cleanName, ignoreCase = true) } +
                    server.copy(name = cleanName, url = cleanUrl, bearerToken = server.bearerToken.trim())
                require(updated.size <= 24) { "Maximum 24 custom MCP plugins" }
                persistLocked(context, current.github, updated)
                val synced = syncToRuntimesLocked(context, current.github, updated)
                val next = ForgePluginsSnapshot(
                    github = current.github,
                    customServers = updated.sortedBy { it.name.lowercase() },
                    syncedAgy = synced.first,
                    syncedClaude = synced.second,
                )
                mutableSnapshot.value = next
                next
            }
        }

    fun toggleCustomServer(context: Context, name: String): ForgePluginsSnapshot = synchronized(lock) {
        val current = loadLocked(context)
        val updated = current.customServers.map {
            if (it.name == name) it.copy(enabled = !it.enabled) else it
        }
        persistLocked(context, current.github, updated)
        val synced = syncToRuntimesLocked(context, current.github, updated)
        val next = ForgePluginsSnapshot(
            github = current.github,
            customServers = updated,
            syncedAgy = synced.first,
            syncedClaude = synced.second,
        )
        mutableSnapshot.value = next
        next
    }

    fun removeCustomServer(context: Context, name: String): ForgePluginsSnapshot = synchronized(lock) {
        val current = loadLocked(context)
        val updated = current.customServers.filterNot { it.name == name }
        persistLocked(context, current.github, updated)
        val synced = syncToRuntimesLocked(context, current.github, updated)
        val next = ForgePluginsSnapshot(
            github = current.github,
            customServers = updated,
            syncedAgy = synced.first,
            syncedClaude = synced.second,
        )
        mutableSnapshot.value = next
        next
    }

    fun syncToRuntimes(context: Context): ForgePluginsSnapshot = synchronized(lock) {
        val current = loadLocked(context)
        val synced = syncToRuntimesLocked(context, current.github, current.customServers)
        val next = current.copy(syncedAgy = synced.first, syncedClaude = synced.second)
        mutableSnapshot.value = next
        next
    }

    suspend fun testGitHubPlugin(
        context: Context,
        tokenOverride: String? = null,
        readonly: Boolean,
        toolsets: Set<String>,
    ): ForgeMcpProbeResult = withContext(Dispatchers.IO) {
        val startNs = System.nanoTime()
        val token = tokenOverride?.trim()?.takeIf(String::isNotEmpty)
            ?: getGitHubToken(context)
            ?: return@withContext ForgeMcpProbeResult(ok = false, error = "Paste a GitHub Personal Access Token first")

        val login = verifyGitHubLogin(token)
        val endpoint = if (readonly) GITHUB_MCP_READONLY_URL else GITHUB_MCP_DEFAULT_URL
        val headers = linkedMapOf("Authorization" to "Bearer $token").apply {
            val cleanedToolsets = toolsets.map(String::trim).filter(String::isNotEmpty)
            if (cleanedToolsets.isNotEmpty()) put("X-MCP-Toolsets", cleanedToolsets.joinToString(","))
            if (readonly) put("X-MCP-Readonly", "true")
        }
        val probe = probeRemoteHttpMcp(endpoint, headers)
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
        if (!probe.ok) {
            return@withContext probe.copy(login = login, latencyMs = elapsedMs)
        }
        synchronized(lock) {
            val current = loadLocked(context)
            if (current.github.hasToken && (tokenOverride.isNullOrBlank() || tokenOverride.trim() == getGitHubToken(context))) {
                val updated = current.github.copy(
                    login = login ?: current.github.login,
                    lastToolCount = probe.tools.size,
                )
                persistLocked(context, updated, current.customServers)
                mutableSnapshot.value = current.copy(github = updated)
            }
        }
        probe.copy(login = login, latencyMs = elapsedMs)
    }

    suspend fun testCustomServer(server: ForgeCustomMcpServer): ForgeMcpProbeResult = withContext(Dispatchers.IO) {
        val startNs = System.nanoTime()
        val headers = buildMap<String, String> {
            if (server.bearerToken.isNotBlank()) put("Authorization", "Bearer ${server.bearerToken.trim()}")
        }
        val res = probeRemoteHttpMcp(server.url, headers)
        res.copy(latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L))
    }

    internal fun verifyGitHubLogin(token: String): String? = runCatching {
        val conn = URI("https://api.github.com/user").toURL().openConnection() as HttpURLConnection
        conn.connectTimeout = 6_000
        conn.readTimeout = 6_000
        conn.requestMethod = "GET"
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("Authorization", "Bearer $token")
        conn.setRequestProperty("User-Agent", "ForgeStudio-MCP")
        try {
            if (conn.responseCode in 200..299) {
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                JSONObject(text).optString("login").takeIf(String::isNotBlank)
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    /** Direct Kotlin Streamable HTTP MCP handshake (initialize -> notifications/initialized -> tools/list). */
    internal fun probeRemoteHttpMcp(
        endpoint: String,
        customHeaders: Map<String, String>,
    ): ForgeMcpProbeResult {
        return try {
            val safeUrl = validateRemoteMcpUrl(endpoint)
            var sessionId: String? = null
            var protocol = INITIAL_PROTOCOL

            fun postRpc(bodyJson: String, expectReply: Boolean): JSONObject? {
                val conn = URI(safeUrl).toURL().openConnection() as HttpURLConnection
                conn.connectTimeout = 8_000
                conn.readTimeout = 12_000
                conn.instanceFollowRedirects = false
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("Accept", "application/json, text/event-stream")
                conn.setRequestProperty("MCP-Protocol-Version", protocol)
                conn.setRequestProperty("User-Agent", "ForgeStudio-MCP")
                sessionId?.let { conn.setRequestProperty("Mcp-Session-Id", it) }
                customHeaders.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                try {
                    conn.outputStream.use { it.write(bodyJson.toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    if (code == 401 || code == 403) {
                        throw IllegalStateException("Auth failed (HTTP $code) — check token scopes")
                    }
                    if (code !in 200..299) {
                        val errBody = runCatching {
                            conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(200) }
                        }.getOrNull().orEmpty()
                        throw IllegalStateException("HTTP $code${if (errBody.isNotBlank()) ": $errBody" else ""}")
                    }
                    conn.getHeaderField("Mcp-Session-Id")?.takeIf(String::isNotBlank)?.let { sessionId = it }
                    if (!expectReply || code == 202 || code == 204) {
                        runCatching { conn.inputStream?.close() }
                        return null
                    }
                    val contentType = conn.contentType.orEmpty()
                    val raw = conn.inputStream.use { input ->
                        val buf = ByteArray(8192)
                        val out = java.io.ByteArrayOutputStream()
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            if (out.size() + n > MAX_BODY_BYTES) break
                            out.write(buf, 0, n)
                        }
                        out.toByteArray().toString(Charsets.UTF_8)
                    }
                    parseSseJsonRpcReply(raw, contentType)
                } finally {
                    conn.disconnect()
                }
            }

            val initPayload = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", 1)
                .put("method", "initialize")
                .put(
                    "params",
                    JSONObject()
                        .put("protocolVersion", INITIAL_PROTOCOL)
                        .put("capabilities", JSONObject())
                        .put("clientInfo", JSONObject().put("name", "Forge Studio").put("version", "2.0")),
                )
                .toString()

            val initResp = postRpc(initPayload, expectReply = true)
                ?: return ForgeMcpProbeResult(ok = false, error = "Server returned empty initialize reply")
            initResp.optJSONObject("error")?.let { err ->
                return ForgeMcpProbeResult(ok = false, error = err.optString("message", "Initialize rejected"))
            }
            initResp.optJSONObject("result")?.optString("protocolVersion")?.takeIf(String::isNotBlank)?.let {
                protocol = it
            }

            val notifyPayload = JSONObject()
                .put("jsonrpc", "2.0")
                .put("method", "notifications/initialized")
                .toString()
            runCatching { postRpc(notifyPayload, expectReply = false) }

            val toolsPayload = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", 2)
                .put("method", "tools/list")
                .put("params", JSONObject())
                .toString()
            val toolsResp = postRpc(toolsPayload, expectReply = true)
            val toolNames = buildList<String> {
                val arr = toolsResp?.optJSONObject("result")?.optJSONArray("tools")
                if (arr != null) {
                    for (i in 0 until minOf(arr.length(), 150)) {
                        val toolName = arr.optJSONObject(i)?.optString("name").orEmpty()
                        if (toolName.isNotBlank()) add(toolName)
                    }
                }
            }
            ForgeMcpProbeResult(ok = true, tools = toolNames)
        } catch (error: Throwable) {
            ForgeMcpProbeResult(
                ok = false,
                error = error.message?.take(220) ?: "Could not reach MCP server",
            )
        }
    }

    internal fun validateRemoteMcpUrl(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "Enter an MCP server URL" }
        val uri = URI(trimmed)
        require(uri.host != null && uri.userInfo == null && uri.fragment == null) {
            "Enter a valid HTTPS MCP endpoint"
        }
        val isHttps = uri.scheme.equals("https", ignoreCase = true)
        val isLoopback = uri.scheme.equals("http", ignoreCase = true) &&
            uri.host in setOf("localhost", "127.0.0.1", "[::1]")
        require(isHttps || isLoopback) {
            "Use an HTTPS endpoint (HTTP allowed only for localhost)"
        }
        return uri.toASCIIString()
    }

    internal fun parseSseJsonRpcReply(raw: String, contentType: String): JSONObject? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (!contentType.contains("text/event-stream", ignoreCase = true) && !trimmed.startsWith("data:")) {
            return runCatching { JSONObject(trimmed) }.getOrNull()
        }
        val dataLines = trimmed.split(Regex("\\r?\\n\\r?\\n"))
            .mapNotNull { block ->
                val data = block.lineSequence()
                    .filter { it.startsWith("data:") }
                    .map { it.removePrefix("data:").trimStart() }
                    .joinToString("\n")
                data.takeIf(String::isNotBlank)
            }
        return dataLines.asReversed().firstNotNullOfOrNull { payload ->
            runCatching { JSONObject(payload) }.getOrNull()
        }
    }

    internal fun buildGitHubMcpEntry(
        token: String,
        readonly: Boolean,
        toolsets: Set<String>,
        forAntigravity: Boolean,
    ): JSONObject {
        val url = if (readonly) GITHUB_MCP_READONLY_URL else GITHUB_MCP_DEFAULT_URL
        val headers = JSONObject().put("Authorization", "Bearer $token")
        val cleaned = toolsets.map(String::trim).filter(String::isNotEmpty)
        if (cleaned.isNotEmpty()) headers.put("X-MCP-Toolsets", cleaned.joinToString(","))
        if (readonly) headers.put("X-MCP-Readonly", "true")

        return if (forAntigravity) {
            JSONObject()
                .put("serverUrl", url)
                .put("headers", headers)
        } else {
            JSONObject()
                .put("type", "http")
                .put("url", url)
                .put("headers", headers)
        }
    }

    internal fun mergeMcpConfigJson(
        existingJson: String,
        managedServers: Map<String, JSONObject>,
        managedKeysToPrune: Set<String>,
    ): String {
        val root = runCatching {
            if (existingJson.isBlank()) JSONObject() else JSONObject(existingJson)
        }.getOrElse { JSONObject() }
        val servers = root.optJSONObject("mcpServers") ?: JSONObject()
        managedKeysToPrune.forEach { servers.remove(it) }
        managedServers.forEach { (name, cfg) -> servers.put(name, cfg) }
        root.put("mcpServers", servers)
        return root.toString(2) + "\n"
    }

    private fun loadLocked(context: Context): ForgePluginsSnapshot {
        val vault = ApiKeyVault(context)
        val hasToken = !runCatching { vault.get(VAULT_GITHUB_PAT) }.getOrNull().isNullOrBlank()
        val encoded = runCatching { vault.get(VAULT_META_B64) }.getOrNull()
        if (encoded.isNullOrBlank()) {
            return ForgePluginsSnapshot(
                github = ForgeGitHubPluginConfig(hasToken = hasToken),
            )
        }
        return runCatching {
            val json = JSONObject(String(Base64.getDecoder().decode(encoded), Charsets.UTF_8))
            val ghObj = json.optJSONObject("github")
            val toolsetsArr = ghObj?.optJSONArray("toolsets")
            val toolsets = buildSet<String> {
                if (toolsetsArr != null) {
                    for (i in 0 until toolsetsArr.length()) {
                        val value = toolsetsArr.optString(i)
                        if (value.isNotBlank()) add(value)
                    }
                }
            }.ifEmpty { setOf("repos", "issues", "pull_requests", "actions") }
            val github = ForgeGitHubPluginConfig(
                enabled = (ghObj?.optBoolean("enabled", false) ?: false) && hasToken,
                readonly = ghObj?.optBoolean("readonly", false) ?: false,
                toolsets = toolsets,
                login = ghObj?.optString("login")?.takeIf(String::isNotBlank),
                enableAgy = ghObj?.optBoolean("enableAgy", true) ?: true,
                enableClaude = ghObj?.optBoolean("enableClaude", true) ?: true,
                lastToolCount = ghObj?.optInt("lastToolCount", 0) ?: 0,
                hasToken = hasToken,
            )
            val customArr = json.optJSONArray("custom")
            val custom = buildList<ForgeCustomMcpServer> {
                if (customArr != null) {
                    for (i in 0 until customArr.length()) {
                        val item = customArr.optJSONObject(i) ?: continue
                        val name = item.optString("name").trim()
                        val url = item.optString("url").trim()
                        if (name.isEmpty() || url.isEmpty()) continue
                        add(
                            ForgeCustomMcpServer(
                                name = name,
                                url = url,
                                bearerToken = item.optString("bearerToken"),
                                enabled = item.optBoolean("enabled", true),
                                enableAgy = item.optBoolean("enableAgy", true),
                                enableClaude = item.optBoolean("enableClaude", true),
                            ),
                        )
                    }
                }
            }
            ForgePluginsSnapshot(github = github, customServers = custom)
        }.getOrElse {
            ForgePluginsSnapshot(github = ForgeGitHubPluginConfig(hasToken = hasToken))
        }
    }

    private fun persistLocked(
        context: Context,
        github: ForgeGitHubPluginConfig,
        custom: List<ForgeCustomMcpServer>,
    ) {
        val vault = ApiKeyVault(context)
        val ghJson = JSONObject()
            .put("enabled", github.enabled)
            .put("readonly", github.readonly)
            .put("toolsets", JSONArray(github.toolsets.toList()))
            .put("login", github.login.orEmpty())
            .put("enableAgy", github.enableAgy)
            .put("enableClaude", github.enableClaude)
            .put("lastToolCount", github.lastToolCount)

        val customJson = JSONArray().apply {
            custom.forEach { s ->
                put(
                    JSONObject()
                        .put("name", s.name)
                        .put("url", s.url)
                        .put("bearerToken", s.bearerToken)
                        .put("enabled", s.enabled)
                        .put("enableAgy", s.enableAgy)
                        .put("enableClaude", s.enableClaude),
                )
            }
        }
        val payload = JSONObject()
            .put("github", ghJson)
            .put("custom", customJson)
            .toString()
        val encoded = Base64.getEncoder().encodeToString(payload.toByteArray(Charsets.UTF_8))
        vault.put(VAULT_META_B64, encoded)
    }

    private fun syncToRuntimesLocked(
        context: Context,
        github: ForgeGitHubPluginConfig,
        custom: List<ForgeCustomMcpServer>,
    ): Pair<Boolean, Boolean> {
        val rootfs = File(context.filesDir, "runtime/ubuntu")
        if (!rootfs.isDirectory) return false to false

        val token = runCatching { ApiKeyVault(context).get(VAULT_GITHUB_PAT)?.trim() }.getOrNull().orEmpty()
        val pruneKeys = buildSet<String> {
            add(GITHUB_MCP_SERVER_ID)
            custom.forEach { add(it.name) }
        }

        // Antigravity CLI global MCP config (write to both modern & legacy paths so 1.5.20+ picks it up)
        val agyServers = linkedMapOf<String, JSONObject>()
        if (github.enabled && github.enableAgy && token.isNotEmpty()) {
            agyServers[GITHUB_MCP_SERVER_ID] = buildGitHubMcpEntry(
                token = token,
                readonly = github.readonly,
                toolsets = github.toolsets,
                forAntigravity = true,
            )
        }
        custom.filter { it.enabled && it.enableAgy }.forEach { s ->
            val obj = JSONObject().put("serverUrl", s.url)
            if (s.bearerToken.isNotBlank()) {
                obj.put("headers", JSONObject().put("Authorization", "Bearer ${s.bearerToken.trim()}"))
            }
            agyServers[s.name] = obj
        }
        val agyOk = writeSecureJson(
            File(rootfs, "root/.gemini/config/mcp_config.json"),
            agyServers,
            pruneKeys,
        ) && writeSecureJson(
            File(rootfs, "root/.gemini/antigravity-cli/mcp_config.json"),
            agyServers,
            pruneKeys,
        )

        // Claude Code user-scoped MCP config (~/.claude.json top-level mcpServers)
        val claudeServers = linkedMapOf<String, JSONObject>()
        if (github.enabled && github.enableClaude && token.isNotEmpty()) {
            claudeServers[GITHUB_MCP_SERVER_ID] = buildGitHubMcpEntry(
                token = token,
                readonly = github.readonly,
                toolsets = github.toolsets,
                forAntigravity = false,
            )
        }
        custom.filter { it.enabled && it.enableClaude }.forEach { s ->
            val obj = JSONObject().put("type", "http").put("url", s.url)
            if (s.bearerToken.isNotBlank()) {
                obj.put("headers", JSONObject().put("Authorization", "Bearer ${s.bearerToken.trim()}"))
            }
            claudeServers[s.name] = obj
        }
        val claudeOk = writeSecureJson(
            File(rootfs, "root/.claude.json"),
            claudeServers,
            pruneKeys,
        )

        return agyOk to claudeOk
    }

    private fun writeSecureJson(
        target: File,
        managedServers: Map<String, JSONObject>,
        pruneKeys: Set<String>,
    ): Boolean = runCatching {
        val existing = if (target.isFile) target.readText(Charsets.UTF_8) else ""
        val merged = mergeMcpConfigJson(existing, managedServers, pruneKeys)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, ".${target.name}.tmp")
        tmp.writeText(merged, Charsets.UTF_8)
        runCatching { Os.chmod(tmp.absolutePath, 0b110000000) } // 0600
        if (!tmp.renameTo(target)) {
            target.writeText(merged, Charsets.UTF_8)
            tmp.delete()
        }
        runCatching { Os.chmod(target.absolutePath, 0b110000000) }
        true
    }.getOrDefault(false)
}
