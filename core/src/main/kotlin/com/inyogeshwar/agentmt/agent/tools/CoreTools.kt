package com.inyogeshwar.agentmt.agent.tools

import com.inyogeshwar.agentmt.agent.llm.Http
import com.inyogeshwar.agentmt.agent.llm.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

// Portable tools shared by Android and desktop: web_fetch, load_skill, update_todos.

class WebFetchTool(
    private val vault: com.inyogeshwar.agentmt.data.secure.SecretStore,
    private val userAgent: String = "AgentMT/0.9.8 (Android)",
) : Tool {
    override val name = "web_fetch"
    override val kind = ToolKind.Network
    override val description = "Fetch a public http(s) URL and return readable text (HTML is converted to plain text, JSON/XML kept as is). " +
        "Only public hosts are allowed — localhost, private/LAN, link-local and cloud metadata addresses are blocked (SSRF protection). " +
        "Reads at most 2 MB and returns at most 40 KB; redirects are re-validated. If a Jina Reader API key is configured, pages are fetched as clean Markdown through that API. For signed-in pages use the browser tools."
    override val schema = schema(p("url", "string", "http(s) URL"), required = listOf("url"))
    override fun target(args: JSONObject) = args.optString("url")
    override fun summary(args: JSONObject) = "Fetched ${target(args)}"
    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult {
        val url = args.optString("url").trim()
        val safeUrl = try {
            com.inyogeshwar.agentmt.agent.llm.SafeFetch.validate(url)
        } catch (e: com.inyogeshwar.agentmt.agent.llm.SafeFetch.UnsafeUrl) {
            return ToolResult("Blocked: ${e.message}", true)
        } catch (e: Exception) {
            return ToolResult("Invalid URL: ${e.message ?: e.javaClass.simpleName}", true)
        }
        val jina = vault.get("jina")?.trim()
        val fetchUrl = if (jina.isNullOrBlank()) safeUrl else "https://r.jina.ai/$safeUrl"
        val r = try {
            com.inyogeshwar.agentmt.agent.llm.SafeFetch.client.newCall(Http.get(fetchUrl, mapOf(
                "User-Agent" to userAgent,
                *if (jina.isNullOrBlank()) emptyArray() else arrayOf("Authorization" to "Bearer $jina", "X-Return-Format" to "markdown"),
                "Accept" to "text/html,application/xhtml+xml,application/json,text/plain,application/xml;q=0.9,*/*;q=0.5",
                "Accept-Language" to "en,*;q=0.5",
            ))).await()
        } catch (e: com.inyogeshwar.agentmt.agent.llm.SafeFetch.UnsafeUrl) {
            return ToolResult("Blocked: ${e.message}", true)
        } catch (e: Exception) {
            return ToolResult("Fetch failed: ${e.message ?: e.javaClass.simpleName}", true)
        }
        return r.use { resp ->
            if (!resp.isSuccessful) return ToolResult("HTTP ${resp.code} ${resp.message}", true)
            val bytes = withContext(Dispatchers.IO) {
                val input = resp.body?.byteStream() ?: return@withContext ByteArray(0)
                val out = java.io.ByteArrayOutputStream(64 * 1024)
                val buf = ByteArray(32 * 1024)
                var total = 0
                while (total < 2_000_000) {
                    val n = input.read(buf, 0, minOf(buf.size, 2_000_000 - total))
                    if (n < 0) break
                    out.write(buf, 0, n); total += n
                }
                out.toByteArray()
            }
            if (bytes.isEmpty()) return ToolResult("The server returned an empty body.", true)
            if (bytes.any { it == 0.toByte() }) return ToolResult(
                "The response is binary (${resp.header("Content-Type").orEmpty().ifBlank { "unknown type" }}, ${bytes.size} bytes). " +
                    "Use the Linux environment (curl/wget) or browser tools for binary files.", true)
            val charset = resp.body?.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            val body = String(bytes, charset)
            val type = resp.header("Content-Type").orEmpty().lowercase()
            val text = if (type.contains("html") || body.trimStart().startsWith("<!doctype html", true) || body.trimStart().startsWith("<html", true))
                htmlToText(body) else body
            val clipped = text.take(40_000)
            ToolResult(clipped + if (text.length > clipped.length) "\n… truncated (${text.length} chars; fetch a smaller page or use search)" else "")
        }
    }
}

