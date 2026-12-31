package com.jarves.mh.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeLlmApiRuntimeConfigTest {
    @Test
    fun onlyEmbeddedLoopbackFreeLlmApiIsAutoManaged() {
        assertTrue(isEmbeddedFreeLlmApiEndpoint("http://127.0.0.1:3001"))
        assertTrue(isEmbeddedFreeLlmApiEndpoint("http://localhost:3001/v1"))
        assertTrue(isEmbeddedFreeLlmApiEndpoint("http://[::1]:3001/v1/"))
        assertFalse(isEmbeddedFreeLlmApiEndpoint("http://192.168.1.8:3001"))
        assertFalse(isEmbeddedFreeLlmApiEndpoint("http://localhost:31415"))
        assertFalse(isEmbeddedFreeLlmApiEndpoint("https://localhost:3001"))
        assertFalse(isEmbeddedFreeLlmApiEndpoint("http://localhost:3001/admin"))
    }

    @Test
    fun normalizesLoopbackUrlsToIpv4() {
        assertEquals("http://127.0.0.1:3001", FreeLlmApiRuntimeConfig.normalizeLoopbackUrl("http://localhost:3001/"))
        assertEquals("http://127.0.0.1:3001/v1", FreeLlmApiRuntimeConfig.normalizeLoopbackUrl("http://[::1]:3001/v1/"))
        assertEquals("https://api.groq.com/openai/v1", FreeLlmApiRuntimeConfig.normalizeLoopbackUrl("https://api.groq.com/openai/v1/"))
    }

    @Test
    fun selectsPreferredModelAliasFromCatalog() {
        assertEquals(
            "claude-sonnet-4-5",
            FreeLlmApiRuntimeConfig.preferredModelAlias(listOf("llama-3.3", "claude-sonnet-4-5")),
        )
        assertEquals(
            "custom-sonnet-proxy",
            FreeLlmApiRuntimeConfig.preferredModelAlias(listOf("alpha", "custom-sonnet-proxy")),
        )
        assertEquals(
            "first-model",
            FreeLlmApiRuntimeConfig.preferredModelAlias(listOf("first-model", "second-model")),
        )
        assertEquals(
            FreeLlmApiRuntimeConfig.DEFAULT_MODEL_ALIAS,
            FreeLlmApiRuntimeConfig.preferredModelAlias(emptyList()),
        )
    }

    @Test
    fun gatewayUsesLoopbackAndBuiltInNodeSqlite() {
        val environment = FreeLlmApiRuntimeConfig.serverEnvironment("a".repeat(64))
        assertEquals("127.0.0.1", environment["HOST"])
        assertEquals("3001", environment["PORT"])
        assertEquals("1", environment[FreeLlmApiRuntimeConfig.SQLITE_OVERRIDE])
        assertEquals("/workspace/data/freeapi.db", environment["FREEAPI_DB_PATH"])
        assertEquals("7", environment["REQUEST_ANALYTICS_RETENTION_DAYS"])
        assertEquals("5000", environment["REQUEST_ANALYTICS_MAX_ROWS"])
    }

    @Test
    fun serverRejectsInvalidEncryptionKey() {
        assertThrows(IllegalArgumentException::class.java) {
            FreeLlmApiRuntimeConfig.serverEnvironment("not-a-valid-key")
        }
    }

    @Test
    fun validatesUnifiedApiKeyFormat() {
        assertTrue(FreeLlmApiRuntimeConfig.isValidUnifiedKey("freellmapi-" + "a".repeat(48)))
        assertFalse(FreeLlmApiRuntimeConfig.isValidUnifiedKey(null))
        assertFalse(FreeLlmApiRuntimeConfig.isValidUnifiedKey(""))
        assertFalse(FreeLlmApiRuntimeConfig.isValidUnifiedKey("sk-12345678901234567890"))
        assertFalse(FreeLlmApiRuntimeConfig.isValidUnifiedKey("freellmapi-short"))
    }

    @Test
    fun parsesFreeLlmInstallProgressMarkers() {
        val sample = """
            [MH] PCT:10 Downloading FreeLLMAPI archive…
            [MH] PCT:38 Installing packages (12x parallel)…
            npm warn deprecated something
        """.trimIndent()
        val (fraction, label) = FreeLlmApiController.parseInstallStatus(sample)
        assertEquals(0.38f, fraction, 0.001f)
        assertEquals("Installing packages (12x parallel)…", label)

        val (legacyPct, legacyLabel) = FreeLlmApiController.parseInstallStatus("[MH] Cleaning caches")
        assertEquals(-1f, legacyPct, 0.001f)
        assertEquals("Cleaning caches", legacyLabel)

        val (emptyPct, emptyLabel) = FreeLlmApiController.parseInstallStatus("")
        assertEquals(-1f, emptyPct, 0.001f)
        assertEquals("Preparing FreeLLMAPI…", emptyLabel)
    }
}
