package com.inyogeshwar.agentmt.agent.tools

import com.inyogeshwar.agentmt.agent.llm.Http
import com.inyogeshwar.agentmt.agent.llm.await
import com.inyogeshwar.agentmt.data.db.AgentDb
import com.inyogeshwar.agentmt.data.prefs.SettingsSource
import com.inyogeshwar.agentmt.data.secure.SecretVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * Text-to-image generation supporting:
 * - Gemini Nano Banana / Pro (`gemini-nano-banana-2.1`, `gemini-3-pro-image`, etc.) using the Service keys Gemini key
 *   or falling back to a connected Gemini/Google provider key.
 * - Any connected OpenAI-compatible provider (`/v1/images/generations`) — OpenAI, xAI/Grok, OpenRouter,
 *   FreeLLMAPI, OmniRoute, 9Router, or custom endpoints.
 */
class ImageGenTool(
    private val vault: SecretVault,
    private val db: AgentDb,
    private val settings: SettingsSource,
) : Tool {
    override val name = "generate_image"
    override val kind = ToolKind.Network
    override val description =
        "Generate an image from a text prompt using the provider and model configured in Settings → Service keys → Image generation " +
            "(Gemini Nano Banana / Pro or any OpenAI-compatible /v1/images/generations endpoint). Saves the PNG into the project and returns the path."
    override val schema = schema(
        p("prompt", "string", "Detailed description of the image to create"),
        p("local_path", "string", "Project-relative output path, e.g. assets/hero.png"),
        p("aspect_ratio", "string", "Optional: 1:1, 16:9, 9:16, 4:3, 3:4, 5:4"),
        p("image_size", "string", "Optional: 1K, 2K or 4K"),
        required = listOf("prompt", "local_path"),
    )
    override fun target(args: JSONObject) = args.optString("prompt").take(80)
    override fun summary(args: JSONObject) = "Generated image → ${args.optString("local_path")}"

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
        val prompt = args.optString("prompt").trim()
        if (prompt.isEmpty()) return@withContext ToolResult("prompt is required", true)
        val ar = args.optString("aspect_ratio").ifBlank { "1:1" }
        val sz = args.optString("image_size").ifBlank { "1K" }
        val st = settings.state.value
        val providerId = st.imageGenProviderId.ifBlank { "gemini" }
        val model = st.imageGenModel.ifBlank { DEFAULT_GEMINI_MODEL }

        if (providerId.equals("gemini", ignoreCase = true) || providerId.equals("google", ignoreCase = true)) {
            runGemini(prompt, model, ar, sz, args.optString("local_path"), ctx)
        } else {
            runOpenAiCompatible(providerId, prompt, model, ar, args.optString("local_path"), ctx)
        }
    }

    private suspend fun runGemini(
        prompt: String,
        model: String,
        ar: String,
        sz: String,
        localPath: String,
        ctx: ToolContext,
    ): ToolResult {
        // Prefer dedicated Service keys Gemini key, otherwise fall back to connected Gemini/Google provider key.
        val dedicated = vault.get("gemini")?.trim()?.takeIf { it.isNotBlank() }
        val key = dedicated ?: findProviderKey("gemini") ?: findProviderKey("google")
        if (key.isNullOrBlank()) {
            return ToolResult(
                "No Gemini API key found. Add one in Settings → Service keys → Image generation or connect Google Gemini under Providers.",
                true,
            )
        }
        val body = JSONObject()
            .put("model", model)
            .put("input", JSONArray().put(JSONObject().put("type", "text").put("text", prompt)))
            .put(
                "response_format",
                JSONObject()
                    .put("type", "image")
                    .put("mime_type", "image/png")
                    .put("aspect_ratio", ar)
                    .put("image_size", sz),
            )
        return try {
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/interactions")
                .header("x-goog-api-key", key)
                .header("Content-Type", "application/json")
                .header("Api-Revision", "2026-05-20")
                .post(body.toString().toRequestBody(Http.JSON))
                .build()
            Http.client.newCall(req).await().use { resp ->
                val text = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                if (!resp.isSuccessful) {
                    return ToolResult("Gemini image API ($model) HTTP ${resp.code}: ${text.take(600)}", true)
                }
                val data = JSONObject(text).optJSONObject("output_image")?.optString("data").orEmpty()
                if (data.isBlank()) return ToolResult("No image in response: ${text.take(600)}", true)
                saveBytes(Base64.getDecoder().decode(data), localPath, ctx, model)
            }
        } catch (e: Exception) {
            ToolResult("Image generation failed ($model): ${e.message ?: e.javaClass.simpleName}", true)
        }
    }

    private suspend fun runOpenAiCompatible(
        providerId: String,
        prompt: String,
        model: String,
        ar: String,
        localPath: String,
        ctx: ToolContext,
    ): ToolResult {
        val provider = db.providers().get(providerId)
            ?: return ToolResult(
                "Image provider '$providerId' not found. Pick a connected provider in Settings → Service keys → Image generation.",
                true,
            )
        val key = findProviderKey(provider.id)
        val base = provider.baseUrl.trimEnd('/')
        val size = when (ar) {
            "16:9", "4:3", "5:4" -> "1536x1024"
            "9:16", "3:4" -> "1024x1536"
            else -> "1024x1024"
        }
        val body = JSONObject()
            .put("model", model)
            .put("prompt", prompt)
            .put("n", 1)
            .put("size", size)
            .put("response_format", "b64_json")
        return try {
            val rb = Request.Builder()
                .url("$base/images/generations")
                .header("Content-Type", "application/json")
                .post(body.toString().toRequestBody(Http.JSON))
            if (!key.isNullOrBlank()) rb.header("Authorization", "Bearer $key")
            Http.client.newCall(rb.build()).await().use { resp ->
                val text = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                if (!resp.isSuccessful) {
                    return ToolResult("${provider.name} image API ($model) HTTP ${resp.code}: ${text.take(600)}", true)
                }
                val item = JSONObject(text).optJSONArray("data")?.optJSONObject(0)
                    ?: return ToolResult("No image returned by ${provider.name} ($model): ${text.take(600)}", true)
                val b64 = item.optString("b64_json")
                val bytes = if (b64.isNotBlank()) {
                    Base64.getDecoder().decode(b64)
                } else {
                    val imgUrl = item.optString("url")
                    if (imgUrl.isBlank()) return ToolResult("No b64_json or url in response: ${text.take(600)}", true)
                    Http.client.newCall(Request.Builder().url(imgUrl).build()).await().use { dl ->
                        if (!dl.isSuccessful) return ToolResult("Failed downloading image HTTP ${dl.code}", true)
                        dl.body?.bytes() ?: return ToolResult("Empty image download", true)
                    }
                }
                saveBytes(bytes, localPath, ctx, "${provider.name}/$model")
            }
        } catch (e: Exception) {
            ToolResult("Image generation failed (${provider.name}/$model): ${e.message ?: e.javaClass.simpleName}", true)
        }
    }

    private suspend fun findProviderKey(providerId: String): String? =
        db.credentials().listFor(providerId).firstOrNull { it.enabled }?.let { vault.get("cred:${it.id}")?.trim()?.takeIf { k -> k.isNotBlank() } }

    private fun saveBytes(bytes: ByteArray, localPath: String, ctx: ToolContext, label: String): ToolResult {
        val f = ctx.ws.resolve(localPath)
        f.parentFile?.mkdirs()
        f.writeBytes(bytes)
        return ToolResult("Generated image ($label) saved to ${ctx.ws.rel(f)} (${f.length() / 1024} KB).", changedPath = ctx.ws.rel(f))
    }

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-nano-banana-2.1"
        val GEMINI_MODELS = listOf(
            "gemini-nano-banana-3",
            "gemini-nano-banana-2.1",
            "gemini-3-pro-image",
            "gemini-3.1-flash-lite-image",
        )
    }
}
