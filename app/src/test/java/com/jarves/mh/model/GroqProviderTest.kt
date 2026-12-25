package com.jarves.mh.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroqProviderTest {
    @Test
    fun groqUsesItsOpenAiCompatibleEndpointAndToolCapableDefaultModel() {
        val provider = ProviderKind.GROQ
        assertEquals(ProviderProtocol.OPENAI_CHAT, provider.protocol)
        assertEquals("https://api.groq.com/openai/v1", provider.defaultBaseUrl)
        assertEquals("openai/gpt-oss-20b", provider.defaultModel)
        assertTrue(provider.fixedBaseUrl)
        assertTrue(provider.fixedProtocol)
    }

    @Test
    fun deepSeekHarnessUsesOpenAiChatProtocolForGroq() {
        assertTrue(ProviderKind.GROQ in DEEPSEEK_HARNESS_PROVIDERS)
        assertTrue(ProviderKind.GROQ in DSH_PROTOCOL_PROVIDERS)
        assertEquals("openai-completions", defaultDshApiForProvider(ProviderKind.GROQ))
    }
}
