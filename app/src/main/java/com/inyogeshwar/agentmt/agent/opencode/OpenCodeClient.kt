package com.inyogeshwar.agentmt.agent.opencode

import com.inyogeshwar.agentmt.agent.llm.Http
import com.inyogeshwar.agentmt.agent.llm.await
import com.inyogeshwar.agentmt.agent.llm.forEachSseCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

data class OpenCodeHealth(val healthy: Boolean, val version: String = "")

data class OpenCodeProviderModel(
    val providerId: String,
    val providerName: String,
    val modelId: String,
    val modelName: String,
    val free: Boolean = false,
)

sealed interface OpenCodeEvent {
    data class TextPart(val sessionId: String, val messageId: String, val partId: String, val fullText: String, val delta: String) : OpenCodeEvent
    data class ReasoningPart(val sessionId: String, val messageId: String, val partId: String, val fullText: String, val delta: String) : OpenCodeEvent
    data class ToolPart(
        val sessionId: String,
        val messageId: String,
        val callId: String,
        val tool: String,
        val status: String, // pending | running | completed | error
        val inputJson: String,
        val output: String?,
        val title: String?,
    ) : OpenCodeEvent
    data class PermissionAsked(
        val sessionId: String,
        val permissionId: String,
        val title: String,
        val tool: String,
        val pattern: String,
    ) : OpenCodeEvent
    data class UsageUpdate(val sessionId: String, val input: Long, val output: Long, val cached: Long, val modelId: String?) : OpenCodeEvent
    data class SessionIdle(val sessionId: String) : OpenCodeEvent
    data class SessionError(val sessionId: String, val message: String) : OpenCodeEvent
}

/**
 * OkHttp HTTP + SSE client for `opencode serve` (OpenCode Server REST API).
 * Talks to localhost `http://127.0.0.1:<port>` with HTTP Basic auth (`opencode:<OPENCODE_PASSWORD>`).
 */
class OpenCodeClient {
    fun basicAuth(password: String): String = Credentials.basic("opencode", password)

    private fun reqBuilder(url: String, auth: String): Request.Builder =
        Request.Builder().url(url).header("Authorization", auth).header("Accept", "application/json")

    private fun dirQuery(directory: String?): String =
        if (directory.isNullOrBlank()) "" else "?directory=" + URLEncoder.encode(directory, "UTF-8")

    suspend fun health(baseUrl: String, auth: String): OpenCodeHealth = withContext(Dispatchers.IO) {
        runCatching {
            Http.client.newCall(reqBuilder("${baseUrl.trimEnd('/')}/global/health", auth).get().build()).await().use { r ->
                if (!r.isSuccessful) return@use OpenCodeHealth(false)
                val o = runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrDefault(JSONObject())
                OpenCodeHealth(o.optBoolean("healthy", true), o.optString("version", ""))
            }
        }.getOrElse { OpenCodeHealth(false) }
    }

