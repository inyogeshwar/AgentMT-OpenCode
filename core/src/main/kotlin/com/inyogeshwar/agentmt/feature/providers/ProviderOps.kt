package com.inyogeshwar.agentmt.feature.providers

import com.inyogeshwar.agentmt.agent.ProviderPreset
import com.inyogeshwar.agentmt.agent.clientFor
import com.inyogeshwar.agentmt.agent.llm.Http
import com.inyogeshwar.agentmt.agent.llm.ModelInfo
import com.inyogeshwar.agentmt.agent.llm.await
import com.inyogeshwar.agentmt.agent.routing.ModelMeta
import com.inyogeshwar.agentmt.agent.routing.encodeMeta
import com.inyogeshwar.agentmt.agent.routing.meta
import com.inyogeshwar.agentmt.data.db.AgentDb
import com.inyogeshwar.agentmt.data.prefs.SettingsSource
import com.inyogeshwar.agentmt.data.secure.SecretStore
import com.inyogeshwar.agentmt.data.db.CredentialEntity
import com.inyogeshwar.agentmt.data.db.ProviderEntity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** What provider/key management needs from the app: the Android AppContainer and the desktop container both provide it. */
interface ProviderHost {
    val db: AgentDb
    val vault: SecretStore
    val settings: SettingsSource
}

object ProviderOps {
    suspend fun addKey(c: ProviderHost, providerId: String, label: String, key: String): CredentialEntity {
        val id = UUID.randomUUID().toString()
        c.vault.put("cred:$id", key.trim())
        val cred = CredentialEntity(id, providerId, label.trim().ifEmpty { "Key ${c.db.credentials().maxPriority(providerId) + 2}" },
            c.db.credentials().maxPriority(providerId) + 1, createdAt = System.currentTimeMillis())
        c.db.credentials().upsert(cred)
        return cred
    }

    suspend fun deleteKey(c: ProviderHost, cred: CredentialEntity) {
        c.db.credentials().delete(cred.id)
        c.vault.remove("cred:${cred.id}")
        c.vault.remove("credmeta:${cred.id}")
    }

    suspend fun updateKey(c: ProviderHost, cred: CredentialEntity, newLabel: String, newKey: String? = null): CredentialEntity {
        val secretChanged = !newKey.isNullOrBlank()
        if (secretChanged) {
            c.vault.put("cred:${cred.id}", newKey!!.trim())
            c.vault.remove("credmeta:${cred.id}")
        }
        val updated = cred.copy(
            label = newLabel.trim().ifEmpty { cred.label },
            status = if (secretChanged) "unknown" else cred.status,
            lastError = if (secretChanged) null else cred.lastError,
            cooldownUntil = if (secretChanged) 0L else cred.cooldownUntil,
        )
        c.db.credentials().upsert(updated)
        return updated
    }

    suspend fun deleteProvider(c: ProviderHost, id: String) {
        c.db.credentials().listFor(id).forEach {
            c.vault.remove("cred:${it.id}")
            c.vault.remove("credmeta:${it.id}")
        }
        c.db.credentials().deleteFor(id); c.db.providers().delete(id)
        val s = c.settings.state.value
        if (s.defaultProviderId == id) c.settings.update { it.copy(defaultProviderId = null, defaultModelId = null) }
    }

    fun normalizeBaseUrl(raw: String): String {
        var u = raw.trim().trimEnd('/')
        listOf("/chat/completions", "/messages", "/models").forEach { suffix ->
            if (u.endsWith(suffix, ignoreCase = true)) {
                u = u.dropLast(suffix.length).trimEnd('/')
            }
        }
        return u
    }

    /** Fetches the catalog with [key] (or the provider's first key) and merges capability facts into modelMeta. */
    suspend fun fetchModels(c: ProviderHost, p: ProviderEntity, key: String?): List<ModelInfo> {
        val k = key ?: c.db.credentials().listFor(p.id).firstOrNull { it.enabled }?.let { c.vault.get("cred:${it.id}") }
        val list = clientFor(p, k).listModels()
        if (list.isNotEmpty()) {
            val meta = p.meta().toMutableMap()
            list.forEach { mi ->
                val old = meta[mi.id]
                meta[mi.id] = ModelMeta(old?.alias, mi.vision ?: old?.vision, mi.tools ?: old?.tools, mi.contextLength ?: old?.ctx)
            }
            c.db.providers().get(p.id)?.let { c.db.providers().upsert(it.copy(modelMeta = encodeMeta(meta))) }
        }
        return list
    }

