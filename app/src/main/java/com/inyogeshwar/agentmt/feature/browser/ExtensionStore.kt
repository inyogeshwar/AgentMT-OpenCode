package com.inyogeshwar.agentmt.feature.browser

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * One MCP tool an extension declares in its manifest under `mcp_tools`
 * (`[{name, description, inputSchema}, …]`, see antigem/antigem_plugins).
 */
data class ExtTool(
    val name: String,
    val description: String,
    val inputSchema: JSONObject,
)

/** A manifest.json extension installed from a plugin/zip: content scripts plus agent tools. */
data class BrowserExtension(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val dir: String,
    val enabled: Boolean = false,
    val hasBackground: Boolean = false,
    val tools: List<ExtTool> = emptyList(),
    val permissions: List<String> = emptyList(),
    val contentScripts: Int = 0,
    val defaultPopup: String = "",
    val dnrRulesCount: Int = 0,
    val origin: String = "",
) {
    fun tool(name: String): ExtTool? = tools.firstOrNull { it.name == name }
}

/**
 * The extension layer of the browser: it reads Chrome-style `manifest.json` files that plugins and zips install,
 * keeps the ones with agent tools (`mcp_tools`) or a background worker, and lets their tools run on demand.
 *
 * Nothing here is prebuilt: an empty store means the agent has no extension tools at all. Content scripts still go
 * through [UserScriptStore] (see [ChromeExtInstaller]); this store is for the parts a WebView can host with a
 * `chrome` shim: the manifest's declared tools and its background service worker.
 */
class ExtensionStore(context: Context) {
    val dir = File(context.filesDir, "extensions").apply { mkdirs() }
    private val index = File(dir, "index.json")
    private val _extensions = MutableStateFlow(load())
    val extensions: StateFlow<List<BrowserExtension>> = _extensions

    /** Called when an extension is disabled or removed, so its running worker can be stopped. */
    @Volatile var onStopped: ((String) -> Unit)? = null
    /** Called whenever the extension list or enabled flags change (e.g. to reload DNR adblock rules). */
    @Volatile var onChanged: ((List<BrowserExtension>) -> Unit)? = null

    fun findByHost(host: String): BrowserExtension? =
        _extensions.value.firstOrNull { hostOf(it.id) == host }

    private fun load(): List<BrowserExtension> = runCatching {
        val a = JSONArray(index.readText())
        val raw = (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val extDir = File(o.optString("dir"))
            val manifest = runCatching { JSONObject(File(extDir, "manifest.json").readText()) }.getOrNull()
            val tools = o.optJSONArray("tools")?.let { t ->
                (0 until t.length()).mapNotNull { j ->
                    val to = t.optJSONObject(j) ?: return@mapNotNull null
                    ExtTool(to.optString("name"), to.optString("description"), to.optJSONObject("inputSchema") ?: JSONObject("""{"type":"object","properties":{}}"""))
                }
            }.orEmpty()
            val rawName = o.optString("name")
            val resolvedName = resolveMsg(rawName, extDir, manifest)
            val resolvedDesc = resolveMsg(o.optString("description"), extDir, manifest)
            BrowserExtension(
                id = o.getString("id"),
                name = resolvedName,
                version = o.optString("version"),
                description = resolvedDesc,
                dir = o.optString("dir"),
                enabled = o.optBoolean("enabled", false),
                hasBackground = o.optBoolean("hasBackground", false),
                tools = tools,
                permissions = o.optJSONArray("permissions")?.let { p -> (0 until p.length()).map { p.getString(it) } }.orEmpty(),
                contentScripts = o.optInt("contentScripts", 0),
                defaultPopup = o.optString("defaultPopup", ""),
                dnrRulesCount = o.optInt("dnrRulesCount", 0),
                origin = o.optString("origin", ""),
            )
        }
        // Deduplicate legacy bare IDs (e.g. "foo" alongside "plugin:foo") and duplicate names pointing to same plugin.
        val pluginIds = raw.filter { it.id.startsWith("plugin:") }.map { it.id.removePrefix("plugin:") }.toSet()
        raw.filterNot { it.id in pluginIds }
    }.getOrDefault(emptyList())

    private fun save(list: List<BrowserExtension>) {
        index.writeText(JSONArray().apply {
            list.forEach { e ->
                put(JSONObject()
                    .put("id", e.id).put("name", e.name).put("version", e.version)
                    .put("description", e.description).put("dir", e.dir).put("enabled", e.enabled)
                    .put("hasBackground", e.hasBackground)
                    .put("permissions", JSONArray(e.permissions))
                    .put("contentScripts", e.contentScripts)
                    .put("defaultPopup", e.defaultPopup)
                    .put("dnrRulesCount", e.dnrRulesCount)
                    .put("origin", e.origin)
                    .put("tools", JSONArray().apply {
                        e.tools.forEach { t -> put(JSONObject().put("name", t.name).put("description", t.description).put("inputSchema", t.inputSchema)) }
                    }))
            }
        }.toString())
        _extensions.value = list
        onChanged?.invoke(list)
    }

