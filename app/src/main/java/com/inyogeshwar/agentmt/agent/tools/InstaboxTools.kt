package com.inyogeshwar.agentmt.agent.tools

import com.inyogeshwar.agentmt.agent.llm.Http
import com.inyogeshwar.agentmt.agent.llm.await
import com.inyogeshwar.agentmt.data.prefs.AppSettings
import com.inyogeshwar.agentmt.data.secure.SecretVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder

private fun Request.Builder.auth(cfg: Instabox.Config) = header("X-API-Key", cfg.key)

/** Optional remote machine for heavy jobs. Nothing is used until the user enables it in Settings. */
object Instabox {
    data class Config(val id: String, val name: String, val key: String, val machine: String, val base: String) {
        val label get() = name.ifBlank { machine }
    }

    /** All configured machines. Legacy single-machine settings are migrated on the fly. */
    fun all(s: AppSettings, vault: SecretVault): List<Config> {
        val out = ArrayList<Config>()
        runCatching {
            val a = org.json.JSONArray(s.instaboxConnections)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val id = o.optString("id")
                val key = vault.get("instabox:$id")?.trim().orEmpty()
                val machine = o.optString("machine").trim()
                if (id.isNotBlank() && machine.isNotBlank() && key.startsWith("ibk_"))
                    out += Config(id, o.optString("name").ifBlank { machine }, key, machine,
                        o.optString("base").ifBlank { "https://api.instabox.sh/v1" }.trimEnd('/'))
            }
        }
        if (out.isEmpty() && s.instaboxEnabled && s.instaboxMachineId.isNotBlank()) {
            val key = vault.get("instabox")?.trim().orEmpty()
            if (key.startsWith("ibk_")) out += Config("legacy", "Instabox", key, s.instaboxMachineId.trim(),
                s.instaboxApiBase.trim().ifEmpty { "https://api.instabox.sh/v1" }.trimEnd('/'))
        }
        return out
    }

    fun current(s: AppSettings, vault: SecretVault): Config? = all(s, vault).let { list ->
        list.firstOrNull { it.id == s.instaboxDefaultId } ?: list.firstOrNull()
    }

    fun resolve(s: AppSettings, vault: SecretVault, name: String?): Config? {
        if (name.isNullOrBlank()) return current(s, vault)
        return all(s, vault).firstOrNull { it.id.equals(name, true) || it.name.equals(name, true) }
            ?: current(s, vault)
    }

    fun url(cfg: Config, suffix: String, vararg query: Pair<String, String>): String {
        val path = "${cfg.base}/machines/${URLEncoder.encode(cfg.machine, "UTF-8")}$suffix"
        if (query.isEmpty()) return path
        return path + "?" + query.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
    }

    suspend fun ping(cfg: Config): String = withContext(Dispatchers.IO) {
        val r = Http.client.newCall(Request.Builder().url("${cfg.base}/machines/${cfg.machine}").auth(cfg).get().build()).await()
        r.use {
            val body = runCatching { it.body?.string().orEmpty() }.getOrDefault("").take(500)
            if (!it.isSuccessful) "HTTP ${it.code}: $body" else "Connected (HTTP ${it.code})"
        }
    }

    suspend fun call(req: Request, maxError: Int = 1500): String {
        val r = Http.client.newCall(req).await()
        return r.use { resp ->
            val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
            if (!resp.isSuccessful) {
                // Translate common API errors into actionable messages (see instabox.sh/docs).
                val code = runCatching { JSONObject(body).optJSONObject("error")?.optString("code").orEmpty() }.getOrDefault("")
                val detail = when (resp.code) {
                    401 -> "API key rejected ($code). Check the key in Settings → Instabox cloud (keys start with ibk_)."
                    403 -> "API key lacks the required scope ($code). It needs machines:write and images:read."
                    404 -> "Machine not found ($code). Check the machine ID in Settings."
                    409 -> "Machine is stopped or paused ($code). The next exec wakes it; retry in a moment."
                    else -> "HTTP ${resp.code} ${code}: ${body.take(maxError)}"
                }
                throw IllegalArgumentException(detail)
            }
            body
        }
    }
}

