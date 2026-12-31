package com.jarves.mh.runtime

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ForgeMcpPluginManagerTest {
    @Test
    fun validatesRemoteMcpUrls() {
        assertEquals(
            "https://api.githubcopilot.com/mcp/",
            ForgeMcpPluginManager.validateRemoteMcpUrl(" https://api.githubcopilot.com/mcp/ "),
        )
        assertEquals(
            "http://127.0.0.1:8080/mcp",
            ForgeMcpPluginManager.validateRemoteMcpUrl("http://127.0.0.1:8080/mcp"),
        )
        assertThrows(IllegalArgumentException::class.java) {
            ForgeMcpPluginManager.validateRemoteMcpUrl("http://example.com/mcp")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ForgeMcpPluginManager.validateRemoteMcpUrl("https://user:pass@example.com/mcp")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ForgeMcpPluginManager.validateRemoteMcpUrl("https://example.com/mcp#frag")
        }
    }

    @Test
    fun buildsAgentSpecificGitHubMcpEntries() {
        val agy = ForgeMcpPluginManager.buildGitHubMcpEntry(
            token = "ghp_test",
            readonly = true,
            toolsets = setOf("repos", "pull_requests"),
            forAntigravity = true,
        )
        assertEquals(GITHUB_MCP_READONLY_URL, agy.getString("serverUrl"))
        assertFalse(agy.has("type"))
        assertEquals("Bearer ghp_test", agy.getJSONObject("headers").getString("Authorization"))
        assertEquals("true", agy.getJSONObject("headers").getString("X-MCP-Readonly"))
        assertEquals("repos,pull_requests", agy.getJSONObject("headers").getString("X-MCP-Toolsets"))

        val claude = ForgeMcpPluginManager.buildGitHubMcpEntry(
            token = "ghp_test",
            readonly = false,
            toolsets = setOf("repos"),
            forAntigravity = false,
        )
        assertEquals("http", claude.getString("type"))
        assertEquals(GITHUB_MCP_DEFAULT_URL, claude.getString("url"))
        assertFalse(claude.getJSONObject("headers").has("X-MCP-Readonly"))
    }

    @Test
    fun mergesConfigWithoutClobberingExistingKeysOrOtherServers() {
        val existing = """{"hasCompletedOnboarding":true,"mcpServers":{"keep":{"url":"https://a.test/mcp"},"github":{"url":"old"}}}"""
        val merged = ForgeMcpPluginManager.mergeMcpConfigJson(
            existingJson = existing,
            managedServers = mapOf("github" to JSONObject().put("serverUrl", GITHUB_MCP_DEFAULT_URL)),
            managedKeysToPrune = setOf("github", "removed"),
        )
        val parsed = JSONObject(merged)
        assertTrue(parsed.getBoolean("hasCompletedOnboarding"))
        val servers = parsed.getJSONObject("mcpServers")
        assertTrue(servers.has("keep"))
        assertEquals(GITHUB_MCP_DEFAULT_URL, servers.getJSONObject("github").getString("serverUrl"))

        val removed = ForgeMcpPluginManager.mergeMcpConfigJson(
            existingJson = merged,
            managedServers = emptyMap(),
            managedKeysToPrune = setOf("github"),
        )
        assertFalse(JSONObject(removed).getJSONObject("mcpServers").has("github"))
        assertTrue(JSONObject(removed).getJSONObject("mcpServers").has("keep"))
    }

    @Test
    fun parsesJsonAndSseJsonRpcReplies() {
        val plain = ForgeMcpPluginManager.parseSseJsonRpcReply(
            """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-11-25"}}""",
            "application/json",
        )
        assertNotNull(plain)
        assertEquals("2025-11-25", plain!!.getJSONObject("result").getString("protocolVersion"))

        val sse = "event: message\ndata: {\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"tools\":[{\"name\":\"push_files\"}]}}\n\n"
        val parsedSse = ForgeMcpPluginManager.parseSseJsonRpcReply(sse, "text/event-stream")
        assertNotNull(parsedSse)
        assertEquals("push_files", parsedSse!!.getJSONObject("result").getJSONArray("tools").getJSONObject(0).getString("name"))

        assertNull(ForgeMcpPluginManager.parseSseJsonRpcReply("", "application/json"))
    }
}
