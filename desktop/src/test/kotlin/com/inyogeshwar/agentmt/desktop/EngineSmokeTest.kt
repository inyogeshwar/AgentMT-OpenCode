package com.inyogeshwar.agentmt.desktop

import com.inyogeshwar.agentmt.data.db.ProviderEntity
import com.inyogeshwar.agentmt.data.prefs.ApprovalMode
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

/**
 * Headless end-to-end check of the desktop wiring: Room on the bundled SQLite driver, the encrypted secret file, JSON
 * settings, AgentEngine streaming from a fake OpenAI-compatible server, ToolGate, approvals (auto) and run_command
 * through the machine's own shell.
 */
class EngineSmokeTest {
    @Test
    fun agentRunsACommandAndAnswers() = runBlocking {
        val home = Files.createTempDirectory("agentmt-smoke").toFile()
        val calls = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { ex ->
            val body = ex.requestBody.readBytes().decodeToString()
            val n = calls.incrementAndGet()
            val sse = if (n == 1) {
                assertTrue("run_command offered", body.contains("\"run_command\""))
                val args = org.json.JSONObject().put("command", "echo smoke-ok").toString()
                val call = org.json.JSONObject().put("index", 0).put("id", "call_1").put("type", "function")
                    .put("function", org.json.JSONObject().put("name", "run_command").put("arguments", args))
                listOf(
                    org.json.JSONObject().put("choices", org.json.JSONArray().put(org.json.JSONObject().put("index", 0)
                        .put("delta", org.json.JSONObject().put("tool_calls", org.json.JSONArray().put(call))))),
                    org.json.JSONObject().put("choices", org.json.JSONArray().put(org.json.JSONObject().put("index", 0)
                        .put("delta", org.json.JSONObject()).put("finish_reason", "tool_calls"))),
                )
            } else {
                assertTrue("tool output sent back", body.contains("smoke-ok"))
                listOf(
                    org.json.JSONObject().put("choices", org.json.JSONArray().put(org.json.JSONObject().put("index", 0)
                        .put("delta", org.json.JSONObject().put("content", "All done.")))),
                    org.json.JSONObject().put("choices", org.json.JSONArray().put(org.json.JSONObject().put("index", 0)
                        .put("delta", org.json.JSONObject()).put("finish_reason", "stop"))),
                )
            }
            val text = sse.joinToString("") { "data: $it\n\n" } + "data: [DONE]\n\n"
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, 0)
            ex.responseBody.use { it.write(text.toByteArray()) }
        }
        server.start()
        try {
            val c = DesktopContainer(home)
            c.settings.update { it.copy(approvalMode = ApprovalMode.AutoAll) }
            val base = "http://127.0.0.1:${server.address.port}/v1"
            c.db.providers().upsert(ProviderEntity("fake", "Fake", "openai", base, "fake-model", "fake-model"))
            com.inyogeshwar.agentmt.feature.providers.ProviderOps.addKey(c, "fake", "Main", "sk-test-1234567890")
            c.settings.update { it.copy(defaultProviderId = "fake", defaultModelId = "fake-model") }
            val project = c.openProject(File(home, "proj").apply { mkdirs() }.path, "Smoke")
            val sid = c.newSession(project.id)
            c.engine.send(sid, "Please run the command echo smoke-ok in the shell and tell me the output")
            withTimeout(60_000) {
                c.engine.live.first { it[sid]?.running == true }
                c.engine.live.first { it[sid]?.running == false }
            }
            val rows = c.db.messages().list(sid)
            val tool = rows.firstOrNull { it.role == "tool" }
            assertEquals("error: ${c.engine.live.value[sid]?.error}", null, c.engine.live.value[sid]?.error)
            assertTrue("tool row: ${rows.map { it.role + ":" + it.text.take(80) }}", tool?.text?.contains("smoke-ok") == true)
            assertEquals("ok", tool?.status)
            assertEquals("All done.", rows.last { it.role == "assistant" }.text)
            assertEquals(2, calls.get())
            // Secrets are encrypted at rest, settings are JSON.
            assertTrue(File(home, "vault.bin").isFile)
            assertTrue(!File(home, "vault.bin").readBytes().decodeToString().contains("sk-test-1234567890"))
            assertTrue(File(home, "settings.json").readText().contains("AutoAll"))
            c.db.close()
        } finally {
            server.stop(0)
            home.deleteRecursively()
        }
    }
}
