package com.jarves.mh.runtime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeDiagnosticsTest {
    @Test
    fun redactsBearerAndNamedSecrets() {
        val safe = RuntimeDiagnostics.redact(
            "Authorization: Bearer bearer-secret api_key=sk-or-v1-supersecret password='open-sesame'",
        )
        assertFalse(safe.contains("bearer-secret"))
        assertFalse(safe.contains("sk-or-v1-supersecret"))
        assertFalse(safe.contains("open-sesame"))
        assertTrue(safe.contains("[REDACTED]"))
    }

    @Test
    fun redactsUrlQueryAndProviderKeys() {
        val safe = RuntimeDiagnostics.redact(
            "Request failed at https://example.test/path?token=private with sk-ant-verysecretvalue",
        )
        assertFalse(safe.contains("token=private"))
        assertFalse(safe.contains("sk-ant-verysecretvalue"))
        assertTrue(safe.contains("https://example.test/path?[REDACTED]"))
    }

    @Test
    fun redactsUrlCredentials() {
        val safe = RuntimeDiagnostics.redact("Connection failed: https://user:password123@example.test/api")
        assertFalse(safe.contains("user:password123"))
        assertTrue(safe.contains("https://[REDACTED]@example.test"))
    }

    @Test
    fun redactsGithubTokensAndJwtValues() {
        val safe = RuntimeDiagnostics.redact(
            "github_pat_1234567890abcdefghijkl eyJabcdefghijk.abcdefghijk.verylongsecretvalue",
        )
        assertFalse(safe.contains("github_pat_1234567890abcdefghijkl"))
        assertFalse(safe.contains("verylongsecretvalue"))
    }

    @Test
    fun sessionTagIsShortAndStable() {
        assertTrue(RuntimeDiagnostics.sessionTag("12345678-90ab-cdef").length == 8)
        assertTrue(RuntimeDiagnostics.sessionTag("12345678-90ab-cdef") == "12345678")
    }
}
