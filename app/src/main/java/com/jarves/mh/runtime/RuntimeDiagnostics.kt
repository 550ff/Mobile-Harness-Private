package com.jarves.mh.runtime

/**
 * Safe diagnostics for runtime code. Never pass prompts, provider payloads, headers,
 * credentials, file contents, or raw subprocess output to Android Log.
 */
internal object RuntimeDiagnostics {
    private val redactions = listOf(
        Regex("(?i)(authorization\\s*[:=]\\s*bearer\\s+)[^\\s,;]+"),
        Regex("(?i)(\\b(?:api[_-]?key|access[_-]?token|refresh[_-]?token|auth[_-]?token|client[_-]?secret|private[_-]?key|token|secret|password)\\b\\s*[:=]\\s*[\\\"']?)[^\\s,;\\\"']+"),
        Regex("(?i)\\b(sk-(?:or-v1-|ant-)?)[A-Za-z0-9_-]{8,}"),
        Regex("\\b((?:ghp_|gho_|github_pat_))[A-Za-z0-9_]{12,}"),
        Regex("\\b(eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.)[A-Za-z0-9_-]{10,}"),
        Regex("(?i)(https?://)[^/@\\s:]+:[^/@\\s]+@"),
        Regex("(?i)(https?://[^\\s?#]+)\\?[^\\s#]+"),
    )

    fun redact(value: String): String = redactions.foldIndexed(value) { index, text, pattern ->
        when (index) {
            5 -> pattern.replace(text, "$1[REDACTED]@")
            6 -> pattern.replace(text, "$1?[REDACTED]")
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
