package com.jarves.mh.runtime

import android.os.StatFs
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal data class WorkspaceIntel(
    val projectId: String,
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
    val stackLabel: String = "EMPTY",
    val gitBranch: String? = null,
    val truncated: Boolean = false,
)

internal data class GatewayProbeResult(
    val reachable: Boolean,
    val pingCode: Int = 0,
    val latencyMs: Long = 0L,
    val models: List<String> = emptyList(),
    val modelsStatusCode: Int = 0,
    val errorDetail: String? = null,
)

internal data class PromptMacro(
    val id: String,
    val title: String,
    val subtitle: String,
    val tag: String,
    val prompt: String,
)

internal data class SystemReadiness(
    val coreInstalled: Boolean = false,
    val agyBinaryPresent: Boolean = false,
    val claudeBinaryPresent: Boolean = false,
    val dshBinaryPresent: Boolean = false,
    val freeLlmInstalled: Boolean = false,
    val freeStorageBytes: Long = 0L,
)

/**
 * Lightweight, zero-subprocess workspace, readiness, and gateway intelligence helpers
 * tailored for fast, low-memory operation on Android.
 */
internal object ForgeWorkspaceIntel {
    private const val MAX_SCAN_FILES = 2_000
    private const val MAX_SCAN_DEPTH = 6
    private const val PING_CONNECT_TIMEOUT_MS = 2_500
    private const val PING_READ_TIMEOUT_MS = 3_000
    private const val MODELS_READ_TIMEOUT_MS = 5_000

    private val IGNORED_DIRS = setOf(
        ".git",
        "node_modules",
        "build",
        ".gradle",
        ".idea",
        ".next",
        "dist",
        "__pycache__",
        ".venv",
        "venv",
        "target",
    )

    private val ALLOWED_LOGS = setOf("server.log", "install.log")

    val codingMacros: List<PromptMacro> = listOf(
        PromptMacro(
            id = "audit_fix",
            title = "Audit & Fix",
            subtitle = "Find bugs, dead code, and broken flows",
            tag = "AUDIT",
            prompt = "Audit this project thoroughly. List the highest-impact bugs, broken wiring, security issues, and unused files/code. Then apply minimal, clean fixes for each critical issue and verify the build or tests pass.",
        ),
        PromptMacro(
            id = "refactor_clean",
            title = "Refactor Clean",
            subtitle = "Simplify structure and cut duplication",
            tag = "CLEAN",
            prompt = "Refactor the core modules in this repository to eliminate dead code, duplication, and bloated functions while preserving behavior. Keep changes cohesive and confirm nothing regresses.",
        ),
        PromptMacro(
            id = "write_tests",
            title = "Write Tests",
            subtitle = "Add focused unit coverage for edge cases",
            tag = "TESTS",
            prompt = "Inspect the main business logic and recent changes, then add concise unit tests covering normal paths, boundary values, and failure handling. Run the test suite and fix any failures.",
        ),
        PromptMacro(
            id = "debug_crash",
            title = "Debug Crash",
            subtitle = "Root-cause errors from logs or stacktrace",
            tag = "DEBUG",
            prompt = "Trace the root cause of the latest error/crash in this workspace (check logs, exit codes, and recent diffs). Explain the exact failure briefly, patch the cause cleanly, and verify.",
        ),
        PromptMacro(
            id = "android_fix",
            title = "Android Build",
            subtitle = "Fix Gradle, Kotlin, Compose, or Manifest",
            tag = "APK",
            prompt = "Diagnose why this Android Gradle project fails to compile, lint, or package. Fix dependency, Kotlin/Compose API, resource, or manifest issues cleanly and run assembleDebug to verify.",
        ),
        PromptMacro(
            id = "git_hygiene",
            title = "Git Clean",
            subtitle = "Review status, diff, and craft clean commit",
            tag = "GIT",
            prompt = "Run git status and git diff --stat. Check for stray files, leaked secrets, or unintended edits. Summarize what changed and suggest a concise conventional commit message.",
        ),
    )

    fun isValidLogName(logName: String): Boolean = logName in ALLOWED_LOGS

    fun readGatewayLogTail(filesDir: File, logName: String, maxBytes: Int = 8_192): String {
        if (!isValidLogName(logName)) return ""
        val logFile = File(filesDir, "freellmapi/$logName")
        if (!logFile.isFile || logFile.length() <= 0L) return ""
        val raw = runCatching {
            val count = minOf(logFile.length(), maxBytes.toLong()).toInt()
            RandomAccessFile(logFile, "r").use { file ->
                file.seek(logFile.length() - count)
                ByteArray(count).also(file::readFully).toString(Charsets.UTF_8)
            }
        }.getOrDefault("")
        return RuntimeDiagnostics.redact(raw).trim()
    }

