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

data class OpenCodeHealth(val healthy: Boolean, val version: String = "", val isV2: Boolean = true)

data class OpenCodeProviderModel(
    val providerId: String,
    val providerName: String,
    val modelId: String,
    val modelName: String,
    val free: Boolean = false,
)

sealed interface OpenCodeEvent {
    data class TextPart(val sessionId: String, val messageId: String, val partId: String, val fullText: String, val delta: String) : OpenCodeEvent
    data class TextDelta(val sessionId: String, val messageId: String, val partId: String, val delta: String) : OpenCodeEvent
    data class ReasoningPart(val sessionId: String, val messageId: String, val partId: String, val fullText: String, val delta: String) : OpenCodeEvent
    data class ReasoningDelta(val sessionId: String, val messageId: String, val partId: String, val delta: String) : OpenCodeEvent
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
 * OkHttp HTTP + SSE client for `opencode serve`.
 * Supports both OpenCode v2 (`/api/...` OpenAPI 3.1 + V2Event SSE) and v1 legacy (`/session`, `/event`).
 */
class OpenCodeClient {
    fun basicAuth(password: String): String = Credentials.basic("opencode", password)

    private fun reqBuilder(url: String, auth: String): Request.Builder =
        Request.Builder().url(url).header("Authorization", auth).header("Accept", "application/json")

    private fun dirQueryV1(directory: String?): String =
        if (directory.isNullOrBlank()) "" else "?directory=" + URLEncoder.encode(directory, "UTF-8")

    private fun dirQueryV2(directory: String?): String =
        if (directory.isNullOrBlank()) "" else "?location%5Bdirectory%5D=" + URLEncoder.encode(directory, "UTF-8")

    suspend fun health(baseUrl: String, auth: String): OpenCodeHealth = withContext(Dispatchers.IO) {
        val base = baseUrl.trimEnd('/')
        // 1. OpenCode v2: GET /api/info (require valid JSON ServerInfo so SPA HTML doesn't spoof healthy)
        runCatching {
            Http.client.newCall(reqBuilder("$base/api/info", auth).get().build()).await().use { r ->
                if (r.isSuccessful) {
                    val raw = r.body?.string().orEmpty()
                    val o = runCatching { JSONObject(raw) }.getOrNull()
                    if (o != null && o.has("version") && (o.has("paths") || o.has("pid"))) {
                        return@withContext OpenCodeHealth(true, o.optString("version", ""), isV2 = true)
                    }
                }
            }
        }
        // 2. OpenCode v1 fallback: GET /global/health (must explicitly contain JSON healthy=true)
        runCatching {
            Http.client.newCall(reqBuilder("$base/global/health", auth).get().build()).await().use { r ->
                if (!r.isSuccessful) return@use OpenCodeHealth(false)
                val raw = r.body?.string().orEmpty()
                val o = runCatching { JSONObject(raw) }.getOrNull() ?: return@use OpenCodeHealth(false)
                if (!o.optBoolean("healthy", false)) return@use OpenCodeHealth(false)
                OpenCodeHealth(true, o.optString("version", ""), isV2 = false)
            }
        }.getOrElse { OpenCodeHealth(false) }
    }

    suspend fun connectIntegrationKey(baseUrl: String, auth: String, integrationId: String, key: String) = withContext(Dispatchers.IO) {
        if (key.isBlank()) return@withContext
        runCatching {
            val base = baseUrl.trimEnd('/')
            val body = JSONObject().put("key", key).toString().toRequestBody(Http.JSON)
            val req = reqBuilder("$base/api/integration/${URLEncoder.encode(integrationId, "UTF-8")}/connect/key", auth)
                .post(body).build()
            Http.client.newCall(req).await().close()
        }
    }

