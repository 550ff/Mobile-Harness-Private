package com.jarves.mh.runtime

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal enum class AgyQuotaHealth { UNKNOWN, ACTIVE, LOW, EXHAUSTED, SIGNED_OUT }

internal data class AgyLiveUsageReport(
    val health: AgyQuotaHealth = AgyQuotaHealth.UNKNOWN,
    val accountEmail: String? = null,
    val planLabel: String? = null,
    val quotaSummary: String? = null,
    val modelsAvailable: Int = 0,
    val checkedAtMillis: Long = 0L,
    val diagnostic: String? = null,
)

internal data class FreeLlmLiveUsageReport(
    val online: Boolean = false,
    val latencyMs: Long = 0L,
    val modelCount: Int = 0,
    val models: List<String> = emptyList(),
    val configuredProviderKeys: Int = 0,
    val requests24h: Int = 0,
    val syncedToAgent: Boolean = false,
    val checkedAtMillis: Long = 0L,
)

/**
 * Inspects real live account status, quota health, and token telemetry for both
 * Antigravity Google Account and the embedded FreeLLMAPI local gateway.
 */
internal object ForgeUsageMonitor {
    internal fun isQuotaOrCreditFailure(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val lower = text.lowercase(Locale.US)
        return "out of credits" in lower ||
            "no credits" in lower ||
            "quota exceeded" in lower ||
            "quota exhausted" in lower ||
            "quota limit" in lower ||
            "insufficient quota" in lower ||
            "exceeded your current quota" in lower ||
            "rate limit" in lower ||
            "resource_exhausted" in lower ||
            "http 429" in lower ||
            "status 429" in lower ||
            "error 429" in lower ||
            "credit limit" in lower ||
            "usage limit" in lower
    }

    internal fun formatTokenCount(tokens: Long): String {
        val v = tokens.coerceAtLeast(0L)
        return when {
            v >= 1_000_000L -> String.format(Locale.US, "%.1fM", v / 1_000_000.0)
            v >= 1_000L -> String.format(Locale.US, "%.1fk", v / 1_000.0)
            else -> v.toString()
        }
    }

    internal fun parseAgyStatusOutput(
        rawOutput: String,
        exitCode: Int,
        fallbackEmail: String? = null,
    ): AgyLiveUsageReport {
        val clean = sanitizeAnsi(rawOutput)
        val lines = clean.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val email = Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE)
            .find(clean)?.value
            ?.takeUnless { it.endsWith(".apps.googleusercontent.com", ignoreCase = true) }
            ?: fallbackEmail

        val plan = lines.firstOrNull { line ->
            val l = line.lowercase(Locale.US)
            "google ai" in l || "pro" in l || "ultra" in l || "tier" in l || "plan" in l || "license" in l
        }?.take(64)

        val quotaLine = lines.firstOrNull { line ->
            val l = line.lowercase(Locale.US)
            "%" in line || "remaining" in l || "quota" in l || "credit" in l || "reset" in l || "limit" in l
        }?.take(96)

