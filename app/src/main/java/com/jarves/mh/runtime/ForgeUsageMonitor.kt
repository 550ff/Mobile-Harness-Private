package com.jarves.mh.runtime

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

internal enum class AgyQuotaHealth { UNKNOWN, ACTIVE, LOW, EXHAUSTED, SIGNED_OUT }

internal data class AgyQuotaBucket(
    val id: String,
    val label: String,
    val windowLabel: String,
    val remainingPercent: Int,
    val resetAtIso: String? = null,
    val resetInLabel: String? = null,
)

internal data class AgyLiveUsageReport(
    val health: AgyQuotaHealth = AgyQuotaHealth.UNKNOWN,
    val accountEmail: String? = null,
    val planLabel: String? = null,
    val quotaSummary: String? = null,
    val modelsAvailable: Int = 0,
    val checkedAtMillis: Long = 0L,
    val diagnostic: String? = null,
    val buckets: List<AgyQuotaBucket> = emptyList(),
    val source: String = "",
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
 * Inspects live account quota/usage buckets and reset windows for Antigravity CLI
 * (`agy usage --json`, with fallback to `agy -p "/usage" --output-format json`)
 * and telemetry for the embedded FreeLLMAPI local gateway.
 *
 * Model lists from `agy models` are never presented as quota data.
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

    internal fun formatResetCountdown(resetIso: String?, nowMillis: Long = System.currentTimeMillis()): String? {
        if (resetIso.isNullOrBlank()) return null
        val trimmed = resetIso.trim()
        val target = runCatching { Instant.parse(trimmed) }.getOrNull() ?: return null
        val diff = Duration.between(Instant.ofEpochMilli(nowMillis), target)
        if (diff.isNegative || diff.isZero) return "now"
        val totalMinutes = diff.toMinutes()
        val days = totalMinutes / (60L * 24L)
        val hours = (totalMinutes % (60L * 24L)) / 60L
        val minutes = totalMinutes % 60L
        return when {
            days > 0L -> if (hours > 0L) "${days}d ${hours}h" else "${days}d"
            hours > 0L -> if (minutes > 0L) "${hours}h ${minutes}m" else "${hours}h"
            else -> "${minutes.coerceAtLeast(1L)}m"
        }
    }

    /**
     * Parses structured quota output from `agy usage --json` or
     * `agy -p "/usage" --output-format json`. Returns null if no real quota
     * buckets or percentage lines exist (never fakes quota from model lists).
     */
    internal fun parseAgyUsageJson(
        rawOutput: String,
        fallbackEmail: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): AgyLiveUsageReport? {
        val clean = sanitizeAnsi(rawOutput).trim()
        if (clean.isEmpty()) return null

        val email = extractEmail(clean) ?: fallbackEmail
        val signIn = antigravitySignInCheck(clean, exitCode = if (isQuotaOrCreditFailure(clean)) 1 else 0)
        if (signIn == AntigravitySignInCheck.SIGNED_OUT) {
            return AgyLiveUsageReport(
                health = AgyQuotaHealth.SIGNED_OUT,
                accountEmail = email,
                checkedAtMillis = nowMillis,
                diagnostic = "Sign in with Google to view live quota",
                source = "agy-usage",
            )
        }

        val jsonCandidates = extractJsonObjects(clean)
        for (obj in jsonCandidates) {
            val unwrapped = unwrapQuotaRoot(obj)
            val buckets = extractBuckets(unwrapped, nowMillis)
            val plan = listOf("plan", "tier", "plan_name", "subscription", "license")
                .firstNotNullOfOrNull { key -> unwrapped.optString(key).takeIf(String::isNotBlank) }
                ?: listOf("plan", "tier", "plan_name", "subscription")
                    .firstNotNullOfOrNull { key -> obj.optString(key).takeIf(String::isNotBlank) }
            val jsonEmail = extractEmail(unwrapped.toString()) ?: email

            if (buckets.isNotEmpty()) {
                val minRemaining = buckets.minOf { it.remainingPercent }
                val health = when {
                    minRemaining <= 0 -> AgyQuotaHealth.EXHAUSTED
                    minRemaining <= 15 -> AgyQuotaHealth.LOW
                    else -> AgyQuotaHealth.ACTIVE
                }
                val lowest = buckets.minByOrNull { it.remainingPercent }
                val summary = lowest?.let { b ->
                    buildString {
                        append("${b.label} ${b.windowLabel}: ${b.remainingPercent}% left")
                        b.resetInLabel?.let { append(" · resets $it") }
                    }
                }
                return AgyLiveUsageReport(
                    health = health,
                    accountEmail = jsonEmail,
                    planLabel = plan?.take(64),
                    quotaSummary = summary,
                    checkedAtMillis = nowMillis,
                    buckets = buckets,
                    source = "agy-usage-json",
                )
            }

            // Handle `agy -p "/usage" --output-format json` where `response` contains formatted text.
            val embeddedText = listOf("response", "text", "output", "message")
                .firstNotNullOfOrNull { key -> unwrapped.optString(key).takeIf(String::isNotBlank) }
            if (embeddedText != null) {
                val fromText = parsePlainTextQuota(embeddedText, jsonEmail, plan, nowMillis)
                if (fromText != null) return fromText.copy(source = "agy-slash-usage")
            }
        }

        // Plain-text fallback for non-JSON `/usage` responses containing real percentages.
        return parsePlainTextQuota(clean, email, null, nowMillis)
    }

    internal fun parseAgyStatusOutput(
        rawOutput: String,
        exitCode: Int,
        fallbackEmail: String? = null,
    ): AgyLiveUsageReport {
        val clean = sanitizeAnsi(rawOutput)
        val lines = clean.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val email = extractEmail(clean) ?: fallbackEmail

        val plan = lines.firstOrNull { line ->
            val l = line.lowercase(Locale.US)
            "google ai" in l || "pro" in l || "ultra" in l || "tier" in l || "plan" in l || "license" in l
        }?.take(64)

        val quotaLine = lines.firstOrNull { line ->
            val l = line.lowercase(Locale.US)
            "%" in line || "remaining" in l || "reset" in l || "credit" in l || "quota" in l || "limit" in l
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
        val parsedBuckets = parsePlainTextBuckets(clean, System.currentTimeMillis())
        return AgyLiveUsageReport(
            health = health,
            accountEmail = email,
            planLabel = plan,
            quotaSummary = quotaLine,
            modelsAvailable = models.size,
            checkedAtMillis = System.currentTimeMillis(),
            diagnostic = if (exitCode != 0) lines.lastOrNull()?.take(140) else null,
            buckets = parsedBuckets,
            source = if (parsedBuckets.isNotEmpty()) "text" else "status",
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
                diagnostic = "Antigravity CLI not installed",
                checkedAtMillis = System.currentTimeMillis(),
            )
        }
        val runtime = installer.installedRuntime()
        val workspace = File(context.filesDir, "workspaces/antigravity-usage").apply { mkdirs() }
        val log = File(context.cacheDir, "agy-usage-${System.nanoTime()}.log")
        try {
            // 1. Prefer zero-token `agy usage --json` (CLI v1.5.22+).
            // 2. Fall back to `agy -p "/usage" --output-format json --print-timeout 20s` (CLI v1.5.20+).
            // 3. Never dump `agy models` output as quota.
            val script = """
                export AGY_CLI_DISABLE_AUTO_UPDATE=true
                AGY="${RuntimeInstaller.AGY_GUEST_PATH}"
                OUT=${'$'}("${'$'}AGY" usage --json 2>&1)
                CODE=${'$'}?
                if [ "${'$'}CODE" -eq 0 ] && printf '%s' "${'$'}OUT" | grep -qiE 'remaining|fraction|percent|bucket|quota|reset|limit'; then
                    printf '%s\n' "${'$'}OUT"
                    exit 0
                fi
                OUT2=${'$'}("${'$'}AGY" -p "/usage" --output-format json --print-timeout 20s 2>&1)
                CODE2=${'$'}?
                if [ -n "${'$'}OUT2" ]; then
                    printf '%s\n' "${'$'}OUT2"
                    exit "${'$'}CODE2"
                fi
                printf '%s\n' "${'$'}OUT"
                exit "${'$'}CODE"
            """.trimIndent()
            val process = installer.process(
                runtime.proot,
                runtime.rootfs,
                workspace,
                mapOf("AGY_CLI_DISABLE_AUTO_UPDATE" to "true"),
                listOf("/usr/bin/env", "bash", "-lc", script),
                guestWorkspacePath = "/workspace/antigravity-usage",
                emulateHardLinks = false,
                outputFile = log,
            )
            try {
                runCatching { process.outputStream.close() }
                val done = withTimeoutOrNull(30_000L) {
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
                val structured = parseAgyUsageJson(text, fallbackEmail)
                if (structured != null) {
                    return@withContext structured
                }
                val signIn = antigravitySignInCheck(text, exit)
                val now = System.currentTimeMillis()
                when {
                    signIn == AntigravitySignInCheck.SIGNED_OUT -> AgyLiveUsageReport(
                        health = AgyQuotaHealth.SIGNED_OUT,
                        accountEmail = fallbackEmail,
                        diagnostic = "Sign in with Google",
                        checkedAtMillis = now,
                    )
                    isQuotaOrCreditFailure(text) -> AgyLiveUsageReport(
                        health = AgyQuotaHealth.EXHAUSTED,
                        accountEmail = fallbackEmail,
                        quotaSummary = sanitizeAnsi(text).lineSequence().map(String::trim).firstOrNull { it.isNotEmpty() }?.take(96),
                        checkedAtMillis = now,
                    )
                    else -> AgyLiveUsageReport(
                        health = AgyQuotaHealth.UNKNOWN,
                        accountEmail = fallbackEmail,
                        diagnostic = "No live quota returned by CLI",
                        checkedAtMillis = now,
                    )
                }
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        } catch (error: Throwable) {
            AgyLiveUsageReport(
                health = AgyQuotaHealth.UNKNOWN,
                accountEmail = fallbackEmail,
                diagnostic = error.message?.take(120) ?: "Quota check failed",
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

    private fun extractEmail(text: String): String? =
        Regex("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", RegexOption.IGNORE_CASE)
            .findAll(text)
            .map { it.value }
            .firstOrNull { !it.endsWith(".apps.googleusercontent.com", ignoreCase = true) }

    private fun extractJsonObjects(text: String): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        runCatching { JSONObject(text) }.getOrNull()?.let { out += it }
        text.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                runCatching { JSONObject(trimmed) }.getOrNull()?.let { out += it }
            }
        }
        if (out.isEmpty()) {
            val first = text.indexOf('{')
            val last = text.lastIndexOf('}')
            if (first >= 0 && last > first) {
                runCatching { JSONObject(text.substring(first, last + 1)) }.getOrNull()?.let { out += it }
            }
        }
        return out
    }

    private fun unwrapQuotaRoot(root: JSONObject): JSONObject {
        root.optJSONObject("result")?.let { return it }
        root.optJSONObject("data")?.let { return it }
        root.optJSONObject("usage")?.let { return it }
        return root
    }

    private fun extractBuckets(root: JSONObject, nowMillis: Long): List<AgyQuotaBucket> {
        val arrays = listOf("buckets", "quotas", "limits", "windows", "models", "groups")
            .mapNotNull { key -> root.optJSONArray(key) }
        val result = mutableListOf<AgyQuotaBucket>()
        arrays.forEach { arr ->
            parseBucketArray(arr, nowMillis, result)
        }
        if (result.isEmpty()) {
            // Handle object-map format, e.g. {"gemini": {"5h": {...}, "weekly": {...}}}
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val child = root.optJSONObject(k) ?: continue
                parseBucketObject(k, child, nowMillis)?.let { result += it }
                val nestedKeys = child.keys()
                while (nestedKeys.hasNext()) {
                    val nk = nestedKeys.next()
                    val grand = child.optJSONObject(nk) ?: continue
                    parseBucketObject("$k $nk", grand, nowMillis)?.let { result += it }
                }
            }
        }
        return result.distinctBy { "${it.label}|${it.windowLabel}" }.take(8)
    }

    private fun parseBucketArray(arr: JSONArray, nowMillis: Long, out: MutableList<AgyQuotaBucket>) {
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawName = listOf("label", "name", "display_name", "displayName", "group", "model_group", "model", "id")
                .firstNotNullOfOrNull { key -> item.optString(key).takeIf(String::isNotBlank) }
                ?: "Quota ${i + 1}"
            parseBucketObject(rawName, item, nowMillis)?.let { out += it }
        }
    }

    private fun parseBucketObject(rawName: String, item: JSONObject, nowMillis: Long): AgyQuotaBucket? {
        val remainingFraction = when {
            item.has("remaining_fraction") -> item.optDouble("remaining_fraction", Double.NaN)
            item.has("remainingFraction") -> item.optDouble("remainingFraction", Double.NaN)
            else -> Double.NaN
        }
        val remainingPercentRaw = when {
            item.has("remaining_percent") -> item.optDouble("remaining_percent", Double.NaN)
            item.has("remainingPercent") -> item.optDouble("remainingPercent", Double.NaN)
            item.has("remaining_pct") -> item.optDouble("remaining_pct", Double.NaN)
            item.has("percent_remaining") -> item.optDouble("percent_remaining", Double.NaN)
            else -> Double.NaN
        }
        val usedFraction = when {
            item.has("used_fraction") -> item.optDouble("used_fraction", Double.NaN)
            item.has("usedFraction") -> item.optDouble("usedFraction", Double.NaN)
            else -> Double.NaN
        }
        val usedPercent = when {
            item.has("used_percent") -> item.optDouble("used_percent", Double.NaN)
            item.has("usedPercent") -> item.optDouble("usedPercent", Double.NaN)
            else -> Double.NaN
        }

        val pct = when {
            !remainingPercentRaw.isNaN() -> remainingPercentRaw.toInt()
            !remainingFraction.isNaN() -> (remainingFraction * 100.0).toInt()
            !usedPercent.isNaN() -> (100.0 - usedPercent).toInt()
            !usedFraction.isNaN() -> ((1.0 - usedFraction) * 100.0).toInt()
            else -> return null
        }.coerceIn(0, 100)

        val resetIso = listOf("reset_time", "resetTime", "resets_at", "resetsAt", "reset_at", "resetAt")
            .firstNotNullOfOrNull { key -> item.optString(key).takeIf(String::isNotBlank) }
        val explicitWindow = listOf("window", "period", "bucket_type", "bucketType")
            .firstNotNullOfOrNull { key -> item.optString(key).takeIf(String::isNotBlank) }

        val (cleanLabel, derivedWindow) = formatBucketNameAndWindow(rawName, explicitWindow)
        val resetCountdown = formatResetCountdown(resetIso, nowMillis)
            ?: listOf("reset_in", "resetIn")
                .firstNotNullOfOrNull { key -> item.optString(key).takeIf(String::isNotBlank) }

        return AgyQuotaBucket(
            id = "${cleanLabel.lowercase(Locale.US)}-${derivedWindow.lowercase(Locale.US)}",
            label = cleanLabel,
            windowLabel = derivedWindow,
            remainingPercent = pct,
            resetAtIso = resetIso,
            resetInLabel = resetCountdown,
        )
    }

    private fun formatBucketNameAndWindow(rawName: String, explicitWindow: String?): Pair<String, String> {
        val lower = rawName.lowercase(Locale.US)
        val label = when {
            "gemini" in lower && "pro" in lower -> "Gemini Pro"
            "gemini" in lower && "flash" in lower -> "Gemini Flash"
            "gemini" in lower -> "Gemini"
            "claude" in lower && "gpt" in lower -> "Claude / GPT"
            "claude" in lower -> "Claude"
            "gpt" in lower -> "GPT"
            else -> rawName
                .replace(Regex("(?i)\\b(5h|5-hour|five hour|weekly|week|daily|day|7d)\\b"), "")
                .replace(Regex("[_\\-]+"), " ")
                .trim()
                .ifBlank { rawName }
                .replaceFirstChar { it.uppercase(Locale.US) }
                .take(24)
        }
        val winSrc = (explicitWindow ?: rawName).lowercase(Locale.US)
        val window = when {
            "5h" in winSrc || "5-hour" in winSrc || "five" in winSrc || "hour" in winSrc -> "5h"
            "week" in winSrc || "7d" in winSrc -> "Weekly"
            "day" in winSrc || "24h" in winSrc || "daily" in winSrc -> "Daily"
            "month" in winSrc || "30d" in winSrc -> "Monthly"
            !explicitWindow.isNullOrBlank() -> explicitWindow.replaceFirstChar { it.uppercase(Locale.US) }.take(12)
            else -> "Limit"
        }
        return label to window
    }

    private fun parsePlainTextQuota(
        text: String,
        email: String?,
        planHint: String?,
        nowMillis: Long,
    ): AgyLiveUsageReport? {
        val buckets = parsePlainTextBuckets(text, nowMillis)
        if (buckets.isEmpty()) return null
        val plan = planHint ?: text.lineSequence().map(String::trim).firstOrNull { line ->
            val l = line.lowercase(Locale.US)
            "google ai" in l || "pro" in l || "ultra" in l || "free tier" in l
        }?.take(64)
        val minRemaining = buckets.minOf { it.remainingPercent }
        val health = when {
            minRemaining <= 0 -> AgyQuotaHealth.EXHAUSTED
            minRemaining <= 15 -> AgyQuotaHealth.LOW
            else -> AgyQuotaHealth.ACTIVE
        }
        val lowest = buckets.minByOrNull { it.remainingPercent }
        return AgyLiveUsageReport(
            health = health,
            accountEmail = email,
            planLabel = plan,
            quotaSummary = lowest?.let { "${it.label} ${it.windowLabel}: ${it.remainingPercent}% left" },
            checkedAtMillis = nowMillis,
            buckets = buckets,
            source = "text-usage",
        )
    }

    private fun parsePlainTextBuckets(text: String, nowMillis: Long): List<AgyQuotaBucket> {
        val pctRegex = Regex("(\\d{1,3})\\s*%")
        val resetInRegex = Regex("(?i)resets?\\s+(?:in\\s+)?([0-9]+d(?:\\s*[0-9]+h)?|[0-9]+h(?:\\s*[0-9]+m)?|[0-9]+m)")
        val isoRegex = Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?Z")
        val list = mutableListOf<AgyQuotaBucket>()
        text.lineSequence().map(String::trim).filter(String::isNotEmpty).forEach { line ->
            val pctMatch = pctRegex.find(line) ?: return@forEach
            val lower = line.lowercase(Locale.US)
            val rawNum = pctMatch.groupValues[1].toIntOrNull() ?: return@forEach
            if (rawNum !in 0..100) return@forEach
            val remaining = if ("used" in lower && "remaining" !in lower && "left" !in lower) {
                (100 - rawNum).coerceIn(0, 100)
            } else {
                rawNum
            }
            val labelHint = line.substringBefore(':').substringBefore(pctMatch.value).trim()
                .ifBlank { "Quota" }
            val (label, window) = formatBucketNameAndWindow(labelHint, null)
            val iso = isoRegex.find(line)?.value
            val countdown = formatResetCountdown(iso, nowMillis)
                ?: resetInRegex.find(line)?.groupValues?.get(1)?.trim()
            list += AgyQuotaBucket(
                id = "${label.lowercase(Locale.US)}-${window.lowercase(Locale.US)}-${list.size}",
                label = label,
                windowLabel = window,
                remainingPercent = remaining,
                resetAtIso = iso,
                resetInLabel = countdown,
            )
        }
        return list.distinctBy { "${it.label}|${it.windowLabel}" }.take(8)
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
