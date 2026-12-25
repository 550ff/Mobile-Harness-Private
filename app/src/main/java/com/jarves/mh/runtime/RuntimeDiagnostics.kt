package com.jarves.mh.runtime

/**
 * Safe diagnostics for runtime code. Never pass prompts, provider payloads, headers,
 * credentials, file contents, or raw subprocess output to Android Log.
 */
internal object RuntimeDiagnostics {
    private val redactions = listOf(
        Regex("(?i)(authorization\\s*[:=]\\s*bearer\\s+)[^\\s,;]+"),
        Regex("(?i)(\\b(?:api[_-]?key|access[_-]?token|refresh[_-]?token|client[_-]?secret|password)\\b\\s*[:=]\\s*[\\\"']?)[^\\s,;\\\"']+"),
        Regex("(?i)\\b(sk-(?:or-v1-|ant-)?)[A-Za-z0-9_-]{8,}"),
        Regex("(?i)(https?://[^\\s?#]+)\\?[^\\s#]+"),
    )

    fun redact(value: String): String = redactions.fold(value) { text, pattern ->
        when (pattern) {
            redactions[2] -> pattern.replace(text, "$1[REDACTED]")
            redactions[3] -> pattern.replace(text, "$1?[REDACTED]")
            else -> pattern.replace(text, "$1[REDACTED]")
        }
    }

    fun safeError(error: Throwable): String {
        val type = error.javaClass.simpleName.ifBlank { "Exception" }
        val message = error.message?.let(::redact)?.take(240).orEmpty()
        return if (message.isBlank()) type else "$type: $message"
    }

    fun sessionTag(sessionId: String): String = sessionId.take(8)
}
