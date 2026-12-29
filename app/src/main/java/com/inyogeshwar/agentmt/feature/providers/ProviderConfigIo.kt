package com.inyogeshwar.agentmt.feature.providers

import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.data.db.CredentialEntity
import com.inyogeshwar.agentmt.data.db.ProviderEntity
import com.inyogeshwar.agentmt.data.db.RoutingProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** JSON backup of providers, API keys, fallback profiles and the settings that choose between them. */
object ProviderConfigIo {
    private const val FORMAT = "agentmt-providers"

    suspend fun export(c: AppContainer): String = withContext(Dispatchers.IO) {
        val root = JSONObject().put("format", FORMAT).put("version", 1)
        val ps = JSONArray()
        c.db.providers().list().forEach { p ->
            ps.put(JSONObject().put("id", p.id).put("name", p.name).put("kind", p.kind)
                .put("baseUrl", p.baseUrl).put("models", p.models)
                .put("defaultModel", p.defaultModel).put("enabled", p.enabled)
                .put("sortOrder", p.sortOrder).put("modelMeta", p.modelMeta))
        }
        val cs = JSONArray()
        c.db.credentials().all().forEach { x ->
            cs.put(JSONObject().put("id", x.id).put("providerId", x.providerId).put("label", x.label)
                .put("priority", x.priority).put("enabled", x.enabled)
                .put("key", c.vault.get("cred:${x.id}") ?: ""))
        }
        val rs = JSONArray()
        c.db.routing().observeAll().first().forEach { p ->
            rs.put(JSONObject().put("id", p.id).put("name", p.name).put("mode", p.mode)
                .put("candidatesJson", p.candidatesJson).put("createdAt", p.createdAt))
        }
        val s = c.settings.state.value
        root.put("providers", ps).put("credentials", cs).put("profiles", rs)
            .put("settings", JSONObject()
                .put("defaultProviderId", s.defaultProviderId)
                .put("defaultModelId", s.defaultModelId)
                .put("defaultProfileId", s.defaultProfileId)
                .put("fallbackProfileId", s.fallbackProfileId)
                .put("maxSteps", s.maxSteps).put("maxAttempts", s.maxAttempts)
                .put("effort", s.effort).put("rotateKeys", s.rotateKeys)
                .put("approvalMode", s.approvalMode.name))
        root.toString(2)
    }

    suspend fun import(c: AppContainer, text: String): String = withContext(Dispatchers.IO) {
        val root = JSONObject(text)
        if (root.optString("format") != FORMAT) throw IllegalArgumentException("Not an AgentMT provider backup (format mismatch).")
        var np = 0; var nk = 0; var nr = 0
        val ps = root.optJSONArray("providers") ?: JSONArray()
        for (i in 0 until ps.length()) {
            val o = ps.getJSONObject(i)
            c.db.providers().upsert(ProviderEntity(
                id = o.getString("id"), name = o.optString("name"), kind = o.optString("kind", "openai"),
                baseUrl = o.optString("baseUrl"), models = o.optString("models"),
                defaultModel = o.optString("defaultModel").ifBlank { null }, enabled = o.optBoolean("enabled", true),
                sortOrder = o.optInt("sortOrder"), modelMeta = o.optString("modelMeta")))
            np++
        }
        val cs = root.optJSONArray("credentials") ?: JSONArray()
        for (i in 0 until cs.length()) {
            val o = cs.getJSONObject(i)
            val id = o.getString("id")
            c.db.credentials().upsert(CredentialEntity(
                id = id, providerId = o.getString("providerId"), label = o.optString("label"),
                priority = o.optInt("priority"), enabled = o.optBoolean("enabled", true),
                createdAt = o.optLong("createdAt", System.currentTimeMillis())))
            val key = o.optString("key")
            if (key.isNotBlank()) { c.vault.put("cred:$id", key); nk++ }
        }
        val rs = root.optJSONArray("profiles") ?: JSONArray()
        for (i in 0 until rs.length()) {
            val o = rs.getJSONObject(i)
            c.db.routing().upsert(RoutingProfileEntity(
                id = o.getString("id"), name = o.optString("name"), mode = o.optString("mode", "ordered"),
                candidatesJson = o.optString("candidatesJson", "[]"), createdAt = o.optLong("createdAt", System.currentTimeMillis())))
            nr++
        }
        root.optJSONObject("settings")?.let { s ->
            c.settings.update { st -> st.copy(
                defaultProviderId = if (s.has("defaultProviderId") && !s.isNull("defaultProviderId")) s.optString("defaultProviderId") else st.defaultProviderId,
                defaultModelId = if (s.has("defaultModelId") && !s.isNull("defaultModelId")) s.optString("defaultModelId") else st.defaultModelId,
                defaultProfileId = if (s.has("defaultProfileId") && !s.isNull("defaultProfileId")) s.optString("defaultProfileId") else st.defaultProfileId,
                fallbackProfileId = if (s.has("fallbackProfileId") && !s.isNull("fallbackProfileId")) s.optString("fallbackProfileId") else st.fallbackProfileId,
                maxSteps = if (s.has("maxSteps")) s.optInt("maxSteps", st.maxSteps) else st.maxSteps,
                maxAttempts = if (s.has("maxAttempts")) s.optInt("maxAttempts", st.maxAttempts) else st.maxAttempts,
                effort = if (s.has("effort")) s.optString("effort", st.effort) else st.effort,
                rotateKeys = if (s.has("rotateKeys")) s.optBoolean("rotateKeys", st.rotateKeys) else st.rotateKeys,
            ) }
        }
        "Imported $np providers, $nk keys, $nr fallback profiles."
    }
}