    /** Validates a key with a cheap catalog request; never sends user content. */
    suspend fun testKey(c: ProviderHost, p: ProviderEntity, cred: CredentialEntity): Result<Int> = runCatching {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val key = c.vault.get("cred:${cred.id}")
            val n = clientFor(p, key).listModels().size
            val info = accountInfo(p, key.orEmpty())
            if (info.length() > 0) c.vault.put("credmeta:${cred.id}", info.toString())
            n
        }
    }.also { r ->
        c.db.credentials().upsert(cred.copy(status = if (r.isSuccess) "ok" else if ((r.exceptionOrNull()?.message ?: "").contains("401") || (r.exceptionOrNull()?.message ?: "").contains("403")) "invalid" else "error",
            lastError = r.exceptionOrNull()?.message?.take(120), cooldownUntil = if (r.isSuccess) 0 else cred.cooldownUntil))
    }

    /** Best-effort account identity from the provider's own /user endpoint (never stored outside the vault). */
    private fun accountInfo(p: ProviderEntity, key: String): org.json.JSONObject {
        if (key.isBlank()) return org.json.JSONObject()
        val base = p.baseUrl.trimEnd('/')
        val urls = mutableListOf<String>()
        if (base.contains("openrouter")) urls += "https://openrouter.ai/api/v1/user"
        if (base.contains("github")) urls += "https://api.github.com/user"
        urls += base + "/user"
        for (url in urls) {
            val o = runCatching {
                val r = Http.client.newCall(okhttp3.Request.Builder().url(url)
                    .header("Authorization", "Bearer $key").header("User-Agent", "AgentMT").build()).execute()
                r.use { resp -> if (resp.isSuccessful) org.json.JSONObject(resp.body?.string().orEmpty()) else null }
            }.getOrNull() ?: continue
            val src = o.optJSONObject("data") ?: o
            val out = org.json.JSONObject()
            src.optString("login").takeIf { it.isNotBlank() }?.let { out.put("username", it) }
            src.optString("name").takeIf { it.isNotBlank() }?.let { out.put("name", it) }
            src.optString("email").takeIf { it.isNotBlank() }?.let { out.put("email", it) }
            if (out.length() == 0) continue
            if (base.contains("github")) runCatching<Unit> {
                val r = Http.client.newCall(okhttp3.Request.Builder().url("https://api.github.com/user/orgs")
                    .header("Authorization", "Bearer $key").header("User-Agent", "AgentMT").build()).execute()
                r.use { resp ->
                    if (resp.isSuccessful) {
                        val a = org.json.JSONArray(resp.body?.string().orEmpty())
                        if (a.length() > 0) a.getJSONObject(0).optString("login").takeIf { it.isNotBlank() }?.let { out.put("org", it) }
                    }
                }
            }
            return out
        }
        return org.json.JSONObject()
    }

    fun fromPreset(pr: ProviderPreset, id: String = if (pr.id == "custom") "custom-" + UUID.randomUUID().toString().take(6) else pr.id) =
        ProviderEntity(id, pr.name.removeSuffix(" (OpenAI-compatible)"), pr.kind, pr.baseUrl, pr.suggestedModels.joinToString("\n"), pr.suggestedModels.firstOrNull())

    /**
     * Tests a single model with a tiny chat request.
     * Returns null when the model responds successfully OR hits a transient/non-model issue
     * (429 rate-limit, 408 timeout, 5xx server glitch, 401 key error, network/SSL blip, or param quirk like max_tokens),
     * so working models are NEVER wrongly blocked.
     * Returns a short block reason only for permanent per-model unavailability (402/403/404/410).
     */
    fun probeModel(p: ProviderEntity, apiKey: String?, model: String): String? {
        if (apiKey.isNullOrBlank() && !p.baseUrl.contains("127.0.0.1") && !p.baseUrl.contains("localhost")) {
            return null
        }
        return runCatching {
            val base = normalizeBaseUrl(p.baseUrl)
            val isAnthropic = p.kind == "anthropic"
            val url = if (isAnthropic) "$base/messages" else "$base/chat/completions"
            val body = org.json.JSONObject().apply {
                put("model", model)
                put("max_tokens", 8)
                put("messages", org.json.JSONArray().put(org.json.JSONObject().put("role", "user").put("content", "hi")))
            }
            val rb = okhttp3.Request.Builder().url(url)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
            if (isAnthropic) {
                if (!apiKey.isNullOrBlank()) rb.header("x-api-key", apiKey)
                rb.header("anthropic-version", "2023-06-01")
            } else {
                if (!apiKey.isNullOrBlank()) rb.header("Authorization", "Bearer $apiKey")
            }
            Http.client.newCall(rb.build()).execute().use { r ->
                if (r.isSuccessful || r.code == 429 || r.code == 408 || r.code == 401 || r.code >= 500) return@use null
                val raw = r.body?.string().orEmpty().take(220).replace("\n", " ")
                val low = raw.lowercase()
                when {
                    r.code == 402 || low.contains("payment") || low.contains("insufficient credit") || low.contains("billing") ->
                        "HTTP ${r.code} (paid / no credits)"
                    r.code == 403 -> "HTTP 403 (restricted / not allowed)"
                    r.code == 404 || low.contains("model not found") || low.contains("does not exist") || low.contains("unknown model") ->
                        "HTTP ${r.code} (not found)"
                    r.code == 410 || low.contains("deprecated") || low.contains("retired") || low.contains("decommissioned") ->
                        "HTTP ${r.code} (deprecated)"
                    else -> null
                }
            }
        }.getOrElse { null }
    }

    /** Probes common local servers (Ollama, LM Studio, llama.cpp) for an OpenAI-compatible endpoint. */
    suspend fun detectLocal(): List<Pair<String, String>> {
        val found = ArrayList<Pair<String, String>>()
        for ((name, url) in listOf("Ollama" to "http://127.0.0.1:11434/v1", "LM Studio" to "http://127.0.0.1:1234/v1", "llama.cpp server" to "http://127.0.0.1:8080/v1")) {
            val ok = withTimeoutOrNull(1500) {
                runCatching { Http.client.newCall(Http.get("$url/models", emptyMap())).await().use { it.isSuccessful } }.getOrDefault(false)
            } ?: false
            if (ok) found += name to url
        }
        return found
    }
}