class SkillTool : Tool {
    override val name = "load_skill"
    override val kind = ToolKind.Read
    override val description = "Load the full instructions of a skill by name. Available skills are listed in the system prompt. " +
        "Pass file to read a supporting file inside the skill folder (paths are listed when the skill loads)."
    override val schema = schema(p("name", "string", "Skill name"), p("file", "string", "Optional supporting file path inside the skill"), required = listOf("name"))
    override fun target(args: JSONObject) = args.optString("name")
    override fun summary(args: JSONObject) = "Loaded skill ${target(args)}"
    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult {
        val s = ctx.skills.find(args.optString("name")) ?: return ToolResult("No skill named ${args.optString("name")}", true)
        val file = args.optString("file").trim()
        if (file.isNotEmpty()) return ctx.skills.supportingFile(s, file)?.let { ToolResult(it.take(60_000)) } ?: ToolResult("No file $file in ${s.name}", true)
        val extra = ctx.skills.supportingFiles(s).takeIf { it.isNotEmpty() }?.let { "\n\n---\nSupporting files (load with file=…):\n" + it.joinToString("\n") { f -> "- $f" } } ?: ""
        return ToolResult(ctx.skills.content(s) + extra)
    }
}

/** Lets the model keep a visible checklist for the task. */
class TodoTool : Tool {
    override val name = "update_todos"
    override val kind = ToolKind.Read
    override val description = "Replace the task checklist shown to the user. Send the full list every time. status: pending | in_progress | blocked | done."
    override val schema: JSONObject = JSONObject("""{"type":"object","properties":{"todos":{"type":"array","items":{"type":"object","properties":{"content":{"type":"string"},"status":{"type":"string","enum":["pending","in_progress","blocked","done"]}},"required":["content","status"]}}},"required":["todos"]}""")
    override fun target(args: JSONObject) = "checklist"
    override fun summary(args: JSONObject): String {
        val a = args.optJSONArray("todos") ?: return "Updated checklist"
        val items = (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            .filter { it.optString("content").isNotBlank() }
        val done = items.count { normalizeTodoStatus(it.optString("status")) == "done" }
        val blocked = items.count { normalizeTodoStatus(it.optString("status")) == "blocked" }
        val extra = if (blocked > 0) " · $blocked blocked" else ""
        return "Checklist $done/${items.size} done$extra"
    }
    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult {
        val a = args.optJSONArray("todos") ?: return ToolResult("todos must be an array", true)
        val clean = org.json.JSONArray()
        for (i in 0 until minOf(a.length(), 50)) {
            val o = a.optJSONObject(i) ?: continue
            val text = o.optString("content").trim().take(200)
            if (text.isEmpty()) continue
            clean.put(JSONObject().put("content", text).put("status", normalizeTodoStatus(o.optString("status"))))
        }
        ctx.onTodos(clean.toString())
        val done = (0 until clean.length()).count { clean.getJSONObject(it).optString("status") == "done" }
        return ToolResult("Checklist saved ($done/${clean.length()} done).")
    }

    companion object {
        fun normalizeTodoStatus(raw: String): String = when (raw.trim().lowercase()) {
            "in_progress", "active", "doing", "running" -> "in_progress"
            "done", "completed", "complete" -> "done"
            "blocked", "stuck", "error" -> "blocked"
            else -> "pending"
        }
    }
}

fun htmlToText(html: String): String = html
    .replace(Regex("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1>"), " ")
    .replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</li>|</h[1-6]>|</tr>"), "\n")
    .replace(Regex("(?i)<li[^>]*>"), "• ")
    .replace(Regex("<[^>]+>"), " ")
    .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
    .replace(Regex("[ \\t]+"), " ")
    .replace(Regex("\\n\\s*\\n+"), "\n\n")
    .trim()


