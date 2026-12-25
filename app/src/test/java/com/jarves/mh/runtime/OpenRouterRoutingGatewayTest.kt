package com.jarves.mh.runtime

import com.jarves.mh.model.ProviderKind
import com.jarves.mh.model.ProviderProfile
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterRoutingGatewayTest {
    @Test
    fun localGatewayRejectsMissingOrIncorrectCredentials() {
        assertTrue(isValidGatewayToken("session-secret", "session-secret"))
        assertFalse(isValidGatewayToken(null, "session-secret"))
        assertFalse(isValidGatewayToken("", "session-secret"))
        assertFalse(isValidGatewayToken("another-app", "session-secret"))
    }

    @Test
    fun routingPolicyAndStickySessionAreAddedWithoutChangingTheRequest() {
        val source = JSONObject()
            .put("model", "anthropic/claude-sonnet-4.6")
            .put("stream", true)
        val profile = ProviderProfile(
            kind = ProviderKind.LLM_ROUTER,
            openRouterProviderOrder = "anthropic, amazon-bedrock, anthropic",
            openRouterAllowFallbacks = false,
        )

        val routed = applyOpenRouterRouting(source, profile, "forge-test-session")

        assertEquals("anthropic/claude-sonnet-4.6", routed.getString("model"))
        assertEquals(true, routed.getBoolean("stream"))
        assertEquals("forge-test-session", routed.getString("session_id"))
        val policy = routed.getJSONObject("provider")
        assertEquals(listOf("anthropic", "amazon-bedrock"), policy.getJSONArray("order").let { array ->
            (0 until array.length()).map(array::getString)
        })
        assertFalse(policy.getBoolean("allow_fallbacks"))
    }

    @Test
    fun automaticRoutingKeepsSessionAffinityWithoutForcingAProviderOrder() {
        val source = JSONObject().put("model", "auto")

        applyOpenRouterRouting(source, ProviderProfile(ProviderKind.LLM_ROUTER), "forge-project-model")

        assertEquals("forge-project-model", source.getString("session_id"))
        assertFalse(source.has("provider"))
    }

    @Test
    fun stickySessionIdIsStableForTheSameProjectAndModel() {
        val first = stableOpenRouterSessionId("project-1", "anthropic/claude-sonnet-4.6")
        val repeat = stableOpenRouterSessionId("project-1", "anthropic/claude-sonnet-4.6")
        val anotherProject = stableOpenRouterSessionId("project-2", "anthropic/claude-sonnet-4.6")
        val anotherModel = stableOpenRouterSessionId("project-1", "anthropic/claude-opus-4.6")

        assertEquals(first, repeat)
        assertNotEquals(first, anotherProject)
        assertNotEquals(first, anotherModel)
        assertTrue(first.length <= 256)
    }

    @Test
    fun anthropicUsageReportsCachedReadsAndWritesExactly() {
        val event = JSONObject(
            """{"type":"message_start","message":{"model":"claude-sonnet-4.6","usage":{"input_tokens":1200,"output_tokens":0,"cache_read_input_tokens":800,"cache_creation_input_tokens":100}}}""",
        )

        val usage = parseOpenRouterUsage(event)

        assertNotNull(usage)
        assertEquals(1200L, usage!!.inputTokens)
        assertEquals(800L, usage.cachedInputTokens)
        assertEquals(100L, usage.cacheWriteInputTokens)
        assertTrue(usage.cacheReadReported)
        assertEquals("claude-sonnet-4.6", usage.model)
    }

    @Test
    fun openAiStyleUsageSupportsCachedTokensAndDoesNotInventCost() {
        val event = JSONObject(
            """{"usage":{"prompt_tokens":900,"completion_tokens":120,"prompt_tokens_details":{"cached_tokens":600}}}""",
        )

        val usage = parseOpenRouterUsage(event)

        assertNotNull(usage)
        // prompt_tokens is inclusive of cached_tokens for OpenAI-style usage.
        assertEquals(300L, usage!!.inputTokens)
        assertEquals(120L, usage.outputTokens)
        assertEquals(600L, usage.cachedInputTokens)
        assertTrue(usage.cacheReadReported)
        assertEquals(1_020L, usage.totalTokens)
        assertNull(usage.costUsd)
    }

    @Test
    fun emptyUsageIsNotShownAsAZeroCostSaving() {
        val event = JSONObject("""{"usage":{"input_tokens":0,"output_tokens":0}}""")
        assertNull(parseOpenRouterUsage(event))
    }
}
