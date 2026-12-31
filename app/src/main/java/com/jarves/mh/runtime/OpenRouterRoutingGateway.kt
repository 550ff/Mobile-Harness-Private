package com.jarves.mh.runtime

import android.util.Log
import com.jarves.mh.model.ProviderProfile
import com.jarves.mh.model.TokenUsageSnapshot
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject

/** Stable per-project/model key: Claude Code may make many HTTP requests inside one agent task. */
internal fun stableOpenRouterSessionId(projectId: String, model: String): String {
    val bytes = MessageDigest.getInstance("SHA-256")
        .digest("$projectId|$model".toByteArray(Charsets.UTF_8))
    val suffix = bytes.take(16).joinToString("") { "%02x".format(it) }
    return "forge-$suffix"
}

/** Adds sticky session metadata and, only when explicitly configured, a manual provider order. */
internal fun applyOpenRouterRouting(
    source: JSONObject,
    profile: ProviderProfile,
    sessionId: String,
): JSONObject {
    if (sessionId.isNotBlank() && !source.has("session_id")) {
        source.put("session_id", sessionId.take(256))
    }
    val providers = profile.openRouterProviders
    if (providers.isNotEmpty()) {
        source.put(
            "provider",
            JSONObject()
                .put("order", JSONArray(providers))
                .put("allow_fallbacks", profile.openRouterAllowFallbacks),
        )
    }
    return source
}

/** Compare loopback gateway credentials without a data-dependent early exit. */
internal fun isValidGatewayToken(provided: String?, expected: String): Boolean =
    !provided.isNullOrBlank() &&
        MessageDigest.isEqual(provided.toByteArray(Charsets.UTF_8), expected.toByteArray(Charsets.UTF_8))

/** Extracts actual provider accounting. A missing cache/cost field is not reported as a saving. */
internal fun parseOpenRouterUsage(payload: JSONObject): TokenUsageSnapshot? {
    val message = payload.optJSONObject("message")
    val usage = message?.optJSONObject("usage") ?: payload.optJSONObject("usage") ?: return null
    val promptDetails = usage.optJSONObject("prompt_tokens_details") ?: JSONObject()
    val rawInput = usage.optLong("input_tokens", usage.optLong("prompt_tokens", 0L)).coerceAtLeast(0L)
    val output = usage.optLong("output_tokens", usage.optLong("completion_tokens", 0L)).coerceAtLeast(0L)
    val cached = usage.optLong(
        "cache_read_input_tokens",
        usage.optLong("cached_tokens", promptDetails.optLong("cached_tokens", 0L)),
    ).coerceAtLeast(0L)
    // OpenAI prompt_tokens includes cached_tokens; Anthropic input_tokens does not.
    // Normalize to uncached input + cached input so totalTokens never double-counts.
    val input = if (!usage.has("input_tokens") && usage.has("prompt_tokens")) {
        (rawInput - cached).coerceAtLeast(0L)
    } else {
        rawInput
    }
    val cacheWrite = usage.optLong(
        "cache_creation_input_tokens",
        usage.optLong("cache_write_tokens", 0L),
    ).coerceAtLeast(0L)
    val cacheReadReported = usage.has("cache_read_input_tokens") ||
        usage.has("cached_tokens") || promptDetails.has("cached_tokens")
    val rawCost = usage.optDouble("cost", Double.NaN)
    val cost = rawCost.takeIf { it.isFinite() && it >= 0.0 }
    val model = payload.optString("model").ifBlank { message?.optString("model").orEmpty() }
    return TokenUsageSnapshot(
        inputTokens = input,
        outputTokens = output,
        cachedInputTokens = cached,
        cacheWriteInputTokens = cacheWrite,
        cacheReadReported = cacheReadReported,
        costUsd = cost,
        model = model,
    ).takeIf { it.hasUsage }
}

