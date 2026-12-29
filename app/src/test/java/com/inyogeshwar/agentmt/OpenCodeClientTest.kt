package com.inyogeshwar.agentmt

import com.inyogeshwar.agentmt.agent.opencode.OpenCodeClient
import com.inyogeshwar.agentmt.agent.opencode.OpenCodeEvent
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class OpenCodeClientTest {

    private fun startStubServer(handler: (method: String, path: String, body: String) -> Triple<Int, String, String>): ServerSocket {
        val srv = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (!srv.isClosed) {
                val sock = runCatching { srv.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    sock.use { s ->
                        val inp = BufferedInputStream(s.getInputStream())
                        val headerBuf = StringBuilder()
                        var prev4 = 0
                        while (true) {
                            val b = inp.read()
                            if (b == -1) return@use
                            headerBuf.append(b.toChar())
                            prev4 = ((prev4 shl 8) or (b and 0xFF))
                            if (prev4 == 0x0d0a0d0a) break
                        }
                        val lines = headerBuf.toString().split("\r\n")
                        val parts = lines.firstOrNull().orEmpty().split(" ")
                        val method = parts.getOrNull(0) ?: "GET"
                        val rawTarget = parts.getOrNull(1) ?: "/"
                        val path = rawTarget.substringBefore("?")
                        val contentLen = lines.firstOrNull { it.startsWith("Content-Length:", true) }
                            ?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0
                        val bodyBytes = ByteArray(contentLen)
                        var read = 0
                        while (read < contentLen) {
                            val n = inp.read(bodyBytes, read, contentLen - read)
                            if (n <= 0) break
                            read += n
                        }
                        val body = bodyBytes.toString(Charsets.UTF_8)
                        val (code, ct, respBody) = handler(method, path, body)
                        val outBytes = respBody.toByteArray(Charsets.UTF_8)
                        val hdr = "HTTP/1.1 $code OK\r\nContent-Type: $ct\r\nContent-Length: ${outBytes.size}\r\nConnection: close\r\n\r\n"
                        s.getOutputStream().apply {
                            write(hdr.toByteArray(Charsets.UTF_8))
                            write(outBytes)
                            flush()
                        }
                    }
                }
            }
        }
        return srv
    }

    @Test
    fun v2HealthSessionPromptPermissionAndSseWork() = runBlocking {
        val requests = CopyOnWriteArrayList<Pair<String, String>>()
        val srv = startStubServer { method, path, body ->
            requests += "$method $path" to body
            when {
                method == "GET" && path == "/api/info" -> Triple(
                    200,
                    "application/json",
                    """{"version":"2.0.1","pid":123,"urls":["http://127.0.0.1:4096"],"paths":{"tmp":"/tmp"}}"""
                )
                method == "GET" && path == "/api/model" -> Triple(
                    200,
                    "application/json",
                    """{"location":{"directory":"/ws"},"data":[{"id":"deepseek-v4.1-flash-free","modelID":"deepseek-v4.1-flash-free","providerID":"opencode","name":"DeepSeek v4.1 Flash"}]}"""
                )
                method == "POST" && path == "/session" -> Triple(405, "text/plain", "")
                method == "POST" && path == "/api/session" -> Triple(
                    200,
                    "application/json",
                    """{"data":{"id":"ses_v2_123","title":"AgentMT Open"}}"""
                )
                method == "POST" && path == "/api/session/ses_v2_123/agent" -> Triple(200, "application/json", """{"ok":true}""")
                method == "POST" && path == "/api/session/ses_v2_123/model" -> Triple(200, "application/json", """{"ok":true}""")
                method == "POST" && path == "/api/session/ses_v2_123/prompt" -> Triple(200, "application/json", """{"id":"msg_1"}""")
                method == "POST" && path == "/api/session/ses_v2_123/permission/per_1/reply" -> Triple(200, "application/json", """{"ok":true}""")
                method == "POST" && path == "/api/session/ses_v2_123/interrupt" -> Triple(200, "application/json", """{"interrupted":true}""")
                method == "GET" && path == "/api/event" -> {
                    val events = listOf(
                        JSONObject().put("type", "session.text.delta").put("data", JSONObject()
                            .put("sessionID", "ses_v2_123").put("assistantMessageID", "msg_1").put("ordinal", 0).put("delta", "Hello ")),
                        JSONObject().put("type", "session.text.ended").put("data", JSONObject()
                            .put("sessionID", "ses_v2_123").put("assistantMessageID", "msg_1").put("ordinal", 0).put("text", "Hello world")),
                        JSONObject().put("type", "session.tool.input.started").put("data", JSONObject()
                            .put("sessionID", "ses_v2_123").put("assistantMessageID", "msg_1").put("id", "call_1").put("name", "bash")),
                        JSONObject().put("type", "session.tool.called").put("data", JSONObject()
                            .put("sessionID", "ses_v2_123").put("assistantMessageID", "msg_1").put("id", "call_1")
                            .put("input", JSONObject().put("command", "ls"))),
                        JSONObject().put("type", "session.tool.success").put("data", JSONObject()
                            .put("sessionID", "ses_v2_123").put("assistantMessageID", "msg_1").put("id", "call_1")
                            .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", "ok")))),
                        JSONObject().put("type", "permission.asked").put("data", JSONObject()
                            .put("id", "per_1").put("sessionID", "ses_v2_123").put("action", "bash")
                            .put("resources", JSONArray().put("rm -rf /tmp/x")).put("message", "Run bash?")),
                        JSONObject().put("type", "session.usage.updated").put("data", JSONObject()
                            .put("sessionID", "ses_v2_123").put("cost", 0.0)
                            .put("tokens", JSONObject().put("input", 10).put("output", 5).put("reasoning", 0)
                                .put("cache", JSONObject().put("read", 2).put("write", 0)))),
                        JSONObject().put("type", "session.execution.succeeded").put("data", JSONObject()
                            .put("sessionID", "ses_v2_123")),
                    )
                    val sse = events.joinToString("\n\n") { "data: $it" } + "\n\n"
                    Triple(200, "text/event-stream", sse)
                }
                else -> Triple(404, "application/json", """{"error":"not found"}""")
            }
        }
        try {
            val base = "http://127.0.0.1:${srv.localPort}"
            val client = OpenCodeClient()
            val auth = client.basicAuth("secret")

            val h = client.health(base, auth)
            assertTrue(h.healthy)
            assertTrue(h.isV2)
            assertEquals("2.0.1", h.version)

            val models = client.listModels(base, auth, "/ws", isV2 = true)
            assertEquals(1, models.size)
            assertEquals("deepseek-v4.1-flash-free", models[0].modelId)

            val sid = client.createSession(base, auth, "/ws", "Test", "opencode", "deepseek-v4.1-flash-free", "build", isV2 = true)
            assertEquals("ses_v2_123", sid)

            client.sendPromptAsync(base, auth, sid, "/ws", "hi", "opencode", "deepseek-v4.1-flash-free", "build", isV2 = true)
            client.replyPermission(base, auth, sid, "per_1", "once", "/ws", isV2 = true)
            client.abortSession(base, auth, sid, "/ws", isV2 = true)

            val collected = client.streamEvents(base, auth, "/ws", isV2 = true).toList()
            assertTrue(collected.any { it is OpenCodeEvent.TextDelta && it.delta == "Hello " })
            assertTrue(collected.any { it is OpenCodeEvent.TextPart && it.fullText == "Hello world" })
            assertTrue(collected.any { it is OpenCodeEvent.ToolPart && it.tool == "bash" && it.status == "completed" && it.output == "ok" })
            assertTrue(collected.any { it is OpenCodeEvent.PermissionAsked && it.permissionId == "per_1" && it.tool == "bash" })
            assertTrue(collected.any { it is OpenCodeEvent.UsageUpdate && it.input == 10L && it.output == 5L && it.cached == 2L })
            assertTrue(collected.any { it is OpenCodeEvent.SessionIdle && it.sessionId == "ses_v2_123" })

            val permReq = requests.first { it.first == "POST /api/session/ses_v2_123/permission/per_1/reply" }
            assertEquals("once", JSONObject(permReq.second).getString("decision"))
            val promptReq = requests.first { it.first == "POST /api/session/ses_v2_123/prompt" }
            assertEquals("hi", JSONObject(promptReq.second).getString("text"))
        } finally {
            srv.close()
        }
    }

    @Test
    fun htmlSpaPageDoesNotSpoofHealth() = runBlocking {
        val srv = startStubServer { _, _, _ ->
            Triple(200, "text/html", "<!DOCTYPE html><html><body>SPA</body></html>")
        }
        try {
            val client = OpenCodeClient()
            val h = client.health("http://127.0.0.1:${srv.localPort}", client.basicAuth("pw"))
            assertFalse(h.healthy)
        } finally {
            srv.close()
        }
    }
}