    fun clearGatewayLog(filesDir: File, logName: String): Boolean {
        if (!isValidLogName(logName)) return false
        val logFile = File(filesDir, "freellmapi/$logName")
        if (!logFile.exists()) return true
        return runCatching {
            logFile.writeText("")
            true
        }.getOrDefault(false)
    }

    fun inspectReadiness(filesDir: File): SystemReadiness {
        val rootfs = File(filesDir, "runtime/ubuntu")
        val coreOk = File(rootfs, "usr/bin/bash").isFile &&
            File(rootfs, "usr/local/bin/node").isFile &&
            File(rootfs, "usr/bin/git").isFile
        val agyPresent = File(rootfs, "usr/local/bin/agy").isFile ||
            File(rootfs, "root/.local/bin/agy").isFile ||
            File(rootfs, "root/.pocket-agy-version").isFile
        val claudePresent = File(rootfs, "usr/local/bin/claude").isFile
        val dshPresent = File(rootfs, "root/.pocket-dsh-version").isFile
        val freeLlmHome = File(filesDir, "freellmapi/freellmapi")
        val freeLlmInstalled = File(freeLlmHome, "server/dist/index.js").isFile &&
            File(freeLlmHome, "client/dist/index.html").isFile
        val freeBytes = runCatching { StatFs(filesDir.absolutePath).availableBytes }.getOrDefault(0L)
        return SystemReadiness(
            coreInstalled = coreOk,
            agyBinaryPresent = agyPresent,
            claudeBinaryPresent = claudePresent,
            dshBinaryPresent = dshPresent,
            freeLlmInstalled = freeLlmInstalled,
            freeStorageBytes = freeBytes,
        )
    }

    fun resolveProjectRoot(filesDir: File, projectId: String, rootPath: String): File {
        val base = File(filesDir, "workspaces/$projectId")
        val relative = rootPath.trim().trimStart('/')
        if (relative.isEmpty()) return base
        val candidate = File(base, relative)
        return runCatching {
            val baseCanonical = base.canonicalPath + File.separator
            val candCanonical = candidate.canonicalPath
            if (candCanonical.startsWith(baseCanonical) && candidate.isDirectory) candidate else base
        }.getOrDefault(base)
    }

    fun inspectWorkspace(workspaceDir: File, projectId: String): WorkspaceIntel {
        if (!workspaceDir.isDirectory) return WorkspaceIntel(projectId = projectId)

        var fileCount = 0
        var totalBytes = 0L
        var truncated = false
        var hasAndroidManifest = false
        var hasGradle = false
        var hasPackageJson = false
        var hasPython = false
        var hasWeb = false
        var hasKotlinOrJava = false
        var hasCpp = false

        val stack = ArrayDeque<Pair<File, Int>>()
        stack.add(workspaceDir to 0)
        while (stack.isNotEmpty()) {
            val (dir, depth) = stack.removeLast()
            val children = dir.listFiles() ?: continue
            for (entry in children) {
                val name = entry.name
                if (entry.isDirectory) {
                    if (depth < MAX_SCAN_DEPTH && name !in IGNORED_DIRS) {
                        stack.add(entry to (depth + 1))
                    }
                    continue
                }
                if (!entry.isFile) continue
                fileCount++
                totalBytes += entry.length().coerceAtLeast(0L)
                val lower = name.lowercase(Locale.US)
                when {
                    lower == "androidmanifest.xml" -> hasAndroidManifest = true
                    lower == "build.gradle" || lower == "build.gradle.kts" ||
                        lower == "settings.gradle" || lower == "settings.gradle.kts" -> hasGradle = true
                    lower == "package.json" -> hasPackageJson = true
                    lower == "pyproject.toml" || lower == "requirements.txt" || lower.endsWith(".py") -> hasPython = true
                    lower == "index.html" || lower.endsWith(".tsx") || lower.endsWith(".jsx") -> hasWeb = true
                    lower.endsWith(".kt") || lower.endsWith(".java") -> hasKotlinOrJava = true
                    lower == "cmakelists.txt" || lower.endsWith(".cpp") || lower.endsWith(".c") -> hasCpp = true
                }
                if (fileCount >= MAX_SCAN_FILES) {
                    truncated = true
                    break
                }
            }
            if (truncated) break
        }

        val gitHeadFile = File(workspaceDir, ".git/HEAD")
        val gitBranch = if (gitHeadFile.isFile) {
            runCatching { parseGitHead(gitHeadFile.readText(Charsets.UTF_8)) }.getOrNull()
        } else {
            null
        }

        val stackLabel = when {
            fileCount == 0 -> "EMPTY"
            hasGradle && hasAndroidManifest -> "ANDROID"
            hasGradle || hasKotlinOrJava -> "KOTLIN/JVM"
            hasPackageJson -> if (hasWeb) "WEB/NODE" else "NODE.JS"
            hasPython -> "PYTHON"
            hasWeb -> "WEB"
            hasCpp -> "C/C++"
            else -> "FILES"
        }

        return WorkspaceIntel(
            projectId = projectId,
            fileCount = fileCount,
            totalBytes = totalBytes,
            stackLabel = stackLabel,
            gitBranch = gitBranch,
            truncated = truncated,
        )
    }

