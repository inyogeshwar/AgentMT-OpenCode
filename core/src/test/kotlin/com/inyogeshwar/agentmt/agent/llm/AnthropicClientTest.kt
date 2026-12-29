package com.inyogeshwar.agentmt.agent.llm

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnthropicClientTest {

    @Test
    fun buildRequestBodyAddsEphemeralCacheBreakpoints() {
        val client = AnthropicClient("https://api.anthropic.com/v1", "test-key")
        val req = LlmRequest(
            model = "claude-sonnet-4-5",
            system = "You are AgentMT.",
            messages = listOf(
                ChatMsg(role = "user", text = "Hello"),
                ChatMsg(role = "assistant", text = "Hi there"),
                ChatMsg(role = "user", text = "Check files"),
            ),
            tools = listOf(
                ToolSpec("read_file", "Read a file", JSONObject().put("type", "object")),
                ToolSpec("grep", "Search files", JSONObject().put("type", "object")),
            ),
        )

        val body = client.buildRequestBody(req)

        // System block cached
        val systemArr = body.getJSONArray("system")
        assertEquals(1, systemArr.length())
        assertEquals("text", systemArr.getJSONObject(0).getString("type"))
        assertEquals("You are AgentMT.", systemArr.getJSONObject(0).getString("text"))
        assertEquals("ephemeral", systemArr.getJSONObject(0).getJSONObject("cache_control").getString("type"))

        // Only the last tool carries cache_control so the full tools prefix is cached together
        val toolsArr = body.getJSONArray("tools")
        assertEquals(2, toolsArr.length())
        assertFalse(toolsArr.getJSONObject(0).has("cache_control"))
        assertEquals("ephemeral", toolsArr.getJSONObject(1).getJSONObject("cache_control").getString("type"))

        // Last message content converted to cached block array
        val msgsArr = body.getJSONArray("messages")
        assertEquals(3, msgsArr.length())
        val lastMsgContent = msgsArr.getJSONObject(2).getJSONArray("content")
        assertEquals(1, lastMsgContent.length())
        assertEquals("Check files", lastMsgContent.getJSONObject(0).getString("text"))
        assertEquals("ephemeral", lastMsgContent.getJSONObject(0).getJSONObject("cache_control").getString("type"))
    }

    @Test
    fun buildRequestBodyOmitsSystemWhenBlank() {
        val client = AnthropicClient("https://api.anthropic.com/v1", "test-key")
        val req = LlmRequest(
            model = "claude-sonnet-4-5",
            system = "",
            messages = listOf(ChatMsg(role = "user", text = "Ping")),
            tools = emptyList(),
        )
        val body = client.buildRequestBody(req)
        assertFalse(body.has("system"))
        assertFalse(body.has("tools"))
        assertTrue(body.getJSONArray("messages").length() == 1)
    }
}