/** Loopback proxy used because coding-agent CLIs do not expose OpenRouter's routing metadata. */
internal class OpenRouterRoutingGateway(
    private val profile: ProviderProfile,
    private val apiKey: String,
    private val sessionId: String,
    private val gatewayToken: String,
    private val onUsage: (TokenUsageSnapshot) -> Unit,
) : AutoCloseable {
    private val running = AtomicBoolean(true)
    private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    val url: String = "http://127.0.0.1:${server.localPort}"

    fun start(): OpenRouterRoutingGateway = apply {
        Thread({ acceptLoop() }, "forge-openrouter-routing").apply { isDaemon = true; start() }
    }

    private fun acceptLoop() {
        while (running.get()) {
            runCatching { server.accept() }.getOrNull()?.let { socket ->
                Thread({ socket.use(::handle) }, "forge-openrouter-request").apply { isDaemon = true; start() }
            }
        }
    }

    private fun handle(socket: Socket) {
        val input = BufferedInputStream(socket.getInputStream())
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(' ')
        val method = parts.getOrNull(0).orEmpty()
        val path = parts.getOrNull(1).orEmpty().substringBefore('?')
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine(input) ?: return
            if (line.isEmpty()) break
            val split = line.indexOf(':')
            if (split > 0) headers[line.substring(0, split).lowercase()] = line.substring(split + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        val output = BufferedOutputStream(socket.getOutputStream())
        val bearerToken = headers["authorization"]
            ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
            ?.substringAfter(' ')
        if (!isValidGatewayToken(headers["x-forge-gateway-token"], gatewayToken) &&
            !isValidGatewayToken(bearerToken, gatewayToken)
        ) {
            Log.w("OpenRouterGateway", "event=request_rejected reason=invalid_session_credential")
            writeJson(output, 401, errorJson("Unauthorized local gateway request"))
            return
        }
        if (length !in 0..MAX_REQUEST_BYTES) {
            writeJson(output, 413, errorJson("Request is too large"))
            return
        }
        val body = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val count = input.read(body, offset, length - offset)
            if (count < 0) break
            offset += count
        }
        if (offset != length) {
            writeJson(output, 400, errorJson("Incomplete request body"))
            return
        }
        if (path.endsWith("/count_tokens")) {
            writeJson(output, 200, JSONObject().put("input_tokens", body.decodeToString().length / 4 + 1).toString())
            return
        }
        if (method != "POST" || !path.endsWith("/messages")) {
            writeJson(output, 404, errorJson("Unsupported OpenRouter endpoint"))
            return
        }

        runCatching {
            val routedBody = applyOpenRouterRouting(JSONObject(body.decodeToString()), profile, sessionId)
                .toString().toByteArray(Charsets.UTF_8)
            val endpoint = profile.resolvedBaseUrl.trimEnd('/') + path
            val connection = URL(endpoint).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 20_000
                connection.readTimeout = 180_000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Accept", headers["accept"] ?: "application/json")
                connection.setRequestProperty("Authorization", "Bearer $apiKey")
                connection.setRequestProperty("anthropic-version", headers["anthropic-version"] ?: "2023-06-01")
                headers["anthropic-beta"]?.let { connection.setRequestProperty("anthropic-beta", it) }
                connection.outputStream.use { it.write(routedBody) }

                val code = connection.responseCode
                if (code !in 200..299) {
                    Log.w("OpenRouterGateway", "event=upstream_http_error status=$code path=$path")
                }
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val contentType = connection.contentType ?: "application/json"
                val reason = if (code in 200..299) "OK" else "Error"
                if (contentType.contains("text/event-stream", ignoreCase = true) && stream != null) {
                    output.write(
                        "HTTP/1.1 $code $reason\r\nContent-Type: $contentType\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n".toByteArray(),
                    )
                    var requestUsage: TokenUsageSnapshot? = null
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            output.write((line + "\n").toByteArray(Charsets.UTF_8))
                            if (line.startsWith("data:")) {
                                val data = line.removePrefix("data:").trim()
                                if (data.isNotBlank() && data != "[DONE]") {
                                    parseOpenRouterUsage(JSONObject(data))?.let { usage ->
                                        requestUsage = requestUsage?.mergeSnapshot(usage) ?: usage
                                    }
                                }
                            }
                            if (line.isEmpty()) output.flush()
                        }
                    }
                    output.flush()
                    requestUsage?.let { usage -> runCatching { onUsage(usage) } }
                } else {
                    val responseBody = stream?.use { it.readBytes() } ?: ByteArray(0)
                    val parsedUsage = runCatching {
                        parseOpenRouterUsage(JSONObject(responseBody.decodeToString()))
                    }.getOrNull()
                    output.write(
                        "HTTP/1.1 $code $reason\r\nContent-Type: $contentType\r\nContent-Length: ${responseBody.size}\r\nConnection: close\r\n\r\n".toByteArray(),
                    )
                    output.write(responseBody)
                    output.flush()
                    parsedUsage?.let { usage -> runCatching { onUsage(usage) } }
                }
            } finally {
                connection.disconnect()
            }
        }.onFailure { error ->
            Log.e("OpenRouterGateway", "event=upstream_transport_error error=${RuntimeDiagnostics.safeError(error)}")
            writeJson(output, 502, errorJson("OpenRouter request failed"))
        }
    }

    private fun writeJson(output: BufferedOutputStream, code: Int, body: String) {
        val bytes = body.toByteArray()
        val reason = if (code in 200..299) "OK" else "Error"
        output.write(
            "HTTP/1.1 $code $reason\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray(),
        )
        output.write(bytes)
        output.flush()
    }

    private fun readLine(input: BufferedInputStream): String? {
        val bytes = ArrayList<Byte>()
        while (bytes.size <= MAX_HEADER_LINE_BYTES) {
            val value = input.read()
            if (value < 0) return if (bytes.isEmpty()) null else bytes.toByteArray().decodeToString()
            if (value == '\n'.code) return bytes.toByteArray().decodeToString().trimEnd('\r')
            bytes += value.toByte()
        }
        return null
    }

    private fun errorJson(message: String): String = JSONObject()
        .put("type", "error")
        .put("error", JSONObject().put("type", "api_error").put("message", message))
        .toString()

    override fun close() {
        running.set(false)
        runCatching { server.close() }
    }

    private companion object {
        const val MAX_REQUEST_BYTES = 16 * 1024 * 1024
        const val MAX_HEADER_LINE_BYTES = 16 * 1024
    }
}