        val signIn = antigravitySignInCheck(clean, exitCode)
        val health = when {
            signIn == AntigravitySignInCheck.SIGNED_OUT -> AgyQuotaHealth.SIGNED_OUT
            isQuotaOrCreditFailure(clean) -> AgyQuotaHealth.EXHAUSTED
            quotaLine != null && Regex("\\b([0-9]|1[0-5])%").containsMatchIn(quotaLine) -> AgyQuotaHealth.LOW
            exitCode == 0 -> AgyQuotaHealth.ACTIVE
            else -> AgyQuotaHealth.UNKNOWN
        }
        val models = ForgeRuntimeManager.parseAgyModelIds(clean)
        return AgyLiveUsageReport(
            health = health,
            accountEmail = email,
            planLabel = plan,
            quotaSummary = quotaLine,
            modelsAvailable = models.size,
            checkedAtMillis = System.currentTimeMillis(),
            diagnostic = if (exitCode != 0) lines.lastOrNull()?.take(140) else null,
        )
    }

    suspend fun probeAntigravityQuota(
        context: Context,
        fallbackEmail: String? = null,
    ): AgyLiveUsageReport = withContext(Dispatchers.IO) {
        val installer = RuntimeInstaller(context)
        if (!installer.isInstalled() || !installer.isAgentInstalled(com.jarves.mh.model.AgentKind.ANTIGRAVITY)) {
            return@withContext AgyLiveUsageReport(
                health = AgyQuotaHealth.SIGNED_OUT,
                accountEmail = fallbackEmail,
                diagnostic = "Antigravity CLI not installed yet",
                checkedAtMillis = System.currentTimeMillis(),
            )
        }
        val runtime = installer.installedRuntime()
        val workspace = File(context.filesDir, "workspaces/antigravity-status").apply { mkdirs() }
        val log = File(context.cacheDir, "agy-usage-${System.nanoTime()}.log")
        try {
            val script = """
                export AGY_CLI_DISABLE_AUTO_UPDATE=true
                OUT=${'$'}(${RuntimeInstaller.AGY_GUEST_PATH} status 2>&1)
                CODE=${'$'}?
                if [ "${'$'}CODE" -eq 0 ] && [ -n "${'$'}OUT" ]; then
                    printf '%s\n' "${'$'}OUT"
                fi
                ${RuntimeInstaller.AGY_GUEST_PATH} models 2>&1
            """.trimIndent()
            val process = installer.process(
                runtime.proot,
                runtime.rootfs,
                workspace,
                mapOf("AGY_CLI_DISABLE_AUTO_UPDATE" to "true"),
                listOf("/usr/bin/env", "bash", "-lc", script),
                guestWorkspacePath = "/workspace/antigravity-status",
                emulateHardLinks = false,
                outputFile = log,
            )
            try {
                runCatching { process.outputStream.close() }
                val done = withTimeoutOrNull(25_000L) {
                    while (process.isAlive) delay(80)
                    true
                } ?: false
                if (!done) {
                    process.destroyForcibly()
                    return@withContext AgyLiveUsageReport(
                        health = AgyQuotaHealth.UNKNOWN,
                        accountEmail = fallbackEmail,
                        diagnostic = "Quota check timed out",
                        checkedAtMillis = System.currentTimeMillis(),
                    )
                }
                val exit = process.waitFor()
                val text = runCatching { log.readText(Charsets.UTF_8) }.getOrDefault("")
                parseAgyStatusOutput(text, exit, fallbackEmail)
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        } catch (error: Throwable) {
            AgyLiveUsageReport(
                health = AgyQuotaHealth.UNKNOWN,
                accountEmail = fallbackEmail,
                diagnostic = error.message?.take(140) ?: "Could not inspect Antigravity status",
                checkedAtMillis = System.currentTimeMillis(),
            )
        } finally {
            log.delete()
        }
    }

    suspend fun probeFreeLlmUsage(context: Context): FreeLlmLiveUsageReport = withContext(Dispatchers.IO) {
        val key = FreeLlmApiController.readUnifiedApiKey(context)
        val probe = ForgeWorkspaceIntel.probeFreeLlmApi(key)
        val synced = FreeLlmApiController.isAutoConnected(context)
        val (keysCount, req24h) = inspectFreeLlmDatabase(context)
        FreeLlmLiveUsageReport(
            online = probe.reachable,
            latencyMs = probe.latencyMs,
            modelCount = probe.models.size,
            models = probe.models,
            configuredProviderKeys = keysCount,
            requests24h = req24h,
            syncedToAgent = synced,
            checkedAtMillis = System.currentTimeMillis(),
        )
    }

    private fun inspectFreeLlmDatabase(context: Context): Pair<Int, Int> {
        val dbFile = File(context.filesDir, FreeLlmApiRuntimeConfig.DB_RELATIVE_PATH)
        if (!dbFile.isFile || dbFile.length() <= 0L) return 0 to 0
        return runCatching {
            SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val tables = mutableSetOf<String>()
                db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                    while (c.moveToNext()) tables += c.getString(0).lowercase(Locale.US)
                }
                val keysCount = when {
                    "api_keys" in tables -> queryCount(db, "SELECT COUNT(*) FROM api_keys WHERE enabled = 1")
                        .takeIf { it >= 0 } ?: queryCount(db, "SELECT COUNT(*) FROM api_keys")
                    "provider_keys" in tables -> queryCount(db, "SELECT COUNT(*) FROM provider_keys")
                    "keys" in tables -> queryCount(db, "SELECT COUNT(*) FROM keys")
                    else -> 0
                }.coerceAtLeast(0)

                val reqCount = when {
                    "request_analytics" in tables -> queryCount(db, "SELECT COUNT(*) FROM request_analytics")
                    "request_logs" in tables -> queryCount(db, "SELECT COUNT(*) FROM request_logs")
                    else -> 0
                }.coerceAtLeast(0)
                keysCount to reqCount
            }
        }.getOrDefault(0 to 0)
    }

    private fun queryCount(db: SQLiteDatabase, sql: String): Int = runCatching {
        db.rawQuery(sql, null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }.getOrDefault(-1)

    private fun sanitizeAnsi(text: String): String =
        text.replace(Regex("\\u001B\\[[0-9;?]*[ -/]*[@-~]"), "")
            .replace("\r", "")
}
