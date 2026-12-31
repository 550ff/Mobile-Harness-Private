package com.jarves.mh.runtime

import com.jarves.mh.model.ProviderKind
import com.jarves.mh.model.ProviderProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RuntimeLaunchConfigBuilderTest {
    @Test
    fun githubCommandsAreAvailableWithoutInteractivePrompts() {
        val config = RuntimeLaunchConfigBuilder.build(
            ProviderProfile(ProviderKind.CUSTOM, "https://example.test", "model", true),
            authToken = "test-token",
        )

        assertEquals("1", config.environment["GH_PROMPT_DISABLED"])
        assertEquals("1", config.environment["GH_NO_UPDATE_NOTIFIER"])
        assertEquals("0", config.environment["GIT_TERMINAL_PROMPT"])
    }

    @Test
    fun gatewayProfileUsesCustomBaseUrlAndModel() {
        val config = RuntimeLaunchConfigBuilder.build(
            ProviderProfile(ProviderKind.LLM_ROUTER, "https://gateway.example/", "model-a", true),
        )

        assertEquals("https://gateway.example", config.environment["ANTHROPIC_BASE_URL"])
        assertEquals("model-a", config.environment["ANTHROPIC_MODEL"])
        assertEquals("1", config.environment["DISABLE_AUTOUPDATER"])
        assertFalse(config.arguments.contains("--dangerously-skip-permissions"))
    }

    @Test
    fun kimiUsesItsAnthropicCompatibleEndpointDirectly() {
        val config = RuntimeLaunchConfigBuilder.build(ProviderProfile(ProviderKind.KIMI))

        assertEquals("https://api.moonshot.ai/anthropic", config.environment["ANTHROPIC_BASE_URL"])
        assertEquals("kimi-k2.6", config.environment["ANTHROPIC_MODEL"])
    }

    @Test
    fun configuresEveryClaudeModelRoleAndInMemoryAuth() {
        val config = RuntimeLaunchConfigBuilder.build(
            ProviderProfile(ProviderKind.CUSTOM, "https://example.test/anthropic", "custom-model", true),
            authToken = "temporary-secret",
        )

        assertEquals("custom-model", config.environment["ANTHROPIC_DEFAULT_OPUS_MODEL"])
        assertEquals("custom-model", config.environment["ANTHROPIC_DEFAULT_SONNET_MODEL"])
        assertEquals("custom-model", config.environment["ANTHROPIC_DEFAULT_HAIKU_MODEL"])
        assertEquals("custom-model", config.environment["CLAUDE_CODE_SUBAGENT_MODEL"])
        assertEquals("1", config.environment["CLAUDE_CODE_ENABLE_GATEWAY_MODEL_DISCOVERY"])
        assertEquals("temporary-secret", config.environment["ANTHROPIC_AUTH_TOKEN"])
        assertEquals("temporary-secret", config.environment["ANTHROPIC_API_KEY"])
    }

    @Test
    fun openRouterMatchesVerifiedClaudeCodeEnvironment() {
        val config = RuntimeLaunchConfigBuilder.build(
            ProviderProfile(ProviderKind.LLM_ROUTER, "https://openrouter.ai/api/", "stealth/ox-alpha", true),
            authToken = "temporary-openrouter-secret",
        )

        assertEquals("https://openrouter.ai/api", config.environment["ANTHROPIC_BASE_URL"])
        assertEquals("temporary-openrouter-secret", config.environment["ANTHROPIC_AUTH_TOKEN"])
        assertEquals("temporary-openrouter-secret", config.environment["OPENROUTER_API_KEY"])
        assertEquals("", config.environment["ANTHROPIC_API_KEY"])
    }

    @Test
    fun openRouterCanUseLocalRoutingGateway() {
        val config = RuntimeLaunchConfigBuilder.build(
            ProviderProfile(ProviderKind.LLM_ROUTER),
            authToken = "temporary-openrouter-secret",
            localGatewayUrl = "http://127.0.0.1:23456",
            localGatewayToken = "local-session-secret",
        )

        assertEquals("http://127.0.0.1:23456", config.environment["ANTHROPIC_BASE_URL"])
        assertEquals("X-Forge-Gateway-Token: local-session-secret", config.environment["ANTHROPIC_CUSTOM_HEADERS"])
    }

    @Test
    fun claudeSubscriptionUsesOAuthTokenWithoutApiKeyFallback() {
        val config = RuntimeLaunchConfigBuilder.build(
            ProviderProfile(ProviderKind.CLAUDE),
            authToken = "subscription-token",
        )

        assertEquals("subscription-token", config.environment["CLAUDE_CODE_OAUTH_TOKEN"])
        assertEquals("", config.environment["ANTHROPIC_API_KEY"])
        assertEquals("", config.environment["ANTHROPIC_AUTH_TOKEN"])
        assertNull(config.environment["ANTHROPIC_BASE_URL"])
    }

    @Test(expected = IllegalArgumentException::class)
    fun claudeSubscriptionRequiresToken() {
        RuntimeLaunchConfigBuilder.build(ProviderProfile(ProviderKind.CLAUDE))
    }

    @Test
    fun optionalBackgroundModelAlsoAppliesToClaudeSubscription() {
        val config = RuntimeLaunchConfigBuilder.build(
            ProviderProfile(
                kind = ProviderKind.CLAUDE,
                backgroundModel = "claude-haiku-4-5",
            ),
            authToken = "subscription-token",
        )

        assertEquals("subscription-token", config.environment["CLAUDE_CODE_OAUTH_TOKEN"])
        assertEquals("claude-haiku-4-5", config.environment["ANTHROPIC_DEFAULT_OPUS_MODEL"])
        assertEquals("claude-haiku-4-5", config.environment["ANTHROPIC_DEFAULT_HAIKU_MODEL"])
        assertEquals("claude-haiku-4-5", config.environment["CLAUDE_CODE_SUBAGENT_MODEL"])
        assertEquals("1", config.environment["CLAUDE_CODE_SUBAGENT_MODEL_FORCE"])
    }

    @Test
    fun optionalBackgroundModelIsForcedForSubagentsWithoutChangingMainModel() {
        val config = RuntimeLaunchConfigBuilder.build(
            ProviderProfile(
                kind = ProviderKind.LLM_ROUTER,
                baseUrl = "https://openrouter.ai/api/v1",
                model = "anthropic/claude-sonnet-4.6",
                backgroundModel = "anthropic/claude-haiku-4.5",
            ),
            authToken = "test-key",
            localGatewayUrl = "http://127.0.0.1:23456",
        )

        assertEquals("anthropic/claude-sonnet-4.6", config.environment["ANTHROPIC_MODEL"])
        assertEquals("anthropic/claude-sonnet-4.6", config.environment["ANTHROPIC_DEFAULT_SONNET_MODEL"])
        assertEquals("anthropic/claude-haiku-4.5", config.environment["ANTHROPIC_DEFAULT_OPUS_MODEL"])
        assertEquals("anthropic/claude-haiku-4.5", config.environment["ANTHROPIC_DEFAULT_HAIKU_MODEL"])
        assertEquals("anthropic/claude-haiku-4.5", config.environment["CLAUDE_CODE_SUBAGENT_MODEL"])
        assertEquals("1", config.environment["CLAUDE_CODE_SUBAGENT_MODEL_FORCE"])
    }

    @Test
    fun noBackgroundModelDoesNotForceAnyModelOverride() {
        val config = RuntimeLaunchConfigBuilder.build(
            ProviderProfile(
                kind = ProviderKind.CUSTOM,
                baseUrl = "https://gateway.example",
                model = "main-model",
            ),
            authToken = "test-key",
        )

        assertEquals("main-model", config.environment["ANTHROPIC_MODEL"])
        assertEquals("main-model", config.environment["ANTHROPIC_DEFAULT_OPUS_MODEL"])
        assertEquals("main-model", config.environment["CLAUDE_CODE_SUBAGENT_MODEL"])
        assertFalse(config.environment.containsKey("CLAUDE_CODE_SUBAGENT_MODEL_FORCE"))
    }

    @Test
    fun nvidiaNimUsesOpenAiCompatibilityGateway() {
        val profile = ProviderProfile(ProviderKind.NVIDIA_NIM)
        val config = RuntimeLaunchConfigBuilder.build(
            profile,
            authToken = "nvapi-secret",
            localGatewayUrl = "http://127.0.0.1:12345",
        )

        assertEquals("http://127.0.0.1:12345", config.environment["ANTHROPIC_BASE_URL"])
        assertEquals("claude-sonnet-4-6", config.environment["ANTHROPIC_MODEL"])
    }
}