    suspend fun listModels(baseUrl: String, auth: String, directory: String? = null): List<OpenCodeProviderModel> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${baseUrl.trimEnd('/')}/provider${dirQuery(directory)}"
            Http.client.newCall(reqBuilder(url, auth).get().build()).await().use { r ->
                if (!r.isSuccessful) return@use emptyList()
                val raw = r.body?.string().orEmpty()
                val root = runCatching { JSONObject(raw) }.getOrNull() ?: return@use emptyList()
                val allArr = root.optJSONArray("all") ?: root.optJSONArray("providers") ?: JSONArray()
                val connected = HashSet<String>().apply {
                    root.optJSONArray("connected")?.let { a -> for (i in 0 until a.length()) add(a.optString(i)) }
                }
                val out = ArrayList<OpenCodeProviderModel>()
                for (i in 0 until allArr.length()) {
                    val p = allArr.optJSONObject(i) ?: continue
                    val pid = p.optString("id")
                    if (connected.isNotEmpty() && pid !in connected && pid != "opencode") continue
                    val pname = p.optString("name", pid)
                    val modelsObj = p.optJSONObject("models") ?: continue
                    val keys = modelsObj.keys()
                    while (keys.hasNext()) {
                        val mid = keys.next()
                        val m = modelsObj.optJSONObject(mid) ?: JSONObject()
                        val cost = m.optJSONObject("cost")
                        val free = cost != null && cost.optDouble("input", 1.0) == 0.0 && cost.optDouble("output", 1.0) == 0.0
                        out += OpenCodeProviderModel(pid, pname, mid, m.optString("name", mid), free || mid.contains("free", true))
                    }
                }
                out
            }
        }.getOrDefault(emptyList())
    }

    suspend fun createSession(baseUrl: String, auth: String, directory: String, title: String? = null): String = withContext(Dispatchers.IO) {
        val body = JSONObject().apply { if (!title.isNullOrBlank()) put("title", title) }
        val url = "${baseUrl.trimEnd('/')}/session${dirQuery(directory)}"
        val req = reqBuilder(url, auth).post(body.toString().toRequestBody(Http.JSON)).build()
        Http.client.newCall(req).await().use { r ->
            val raw = r.body?.string().orEmpty()
            if (!r.isSuccessful) error("OpenCode create session failed (HTTP ${r.code}): ${raw.take(300)}")
            JSONObject(raw).optString("id").ifBlank { error("OpenCode returned empty session id") }
        }
    }

    suspend fun sendPromptAsync(
        baseUrl: String,
        auth: String,
        ocSessionId: String,
        directory: String,
        text: String,
        providerId: String?,
        modelId: String?,
        agentMode: String = "build",
        variant: String? = null,
    ) = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("agent", agentMode)
            if (!providerId.isNullOrBlank() && !modelId.isNullOrBlank()) {
                put("model", JSONObject().put("providerID", providerId).put("modelID", modelId))
            }
            if (!variant.isNullOrBlank() && variant != "auto" && variant != "off") {
                put("variant", variant)
            }
            put("parts", JSONArray().put(JSONObject().put("type", "text").put("text", text)))
        }
        val url = "${baseUrl.trimEnd('/')}/session/$ocSessionId/prompt_async${dirQuery(directory)}"
        val req = reqBuilder(url, auth).post(body.toString().toRequestBody(Http.JSON)).build()
        Http.client.newCall(req).await().use { r ->
            if (!r.isSuccessful) {
                val raw = runCatching { r.body?.string().orEmpty() }.getOrDefault("")
                error("OpenCode prompt failed (HTTP ${r.code}): ${raw.take(300)}")
            }
        }
    }

    suspend fun abortSession(baseUrl: String, auth: String, ocSessionId: String, directory: String? = null) = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${baseUrl.trimEnd('/')}/session/$ocSessionId/abort${dirQuery(directory)}"
            val req = reqBuilder(url, auth).post("{}".toRequestBody(Http.JSON)).build()
            Http.client.newCall(req).await().close()
        }
    }

    suspend fun replyPermission(
        baseUrl: String,
        auth: String,
        ocSessionId: String,
        permissionId: String,
        response: String, // "once" | "always" | "reject"
        directory: String? = null,
    ) = withContext(Dispatchers.IO) {
        val body = JSONObject().put("response", response)
        val url = "${baseUrl.trimEnd('/')}/session/$ocSessionId/permissions/$permissionId${dirQuery(directory)}"
        val req = reqBuilder(url, auth).post(body.toString().toRequestBody(Http.JSON)).build()
        Http.client.newCall(req).await().use { r ->
            if (!r.isSuccessful) {
                val raw = runCatching { r.body?.string().orEmpty() }.getOrDefault("")
                error("Permission reply failed (HTTP ${r.code}): ${raw.take(200)}")
            }
        }
    }

    fun streamEvents(baseUrl: String, auth: String, directory: String): Flow<OpenCodeEvent> = flow {
        val url = "${baseUrl.trimEnd('/')}/event${dirQuery(directory)}"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", auth)
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-cache")
            .get()
            .build()
        Http.client.newCall(req).await().use { r ->
            if (!r.isSuccessful) error("OpenCode event stream failed (HTTP ${r.code})")
            r.forEachSseCancellable { eventName, data ->
                currentCoroutineContext().ensureActive()
                val root = runCatching { JSONObject(data) }.getOrNull() ?: return@forEachSseCancellable
                val payload = root.optJSONObject("payload") ?: root
                val type = payload.optString("type").ifBlank { eventName.orEmpty() }
                val props = payload.optJSONObject("properties") ?: payload
                when (type) {
                    "message.part.updated" -> {
                        val part = props.optJSONObject("part") ?: return@forEachSseCancellable
                        val sid = part.optString("sessionID").ifBlank { props.optString("sessionID") }
                        val mid = part.optString("messageID")
                        val pid = part.optString("id")
                        val delta = props.optString("delta")
                        when (part.optString("type")) {
                            "text" -> emit(OpenCodeEvent.TextPart(sid, mid, pid, part.optString("text"), delta))
                            "reasoning" -> emit(OpenCodeEvent.ReasoningPart(sid, mid, pid, part.optString("text"), delta))
                            "tool" -> {
                                val st = part.optJSONObject("state") ?: JSONObject()
                                val input = st.optJSONObject("input")?.toString() ?: "{}"
                                val out = st.optString("output").takeIf { st.has("output") }
                                    ?: st.optString("error").takeIf { st.has("error") }
                                emit(
                                    OpenCodeEvent.ToolPart(
                                        sessionId = sid,
                                        messageId = mid,
                                        callId = part.optString("callID").ifBlank { pid },
                                        tool = part.optString("tool"),
                                        status = st.optString("status", "running"),
                                        inputJson = input,
                                        output = out,
                                        title = st.optString("title").takeIf { it.isNotBlank() },
                                    )
                                )
                            }
                        }
                    }
                    "message.updated" -> {
                        val info = props.optJSONObject("info") ?: return@forEachSseCancellable
                        if (info.optString("role") == "assistant") {
                            val tokens = info.optJSONObject("tokens")
                            if (tokens != null) {
                                val cache = tokens.optJSONObject("cache")?.optLong("read", 0L) ?: 0L
                                emit(
                                    OpenCodeEvent.UsageUpdate(
                                        sessionId = info.optString("sessionID"),
                                        input = tokens.optLong("input", 0L),
                                        output = tokens.optLong("output", 0L),
                                        cached = cache,
                                        modelId = info.optString("modelID").takeIf { it.isNotBlank() },
                                    )
                                )
                            }
                        }
                    }
                    "permission.updated" -> {
                        val sid = props.optString("sessionID")
                        val pid = props.optString("id")
                        val title = props.optString("title").ifBlank { props.optString("type", "Permission") }
                        val meta = props.optJSONObject("metadata") ?: JSONObject()
                        val pat = props.optString("pattern").ifBlank { meta.toString() }
                        emit(OpenCodeEvent.PermissionAsked(sid, pid, title, props.optString("type", "bash"), pat))
                    }
                    "session.idle" -> {
                        val sid = props.optString("sessionID")
                        if (sid.isNotBlank()) emit(OpenCodeEvent.SessionIdle(sid))
                    }
                    "session.error" -> {
                        val sid = props.optString("sessionID")
                        val errObj = props.optJSONObject("error")
                        val msg = errObj?.optJSONObject("data")?.optString("message")
                            ?: errObj?.optString("name")
                            ?: props.optString("message", "OpenCode session error")
                        emit(OpenCodeEvent.SessionError(sid, msg))
                    }
                }
            }
        }
    }.flowOn(Dispatchers.IO)
}