/** Runs a command on the user's Instabox machine. Only registered when Instabox is enabled. */
class InstaboxExecTool(private val cfg: (String?) -> Instabox.Config?) : Tool {
    override val name = "instabox_exec"
    override val kind = ToolKind.Execute
    override val description = "Run a heavy command on the optional remote Instabox machine (APK builds, Gradle, video rendering, large searches). " +
        "Use only when local Linux is too slow or the user asks for cloud work. The machine runs bash as user 'dev' (HOME /data/home). " +
        "Pass connection=<name> to pick one of several machines. Output is capped. To get a file back, use instabox_fetch."
    override val schema = schema(
        p("command", "string", "Shell command to run on the remote machine"),
        p("connection", "string", "Instabox connection name or id; omit to use the default machine"),
        p("timeout_seconds", "integer", "Max run time, default 120, max 600"),
        p("cwd", "string", "Optional working directory on the remote machine"),
        p("envs", "object", "Optional environment variables as a JSON object"),
        required = listOf("command"))
    override fun target(args: JSONObject) = args.optString("command")
    override fun summary(args: JSONObject) = "Remote: ${target(args).take(70)}"
    override fun preview(args: JSONObject, ctx: ToolContext) = "$ " + args.optString("command")

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult {
        val c = cfg(args.optString("connection").ifBlank { null })
            ?: return ToolResult("No Instabox machine configured. Ask the user to add one in Settings → Instabox cloud.", true)
        val command = args.optString("command").trim()
        if (command.isEmpty()) return ToolResult("command is required", true)
        val timeout = args.optLong("timeout_seconds", 120).coerceIn(1, 600)
        val body = JSONObject().put("cmd", command).put("timeoutSeconds", timeout)
        args.optString("cwd").takeIf { it.isNotBlank() }?.let { body.put("cwd", it) }
        args.optJSONObject("envs")?.let { body.put("envs", it) }
        args.optString("stdin").takeIf { it.isNotBlank() }?.let { body.put("stdin", it) }
        return try {
            val text = Instabox.call(Request.Builder().url(Instabox.url(c, "/exec")).auth(c).post(body.toString().toRequestBody(Http.JSON)).build())
            val o = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
            val out = o.optString("stdout").ifEmpty { "(no stdout)" }
            val err = o.optString("stderr")
            val code = o.optInt("exitCode", -1)
            val flags = listOfNotNull(if (o.optBoolean("timedOut", false)) "timedOut" else null,
                if (o.optBoolean("oomKilled", false)) "oomKilled" else null,
                if (o.optBoolean("truncated", false)) "outputTruncated" else null).joinToString(", ")
            // InstaBox exits 65 when a command succeeded but produced binary output —
            // tell the agent to fetch the file instead of printing gibberish.
            val binaryHint = if (code == 65) "\n\n[output was binary — use instabox_fetch to copy the file back, not stdout]" else ""
            val bodyText = buildString {
                append(out.take(18_000))
                if (err.isNotBlank()) append("\n[stderr]\n").append(err.take(6000))
                append("\n[exit ").append(code).append(if (flags.isEmpty()) "]" else ", $flags]").append(binaryHint)
            }
            ToolResult(bodyText, isError = (code != 0 && code != 65) || o.optBoolean("timedOut", false) || o.optBoolean("oomKilled", false))
        } catch (e: Exception) {
            ToolResult("Instabox exec failed: ${e.message ?: e.javaClass.simpleName}", true)
        }
    }
}