    /** Reads a manifest.json and registers it. Returns null when it declares nothing this layer can host. */
    @Synchronized
    fun install(id: String, manifest: JSONObject, extDir: String, enabled: Boolean = false, origin: String = ""): BrowserExtension? {
        val dirFile = File(extDir)
        val name = resolveMsg(manifest.optString("name").ifBlank { id }, dirFile, manifest)
        val desc = resolveMsg(manifest.optString("description"), dirFile, manifest)
        val tools = manifest.optJSONArray("mcp_tools")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                val n = o.optString("name").trim()
                if (n.isBlank()) return@mapNotNull null
                ExtTool(n, o.optString("description"), o.optJSONObject("inputSchema") ?: JSONObject("""{"type":"object","properties":{}}"""))
            }
        }.orEmpty()
        val hasBackground = manifest.optJSONObject("background")?.let {
            it.has("service_worker") || it.has("scripts") || it.has("page")
        } == true
        val defaultPopup = manifest.optJSONObject("action")?.optString("default_popup")?.takeIf { it.isNotBlank() }
            ?: manifest.optJSONObject("browser_action")?.optString("default_popup")?.takeIf { it.isNotBlank() }
            ?: manifest.optJSONObject("page_action")?.optString("default_popup")?.takeIf { it.isNotBlank() }
            ?: manifest.optString("options_page").takeIf { it.isNotBlank() }
            ?: manifest.optJSONObject("options_ui")?.optString("page")?.takeIf { it.isNotBlank() }
            ?: ""
        val dnrRulesCount = countDnrRules(manifest, File(extDir))
        val contentScripts = manifest.optJSONArray("content_scripts")?.length() ?: 0
        if (tools.isEmpty() && !hasBackground && defaultPopup.isBlank() && dnrRulesCount == 0 && contentScripts == 0) return null
        val ext = BrowserExtension(
            id = id,
            name = name,
            version = manifest.optString("version"),
            description = desc,
            dir = extDir,
            enabled = enabled,
            hasBackground = hasBackground,
            tools = tools,
            permissions = manifest.optJSONArray("permissions")?.let { p -> (0 until p.length()).map { p.getString(it) } }.orEmpty(),
            contentScripts = contentScripts,
            defaultPopup = defaultPopup.trimStart('/').removePrefix("./"),
            dnrRulesCount = dnrRulesCount,
            origin = origin,
        )
        save(_extensions.value.filterNot { it.id == id } + ext)
        return ext
    }

    private fun resolveMsg(raw: String, extDir: File, manifest: JSONObject?): String {
        if (!raw.startsWith("__MSG_") || !raw.endsWith("__")) return raw
        val key = raw.removePrefix("__MSG_").removeSuffix("__")
        val defLoc = manifest?.optString("default_locale")?.trim().orEmpty()
        val candidates = listOfNotNull(
            defLoc.takeIf { it.isNotBlank() }?.let { File(extDir, "_locales/$it/messages.json") },
            File(extDir, "_locales/en/messages.json"),
            File(extDir, "_locales/en_US/messages.json"),
            File(extDir, "_locales/en_GB/messages.json"),
        ) + (File(extDir, "_locales").listFiles()?.map { File(it, "messages.json") }.orEmpty())
        for (f in candidates) {
            if (!f.isFile) continue
            val hit = runCatching {
                val o = JSONObject(f.readText())
                o.optJSONObject(key)?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: o.keys().asSequence().firstOrNull { it.equals(key, true) }?.let { k ->
                        o.optJSONObject(k)?.optString("message")?.takeIf { it.isNotBlank() }
                    }
            }.getOrNull()
            if (!hit.isNullOrBlank()) return hit
        }
        return raw
    }

    private fun countDnrRules(manifest: JSONObject, dir: File): Int {
        val dnr = manifest.optJSONObject("declarative_net_request") ?: return 0
        val resources = dnr.optJSONArray("rule_resources") ?: return 0
        val canonicalRoot = runCatching { dir.canonicalPath + File.separator }.getOrNull() ?: return 0
        var total = 0
        for (i in 0 until resources.length()) {
            val res = resources.optJSONObject(i) ?: continue
            if (!res.optBoolean("enabled", true)) continue
            val rel = res.optString("path").trimStart('/').replace('\\', '/')
            if (rel.isBlank()) continue
            val f = File(dir, rel).canonicalFile
            if (!f.path.startsWith(canonicalRoot) || !f.isFile) continue
            runCatching { total += JSONArray(f.readText()).length() }
        }
        return total
    }

    companion object {
        fun hostOf(id: String): String =
            id.lowercase().replace(Regex("[^a-z0-9-]+"), "-").trim('-').take(60).ifBlank { "ext" }
    }

    @Synchronized fun setEnabled(id: String, on: Boolean) {
        save(_extensions.value.map { if (it.id == id) it.copy(enabled = on) else it })
        if (!on) onStopped?.invoke(id)
    }

    @Synchronized fun delete(id: String) {
        save(_extensions.value.filterNot { it.id == id })
        onStopped?.invoke(id)
        File(dir, id).takeIf { it.isDirectory }?.deleteRecursively()
    }

    /** Enabled tools, in install order; the agent sees exactly these. */
    fun enabledTools(): List<Pair<BrowserExtension, ExtTool>> =
        _extensions.value.filter { it.enabled }.flatMap { e -> e.tools.map { e to it } }

    fun forTool(name: String): Pair<BrowserExtension, ExtTool>? = enabledTools().firstOrNull { it.second.name == name }

    /** The extension's own files (manifest, worker JS, assets), for the runtime that executes them. */
    suspend fun readFile(e: BrowserExtension, path: String): String? = withContext(Dispatchers.IO) {
        val f = File(e.dir, path)
        if (f.isFile && f.canonicalPath.startsWith(File(e.dir).canonicalPath + File.separator)) f.readText() else null
    }
}