    fun parseGitHead(headContent: String): String? {
        val trimmed = headContent.trim()
        if (trimmed.isEmpty()) return null
        val refPrefix = "ref: refs/heads/"
        if (trimmed.startsWith(refPrefix)) {
            return trimmed.removePrefix(refPrefix).trim().takeIf { it.isNotEmpty() }
        }
        if (trimmed.startsWith("ref: ")) {
            return trimmed.removePrefix("ref: ").substringAfterLast('/').trim().takeIf { it.isNotEmpty() }
        }
        return if (trimmed.length >= 7 && trimmed.all { it.isLetterOrDigit() }) {
            trimmed.take(7)
        } else {
            null
        }
    }

    fun parseModelIds(jsonBody: String): List<String> {
        val trimmed = jsonBody.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array: JSONArray = runCatching {
            if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                JSONObject(trimmed).optJSONArray("data") ?: JSONArray()
            }
        }.getOrNull() ?: return emptyList()

        val result = linkedSetOf<String>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id").trim()
            if (id.isNotEmpty()) result += id
        }
        return result.toList().sorted()
    }

    fun formatBytes(bytes: Long): String {
        val value = bytes.coerceAtLeast(0L)
        return when {
            value < 1_024L -> "$value B"
            value < 1_024L * 1_024L -> String.format(Locale.US, "%.1f KB", value / 1_024.0)
            value < 1_024L * 1_024L * 1_024L -> String.format(Locale.US, "%.1f MB", value / (1_024.0 * 1_024.0))
            else -> String.format(Locale.US, "%.2f GB", value / (1_024.0 * 1_024.0 * 1_024.0))
        }
    }

    fun probeFreeLlmApi(
        apiKey: String? = null,
        baseUrl: String = FreeLlmApiRuntimeConfig.API_URL,
    ): GatewayProbeResult {
        val normalizedBase = FreeLlmApiRuntimeConfig.normalizeLoopbackUrl(baseUrl)
        val pingStart = System.nanoTime()
        val pingCode = try {
            val conn = URL(normalizedBase + FreeLlmApiRuntimeConfig.HEALTH_PATH)
                .openConnection(Proxy.NO_PROXY) as HttpURLConnection
            conn.connectTimeout = PING_CONNECT_TIMEOUT_MS
            conn.readTimeout = PING_READ_TIMEOUT_MS
            conn.useCaches = false
            conn.requestMethod = "GET"
            conn.setRequestProperty("Connection", "close")
            try {
                conn.responseCode
            } finally {
                conn.disconnect()
            }
        } catch (error: Throwable) {
            return GatewayProbeResult(
                reachable = false,
                errorDetail = RuntimeDiagnostics.safeError(error),
            )
        }
        val latencyMs = ((System.nanoTime() - pingStart) / 1_000_000L).coerceAtLeast(0L)
        if (pingCode !in 200..299) {
            return GatewayProbeResult(
                reachable = false,
                pingCode = pingCode,
                latencyMs = latencyMs,
                errorDetail = "Health check returned HTTP $pingCode",
            )
        }

        // Fetch /v1/models without anthropic-version so FreeLLMAPI returns its full OpenAI catalog.
        var modelsStatus = 0
        val models = try {
            val conn = URL(normalizedBase + FreeLlmApiRuntimeConfig.MODELS_PATH)
                .openConnection(Proxy.NO_PROXY) as HttpURLConnection
            conn.connectTimeout = PING_CONNECT_TIMEOUT_MS
            conn.readTimeout = MODELS_READ_TIMEOUT_MS
            conn.useCaches = false
            conn.requestMethod = "GET"
            conn.setRequestProperty("Connection", "close")
            apiKey?.trim()?.takeIf { it.isNotEmpty() }?.let { key ->
                conn.setRequestProperty("Authorization", "Bearer $key")
            }
            try {
                modelsStatus = conn.responseCode
                val body = (if (modelsStatus in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (modelsStatus in 200..299) parseModelIds(body) else emptyList()
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            emptyList()
        }

        return GatewayProbeResult(
            reachable = true,
            pingCode = pingCode,
            latencyMs = latencyMs,
            models = models,
            modelsStatusCode = modelsStatus,
            errorDetail = if (modelsStatus in 401..403) {
                "Gateway is online, but /v1/models rejected the key (HTTP $modelsStatus)."
            } else {
                null
            },
        )
    }
}