    suspend fun listModels(
        baseUrl: String,
        auth: String,
        directory: String? = null,
        isV2: Boolean = true,
    ): List<OpenCodeProviderModel> = withContext(Dispatchers.IO) {
        val base = baseUrl.trimEnd('/')
        if (isV2) {
            val v2Models = runCatching {
                val url = "$base/api/model${dirQueryV2(directory)}"
                Http.client.newCall(reqBuilder(url, auth).get().build()).await().use { r ->
                    if (!r.isSuccessful) return@use emptyList<OpenCodeProviderModel>()
                    val raw = r.body?.string().orEmpty()
                    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return@use emptyList<OpenCodeProviderModel>()
                    val data = root.optJSONArray("data") ?: return@use emptyList<OpenCodeProviderModel>()
                    val out = ArrayList<OpenCodeProviderModel>()
                    for (i in 0 until data.length()) {
                        val m = data.optJSONObject(i) ?: continue
                        val pid = m.optString("providerID")
                        if (pid.isBlank()) continue
                        val id = m.optString("id").ifBlank { m.optString("modelID") }
                        if (id.isBlank()) continue
                        val name = m.optString("name", id)
                        out += OpenCodeProviderModel(pid, pid, id, name, id.contains("free", true) || name.contains("free", true))
                    }
                    out
                }
            }.getOrDefault(emptyList())
            if (v2Models.isNotEmpty()) return@withContext v2Models
        }
        runCatching {
            val url = "$base/provider${dirQueryV1(directory)}"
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

    suspend fun createSession(
        baseUrl: String,
        auth: String,
        directory: String,
        title: String? = null,
        providerId: String? = null,
        modelId: String? = null,
        agentMode: String? = null,
        isV2: Boolean = true,
    ): String = withContext(Dispatchers.IO) {
        val base = baseUrl.trimEnd('/')
        if (isV2) {
            val res = tryCreateSessionV2(base, auth, directory, title, providerId, modelId, agentMode)
            if (res != null) return@withContext res
            // Fallback to v1 if /api/session was not found (404/405)
            return@withContext createSessionV1(base, auth, directory, title)
        }
        val v1Body = JSONObject().apply { if (!title.isNullOrBlank()) put("title", title) }
        val v1Req = reqBuilder("$base/session${dirQueryV1(directory)}", auth)
            .post(v1Body.toString().toRequestBody(Http.JSON)).build()
        Http.client.newCall(v1Req).await().use { r ->
            if (r.code == 404 || r.code == 405) {
                val res = tryCreateSessionV2(base, auth, directory, title, providerId, modelId, agentMode)
                if (res != null) return@withContext res
            }
            val raw = r.body?.string().orEmpty()
            if (!r.isSuccessful) error("OpenCode create session failed (HTTP ${r.code}): ${raw.take(300)}")
            parseSessionId(raw)
        }
    }

    private suspend fun tryCreateSessionV2(
        base: String,
        auth: String,
        directory: String,
        title: String?,
        providerId: String?,
        modelId: String?,
        agentMode: String?,
    ): String? {
        val body = JSONObject().apply {
            if (!title.isNullOrBlank()) put("title", title)
            if (!agentMode.isNullOrBlank()) put("agent", agentMode)
            if (directory.isNotBlank()) put("location", JSONObject().put("directory", directory))
            if (!providerId.isNullOrBlank() && !modelId.isNullOrBlank()) {
                put("model", JSONObject().put("id", modelId).put("providerID", providerId))
            }
        }
        val req = reqBuilder("$base/api/session", auth).post(body.toString().toRequestBody(Http.JSON)).build()
        Http.client.newCall(req).await().use { r ->
            if (r.code == 404 || r.code == 405) return null
            if (r.isSuccessful) return parseSessionId(r.body?.string().orEmpty())
            val raw = r.body?.string().orEmpty()
            // Retry without model/agent if server rejects unknown model or agent before catalog sync
            if (r.code == 400 || r.code == 404) {
                val minimal = JSONObject().apply {
                    if (!title.isNullOrBlank()) put("title", title)
                    if (directory.isNotBlank()) put("location", JSONObject().put("directory", directory))
                }
                val req2 = reqBuilder("$base/api/session", auth).post(minimal.toString().toRequestBody(Http.JSON)).build()
                Http.client.newCall(req2).await().use { r2 ->
                    val raw2 = r2.body?.string().orEmpty()
                    if (r2.isSuccessful) return parseSessionId(raw2)
                    error("OpenCode create session failed (HTTP ${r2.code}): ${raw2.take(300)}")
                }
            }
            error("OpenCode create session failed (HTTP ${r.code}): ${raw.take(300)}")
        }
    }

    private suspend fun createSessionV1(base: String, auth: String, directory: String, title: String?): String {
        val body = JSONObject().apply { if (!title.isNullOrBlank()) put("title", title) }
        val req = reqBuilder("$base/session${dirQueryV1(directory)}", auth).post(body.toString().toRequestBody(Http.JSON)).build()
        Http.client.newCall(req).await().use { r ->
            val raw = r.body?.string().orEmpty()
            if (!r.isSuccessful) error("OpenCode create session failed (HTTP ${r.code}): ${raw.take(300)}")
            return parseSessionId(raw)
        }
    }

    private fun parseSessionId(raw: String): String {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: error("OpenCode returned non-JSON session payload")
        val id = o.optJSONObject("data")?.optString("id")?.takeIf { it.isNotBlank() } ?: o.optString("id")
        return id.ifBlank { error("OpenCode returned empty session id") }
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
        isV2: Boolean = true,
    ) = withContext(Dispatchers.IO) {
        val base = baseUrl.trimEnd('/')
        if (isV2) {
            // Update session agent & model cleanly before prompting (best-effort)
            runCatching {
                val aBody = JSONObject().put("agent", agentMode).toString().toRequestBody(Http.JSON)
                Http.client.newCall(reqBuilder("$base/api/session/$ocSessionId/agent", auth).post(aBody).build()).await().close()
            }
            if (!providerId.isNullOrBlank() && !modelId.isNullOrBlank()) {
                runCatching {
                    val mRef = JSONObject().put("id", modelId).put("providerID", providerId).apply {
                        if (!variant.isNullOrBlank() && variant != "auto" && variant != "off") put("variant", variant)
                    }
                    val mBody = JSONObject().put("model", mRef).toString().toRequestBody(Http.JSON)
                    Http.client.newCall(reqBuilder("$base/api/session/$ocSessionId/model", auth).post(mBody).build()).await().use { mr ->
                        if (!mr.isSuccessful && mRef.has("variant")) {
                            mRef.remove("variant")
                            val mBody2 = JSONObject().put("model", mRef).toString().toRequestBody(Http.JSON)
                            Http.client.newCall(reqBuilder("$base/api/session/$ocSessionId/model", auth).post(mBody2).build()).await().close()
                        }
                    }
                }
            }
            val body = JSONObject().put("text", text)
            val req = reqBuilder("$base/api/session/$ocSessionId/prompt", auth)
                .post(body.toString().toRequestBody(Http.JSON)).build()
            Http.client.newCall(req).await().use { r ->
                if (r.code == 404 || r.code == 405) {
                    sendPromptAsyncV1(base, auth, ocSessionId, directory, text, providerId, modelId, agentMode, variant)
                    return@withContext
                }
                if (!r.isSuccessful) {
                    val raw = runCatching { r.body?.string().orEmpty() }.getOrDefault("")
                    error("OpenCode prompt failed (HTTP ${r.code}): ${raw.take(300)}")
                }
            }
            return@withContext
        }
        sendPromptAsyncV1(base, auth, ocSessionId, directory, text, providerId, modelId, agentMode, variant)
    }

    private suspend fun sendPromptAsyncV1(
        base: String,
        auth: String,
        ocSessionId: String,
        directory: String,
        text: String,
        providerId: String?,
        modelId: String?,
        agentMode: String,
        variant: String?,
    ) {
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
        val url = "$base/session/$ocSessionId/prompt_async${dirQueryV1(directory)}"
        val req = reqBuilder(url, auth).post(body.toString().toRequestBody(Http.JSON)).build()
        Http.client.newCall(req).await().use { r ->
            if (!r.isSuccessful) {
                val raw = runCatching { r.body?.string().orEmpty() }.getOrDefault("")
                error("OpenCode prompt failed (HTTP ${r.code}): ${raw.take(300)}")
            }
        }
    }

    suspend fun abortSession(baseUrl: String, auth: String, ocSessionId: String, directory: String? = null, isV2: Boolean = true) = withContext(Dispatchers.IO) {
        val base = baseUrl.trimEnd('/')
        runCatching {
            val url = if (isV2) "$base/api/session/$ocSessionId/interrupt" else "$base/session/$ocSessionId/abort${dirQueryV1(directory)}"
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
        isV2: Boolean = true,
    ) = withContext(Dispatchers.IO) {
        val base = baseUrl.trimEnd('/')
        val body = JSONObject().put(if (isV2) "decision" else "response", response)
        val url = if (isV2) {
            "$base/api/session/$ocSessionId/permission/$permissionId/reply"
        } else {
            "$base/session/$ocSessionId/permissions/$permissionId${dirQueryV1(directory)}"
        }
        val req = reqBuilder(url, auth).post(body.toString().toRequestBody(Http.JSON)).build()
        Http.client.newCall(req).await().use { r ->
            if (!r.isSuccessful) {
                val raw = runCatching { r.body?.string().orEmpty() }.getOrDefault("")
                error("Permission reply failed (HTTP ${r.code}): ${raw.take(200)}")
            }
        }
    }

    fun streamEvents(baseUrl: String, auth: String, directory: String, isV2: Boolean = true): Flow<OpenCodeEvent> = flow {
        val base = baseUrl.trimEnd('/')
        val primaryUrl = if (isV2) "$base/api/event" else "$base/event${dirQueryV1(directory)}"
        val req = Request.Builder()
            .url(primaryUrl)
            .header("Authorization", auth)
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-cache")
            .get()
            .build()
        val resp = Http.client.newCall(req).await()
        val activeResp = if (isV2 && (resp.code == 404 || resp.code == 405)) {
            resp.close()
            val fbReq = Request.Builder()
                .url("$base/event${dirQueryV1(directory)}")
                .header("Authorization", auth)
                .header("Accept", "text/event-stream")
                .header("Cache-Control", "no-cache")
                .get()
                .build()
            Http.client.newCall(fbReq).await()
        } else resp

        val toolNames = HashMap<String, String>()
        val toolInputs = HashMap<String, String>()

        activeResp.use { r ->
            if (!r.isSuccessful) error("OpenCode event stream failed (HTTP ${r.code})")
            r.forEachSseCancellable { eventName, data ->
                currentCoroutineContext().ensureActive()
                val root = runCatching { JSONObject(data) }.getOrNull() ?: return@forEachSseCancellable
                val v2Data = root.optJSONObject("data")
                if (v2Data != null && root.has("type")) {
                    val type = root.optString("type").ifBlank { eventName.orEmpty() }
                    when (type) {
                        "session.text.delta" -> {
                            val sid = v2Data.optString("sessionID")
                            val mid = v2Data.optString("assistantMessageID")
                            val partId = "$mid:t:${v2Data.optInt("ordinal")}"
                            emit(OpenCodeEvent.TextDelta(sid, mid, partId, v2Data.optString("delta")))
                        }
                        "session.text.ended" -> {
                            val sid = v2Data.optString("sessionID")
                            val mid = v2Data.optString("assistantMessageID")
                            val partId = "$mid:t:${v2Data.optInt("ordinal")}"
                            emit(OpenCodeEvent.TextPart(sid, mid, partId, v2Data.optString("text"), ""))
                        }
                        "session.reasoning.delta" -> {
                            val sid = v2Data.optString("sessionID")
                            val mid = v2Data.optString("assistantMessageID")
                            val partId = "$mid:r:${v2Data.optInt("ordinal")}"
                            emit(OpenCodeEvent.ReasoningDelta(sid, mid, partId, v2Data.optString("delta")))
                        }
                        "session.reasoning.ended" -> {
                            val sid = v2Data.optString("sessionID")
                            val mid = v2Data.optString("assistantMessageID")
                            val partId = "$mid:r:${v2Data.optInt("ordinal")}"
                            emit(OpenCodeEvent.ReasoningPart(sid, mid, partId, v2Data.optString("text"), ""))
                        }
                        "session.tool.input.started" -> {
                            val sid = v2Data.optString("sessionID")
                            val mid = v2Data.optString("assistantMessageID")
                            val callId = v2Data.optString("id")
                            val name = v2Data.optString("name", "tool")
                            toolNames[callId] = name
                            emit(OpenCodeEvent.ToolPart(sid, mid, callId, name, "pending", "{}", null, null))
                        }
                        "session.tool.called" -> {
                            val sid = v2Data.optString("sessionID")
                            val mid = v2Data.optString("assistantMessageID")
                            val callId = v2Data.optString("id")
                            val input = v2Data.optJSONObject("input")?.toString() ?: "{}"
                            toolInputs[callId] = input
                            emit(OpenCodeEvent.ToolPart(sid, mid, callId, toolNames[callId] ?: "tool", "running", input, null, null))
                        }
                        "session.tool.success" -> {
                            val sid = v2Data.optString("sessionID")
                            val mid = v2Data.optString("assistantMessageID")
                            val callId = v2Data.optString("id")
                            val out = extractToolContent(v2Data.optJSONArray("content"))
                            emit(OpenCodeEvent.ToolPart(sid, mid, callId, toolNames[callId] ?: "tool", "completed", toolInputs[callId] ?: "{}", out, null))
                        }
                        "session.tool.failed" -> {
                            val sid = v2Data.optString("sessionID")
                            val mid = v2Data.optString("assistantMessageID")
                            val callId = v2Data.optString("id")
                            val err = v2Data.optJSONObject("error")?.optString("message").orEmpty()
                            val out = extractToolContent(v2Data.optJSONArray("content")).ifBlank { err }
                            emit(OpenCodeEvent.ToolPart(sid, mid, callId, toolNames[callId] ?: "tool", "error", toolInputs[callId] ?: "{}", out, null))
                        }
                        "session.usage.updated" -> {
                            val tokens = v2Data.optJSONObject("tokens")
                            if (tokens != null) {
                                val cache = tokens.optJSONObject("cache")?.optLong("read", 0L) ?: 0L
                                emit(
                                    OpenCodeEvent.UsageUpdate(
                                        sessionId = v2Data.optString("sessionID"),
                                        input = tokens.optLong("input", 0L),
                                        output = tokens.optLong("output", 0L),
                                        cached = cache,
                                        modelId = null,
                                    )
                                )
                            }
                        }
                        "permission.asked" -> {
                            val sid = v2Data.optString("sessionID")
                            val pid = v2Data.optString("id")
                            val action = v2Data.optString("action", "bash")
                            val resArr = v2Data.optJSONArray("resources")
                            val res = buildList {
                                if (resArr != null) for (i in 0 until resArr.length()) add(resArr.optString(i))
                            }.joinToString(", ")
                            val title = v2Data.optString("message").ifBlank { action }
                            emit(OpenCodeEvent.PermissionAsked(sid, pid, title, action, res))
                        }
                        "session.execution.succeeded", "session.idle", "session.execution.interrupted" -> {
                            val sid = v2Data.optString("sessionID")
                            if (sid.isNotBlank()) emit(OpenCodeEvent.SessionIdle(sid))
                        }
                        "session.execution.failed", "session.step.failed" -> {
                            val sid = v2Data.optString("sessionID")
                            val msg = v2Data.optJSONObject("error")?.optString("message")?.ifBlank { null }
                                ?: "OpenCode session execution failed"
                            emit(OpenCodeEvent.SessionError(sid, msg))
                        }
                    }
                    return@forEachSseCancellable
                }

                // Legacy OpenCode v1 SSE format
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

    private fun extractToolContent(arr: JSONArray?): String {
        if (arr == null || arr.length() == 0) return ""
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                when (item.optString("type")) {
                    "text" -> item.optString("text").takeIf { it.isNotBlank() }?.let(::add)
                    "file" -> item.optString("uri").takeIf { it.isNotBlank() }?.let { add("[file: $it]") }
                }
            }
        }.joinToString("\n")
    }
}
