package com.jarves.mh.runtime

import java.net.URI

internal object FreeLlmApiRuntimeConfig {
    const val PINNED_COMMIT = "ca0a2741bad71fe6ca8b4f0e09ae6b918937d2fe"
    const val API_URL = "http://127.0.0.1:3001"
    const val HEALTH_PATH = "/api/ping"
    const val MODELS_PATH = "/v1/models"
    const val SQLITE_OVERRIDE = "FREEAPI_USE_NODE_SQLITE"
    const val ENCRYPTION_KEY_STORAGE_ID = "freellmapi_server_encryption_key"
    const val UNIFIED_KEY_PREFIX = "freellmapi-"
    const val DB_RELATIVE_PATH = "freellmapi/data/freeapi.db"
    const val DEFAULT_MODEL_ALIAS = "claude-sonnet-4-5"
    const val DEFAULT_BACKGROUND_MODEL_ALIAS = "claude-haiku-4-5"

    fun isValidUnifiedKey(key: String?): Boolean {
        val trimmed = key?.trim().orEmpty()
        return trimmed.startsWith(UNIFIED_KEY_PREFIX) && trimmed.length >= 20
    }

    /**
     * Rewrites loopback `localhost` or IPv6 `[::1]` URLs on port 3001 to explicit IPv4
     * `127.0.0.1` so PRoot processes never hang waiting on IPv6 resolution.
     */
    fun normalizeLoopbackUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return API_URL
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return trimmed
        val host = uri.host?.lowercase()?.trim('[', ']') ?: return trimmed
        return if (host == "localhost" || host == "::1") {
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            val pathPart = uri.rawPath.orEmpty().trimEnd('/')
            "${uri.scheme ?: "http"}://127.0.0.1$portPart$pathPart"
        } else {
            trimmed
        }
    }

    /**
     * Picks the best coding model alias from a live catalog, preferring FreeLLMAPI's
     * advertised Sonnet alias when present.
     */
    fun preferredModelAlias(discoveredModels: List<String>): String {
        val cleaned = discoveredModels.map(String::trim).filter(String::isNotEmpty)
        if (cleaned.isEmpty()) return DEFAULT_MODEL_ALIAS
        return cleaned.firstOrNull { it.equals(DEFAULT_MODEL_ALIAS, ignoreCase = true) }
            ?: cleaned.firstOrNull { it.contains("sonnet", ignoreCase = true) }
            ?: cleaned.first()
    }

    fun serverEnvironment(encryptionKey: String): Map<String, String> {
        require(encryptionKey.matches(Regex("[0-9a-fA-F]{64}"))) {
            "FreeLLMAPI encryption key must be 32 bytes encoded as 64 hexadecimal characters"
        }
        return mapOf(
            "NODE_ENV" to "production",
            "HOST" to "127.0.0.1",
            "PORT" to "3001",
            "ENCRYPTION_KEY" to encryptionKey,
            SQLITE_OVERRIDE to "1",
            "FREEAPI_DB_PATH" to "/workspace/data/freeapi.db",
            "FREEAPI_DB_DIR_HARDENING" to "1",
            "CLIENT_DIST" to "/workspace/freellmapi/client/dist",
            "REQUEST_ANALYTICS_RETENTION_DAYS" to "7",
            "REQUEST_ANALYTICS_MAX_ROWS" to "5000",
            "QUOTA_OBSERVATIONS_RETENTION_DAYS" to "7",
            "QUOTA_OBSERVATIONS_MAX_ROWS" to "5000",
            "NODE_OPTIONS" to "--max-old-space-size=768",
        )
    }
}