/** Downloads a file from the remote machine into the current project. */
class InstaboxFetchTool(private val cfg: (String?) -> Instabox.Config?) : Tool {
    override val name = "instabox_fetch"
    override val kind = ToolKind.Write
    override val description = "Copy a file from the optional Instabox machine into the current project. Use after instabox_exec builds an APK or renders a video. " +
        "local_path is relative to the project root and may include folders. Max 50 MB."
    override val schema = schema(
        p("connection", "string", "Instabox connection name or id; omit to use the default machine"),
        p("remote_path", "string", "Absolute path on the remote machine"),
        p("local_path", "string", "Destination path inside the project"),
        p("max_mb", "integer", "Maximum size in MB, default 50"),
        required = listOf("remote_path", "local_path"))
    override fun target(args: JSONObject) = args.optString("remote_path")
    override fun summary(args: JSONObject) = "Fetched ${target(args).take(70)} → ${args.optString("local_path")}"

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
        val c = cfg(args.optString("connection").ifBlank { null })
            ?: return@withContext ToolResult("No Instabox machine configured.", true)
        val remote = args.optString("remote_path").trim()
        val local = args.optString("local_path").trim()
        if (remote.isEmpty() || local.isEmpty()) return@withContext ToolResult("remote_path and local_path are required", true)
        val limit = (args.optLong("max_mb", 50).coerceIn(1, 50) * 1024 * 1024).toInt()
        return@withContext try {
            val req = Request.Builder().url(Instabox.url(c, "/files/content", "path" to remote)).auth(c).get().build()
            val r = Http.client.newCall(req).await()
            r.use { resp ->
                if (!resp.isSuccessful) {
                    val e = runCatching { resp.body?.string().orEmpty() }.getOrDefault("").take(1000)
                    return@withContext ToolResult("HTTP ${resp.code}: $e", true)
                }
                val f = ctx.ws.resolve(local)
                f.parentFile?.mkdirs()
                val input = resp.body?.byteStream() ?: return@withContext ToolResult("Empty response", true)
                var n = 0
                input.use { src -> f.outputStream().use { dst ->
                    val buf = ByteArray(32 * 1024)
                    while (n < limit) {
                        val k = src.read(buf, 0, minOf(buf.size, limit - n))
                        if (k < 0) break
                        dst.write(buf, 0, k); n += k
                    }
                } }
                if (n >= limit) {
                    f.delete()
                    return@withContext ToolResult("File is larger than $limit bytes. Increase max_mb or fetch a smaller file.", true)
                }
                ToolResult("Fetched $remote → ${ctx.ws.rel(f)} (${n / 1024} KB)", changedPath = ctx.ws.rel(f))
            }
        } catch (e: Exception) {
            ToolResult("Instabox fetch failed: ${e.message ?: e.javaClass.simpleName}", true)
        }
    }
}

/** Uploads a project file to the remote machine (sources, scripts, assets). */
class InstaboxSendTool(private val cfg: (String?) -> Instabox.Config?) : Tool {
    override val name = "instabox_send"
    override val kind = ToolKind.Write
    override val description = "Upload a file from the current project to the optional Instabox machine, e.g. sources before a remote build. " +
        "remote_path is an absolute path on the machine; parent folders are created."
    override val schema = schema(
        p("connection", "string", "Instabox connection name or id; omit to use the default machine"),
        p("local_path", "string", "File inside the current project"),
        p("remote_path", "string", "Absolute destination path on the remote machine"),
        required = listOf("local_path", "remote_path"))
    override fun target(args: JSONObject) = args.optString("local_path")
    override fun summary(args: JSONObject) = "Sent ${target(args).take(60)} → ${args.optString("remote_path")}"

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
        val c = cfg(args.optString("connection").ifBlank { null })
            ?: return@withContext ToolResult("No Instabox machine configured.", true)
        val local = args.optString("local_path").trim()
        val remote = args.optString("remote_path").trim()
        if (local.isEmpty() || remote.isEmpty()) return@withContext ToolResult("local_path and remote_path are required", true)
        return@withContext try {
            val f = ctx.ws.resolve(local)
            if (!f.isFile) return@withContext ToolResult("File not found: $local", true)
            val bytes = f.readBytes()
            val url = Instabox.url(c, "/files", "path" to remote, "parents" to "true")
            val req = Request.Builder().url(url).auth(c)
                .put(bytes.toRequestBody("application/octet-stream".toMediaType())).build()
            val text = Instabox.call(req)
            ToolResult("Uploaded ${ctx.ws.rel(f)} → $remote (${bytes.size / 1024} KB). ${text.take(300)}",
                changedPath = ctx.ws.rel(f))
        } catch (e: Exception) {
            ToolResult("Instabox send failed: ${e.message ?: e.javaClass.simpleName}", true)
        }
    }
}
