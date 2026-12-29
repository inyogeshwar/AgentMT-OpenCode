package com.inyogeshwar.agentmt.agent.plugins

import android.content.Context
import android.net.Uri
import com.inyogeshwar.agentmt.agent.llm.Http
import com.inyogeshwar.agentmt.agent.llm.await
import com.inyogeshwar.agentmt.agent.skills.GitHubFetcher
import com.inyogeshwar.agentmt.agent.skills.RepoRef
import com.inyogeshwar.agentmt.core.linux.LinuxEnv
import com.inyogeshwar.agentmt.data.db.AppDatabase
import com.inyogeshwar.agentmt.data.db.McpServerEntity
import com.inyogeshwar.agentmt.data.db.PluginEntity
import com.inyogeshwar.agentmt.feature.browser.ChromeExtInstaller
import com.inyogeshwar.agentmt.feature.browser.UserScriptStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

data class PluginSummary(
    val skills: List<String>,
    val commands: List<String>,
    val mcp: List<Pair<String, String>>,
    val unsupported: List<String>,
    val browserScripts: Int = 0,
    val toolsCount: Int = 0,
) {
    fun toJson() = JSONObject()
        .put("skills", JSONArray(skills))
        .put("commands", JSONArray(commands))
        .put("mcp", JSONArray().apply { mcp.forEach { put(JSONObject().put("name", it.first).put("url", it.second)) } })
        .put("unsupported", JSONArray(unsupported))
        .put("browserScripts", browserScripts)
        .put("toolsCount", toolsCount)

    companion object {
        fun parse(json: String): PluginSummary = runCatching {
            val o = JSONObject(json)
            fun arr(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
            val mcp = o.optJSONArray("mcp")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).let { m -> m.optString("name") to m.optString("url") } } }.orEmpty()
            PluginSummary(
                skills = arr("skills"),
                commands = arr("commands"),
                mcp = mcp,
                unsupported = arr("unsupported"),
                browserScripts = o.optInt("browserScripts", 0),
                toolsCount = o.optInt("toolsCount", 0),
            )
        }.getOrDefault(PluginSummary(emptyList(), emptyList(), emptyList(), emptyList()))
    }
}

data class MarketplaceItem(
    val id: String = "",
    val name: String,
    val description: String,
    val path: String,
    val version: String = "",
    val zipUrl: String? = null,
    val toolsCount: Int = 0,
    val skillsCount: Int = 0,
    val sha256: String? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("description", description)
        .put("path", path)
        .put("version", version)
        .put("zipUrl", zipUrl ?: "")
        .put("toolsCount", toolsCount)
        .put("skillsCount", skillsCount)
        .put("sha256", sha256 ?: "")

    companion object {
        fun fromJson(o: JSONObject): MarketplaceItem = MarketplaceItem(
            id = o.optString("id"),
            name = o.optString("name"),
            description = o.optString("description"),
            path = o.optString("path"),
            version = o.optString("version"),
            zipUrl = o.optString("zipUrl").takeIf { it.isNotBlank() },
            toolsCount = o.optInt("toolsCount", 0),
            skillsCount = o.optInt("skillsCount", 0),
            sha256 = o.optString("sha256").takeIf { it.isNotBlank() },
        )
    }
}

/**
 * Universal plugin installer supporting:
 * - Repository JSON indexes (marketplace.json, plugins.json, *-plugins.json, index.json)
 * - Claude Code (.claude-plugin/plugin.json, commands/, skills/, .mcp.json)
 * - Gemini CLI / Cursor / DeepX / Google Flow / Generic agents & Node/Python MCP workers
 * - Local ZIP archives (install + in-place Update ZIP), direct JSON/MCP URLs, and Browser userscripts
 */
class PluginManager(
    private val context: Context,
    private val db: AppDatabase,
    private val github: GitHubFetcher,
) {
    val root: File get() = File(context.filesDir, "plugins").apply { mkdirs() }
    @Volatile var userScripts: UserScriptStore? = null
    @Volatile var extensions: com.inyogeshwar.agentmt.feature.browser.ExtensionStore? = null

    /** Lists plugins in a repository/marketplace, or returns null when [ref] points at a single plugin. */
    suspend fun marketplace(ref: RepoRef): List<MarketplaceItem>? {
        val baseRef = ref.catalogBase()
        // Direct link to a catalog JSON file (e.g. owner/repo/.claude-plugin/marketplace.json).
        if (ref.path.trim('/').endsWith(".json", ignoreCase = true)) {
            val fileEntries = runCatching { github.list(ref, ref.path) }.getOrDefault(emptyList())
            val dl = fileEntries.firstOrNull { it.type == "file" && it.downloadUrl != null }?.downloadUrl
            if (dl != null) {
                val raw = String(github.download(dl))
                val items = parseIndexJson(raw, baseRef)
                if (items.isNotEmpty()) return items
            }
        }
        val top = github.list(baseRef)
        val hasSingleManifest = top.any { it.name in SINGLE_MANIFEST_NAMES }
        if (hasSingleManifest && baseRef.path.isNotBlank()) return null

        // Check root or .claude-plugin/.agents for any marketplace/plugins catalog JSON.
        val subDirs = listOf("", ".claude-plugin", ".agents")
        for (sub in subDirs) {
            val dirPath = listOf(baseRef.path, sub).filter { it.isNotBlank() }.joinToString("/")
            val entries = if (sub.isEmpty()) top else runCatching { github.list(baseRef, dirPath) }.getOrDefault(emptyList())
            val indexFile = entries.firstOrNull { e ->
                e.type == "file" && (
                    e.name.equals("marketplace.json", true) ||
                        e.name.equals("plugins.json", true) ||
                        e.name.equals("index.json", true) ||
                        e.name.endsWith("-plugins.json", true)
                    )
            }
            if (indexFile?.downloadUrl != null && !hasSingleManifest) {
                val raw = String(github.download(indexFile.downloadUrl))
                val items = parseIndexJson(raw, baseRef)
                if (items.isNotEmpty()) return items
            }
        }
        return null
    }

    private fun parseIndexJson(raw: String, ref: RepoRef): List<MarketplaceItem> {
        val baseRef = ref.catalogBase()
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
        val arr = o.optJSONArray("plugins") ?: o.optJSONArray("items") ?: o.optJSONArray("catalog") ?: return emptyList()
        val out = ArrayList<MarketplaceItem>()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val src = p.opt("source")
            val rawPath = when (src) {
                is String -> src.removePrefix("./").trim('/')
                is JSONObject -> src.optString("path").removePrefix("./").trim('/').takeIf { it.isNotBlank() }
                else -> null
            }
                ?: p.optString("path").removePrefix("./").trim('/').takeIf { it.isNotBlank() }
                ?: p.optString("dir").removePrefix("./").trim('/').takeIf { it.isNotBlank() }
                ?: ""
            val zipUrl = p.optString("zip_url")
                .ifBlank { p.optString("zipUrl") }
                .ifBlank { p.optString("download_url") }
                .ifBlank { p.optString("url").takeIf { it.endsWith(".zip", true) }.orEmpty() }
                .trim()
                .takeIf { it.startsWith("http") }
            val fullPath = if (rawPath.isNotBlank()) {
                RepoRef.cleanPluginItemPath(listOf(baseRef.path, rawPath).filter { it.isNotBlank() }.joinToString("/"))
            } else ""
            if (fullPath.isBlank() && zipUrl == null) continue
            val pid = p.optString("id").ifBlank { p.optString("name") }
            val pname = p.optString("displayName").ifBlank { p.optString("name") }.ifBlank { pid }
            if (pname.isBlank()) continue
            val sha256 = p.optString("sha256")
                .ifBlank { p.optString("sha_256") }
                .trim()
                .lowercase()
                .takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } }
            out += MarketplaceItem(
                id = pid,
                name = pname,
                description = p.optString("description"),
                path = fullPath,
                version = p.optString("version"),
                zipUrl = zipUrl,
                toolsCount = p.optInt("mcp_tools", p.optInt("tools_count", p.optInt("toolsCount", 0))),
                skillsCount = p.optInt("skills_count", p.optInt("skillsCount", 0)),
                sha256 = sha256,
            )
        }
        return out
    }

    suspend fun installMarketplaceItem(ref: RepoRef, item: MarketplaceItem): PluginEntity {
        val baseRef = ref.catalogBase()
        val cleanPath = RepoRef.cleanPluginItemPath(item.path)
        val src = "repo:${baseRef.owner}/${baseRef.repo}" + if (cleanPath.isNotBlank()) "/$cleanPath" else ""
        if (item.zipUrl != null) {
            val bytes = downloadUrl(item.zipUrl)
            item.sha256?.let { expected -> verifySha256(bytes, expected, item.name) }
            return installFromZipBytes(bytes, src, item.id.ifBlank { item.name })
        }
        val itemRef = baseRef.copy(path = cleanPath)
        val files = github.downloadTree(itemRef, itemRef.path)
        return install(files, src, item.id.ifBlank { item.name }, forcedId = item.id.takeIf { it.isNotBlank() })
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"

    private fun verifySha256(bytes: ByteArray, expectedHex: String, label: String) {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        val actual = digest.joinToString("") { "%02x".format(it) }
        if (!actual.equals(expectedHex.trim(), ignoreCase = true)) {
            throw SecurityException("SHA-256 mismatch for plugin '$label': expected $expectedHex, got $actual")
        }
    }

    suspend fun installFromGitHub(ref: RepoRef): PluginEntity {
        val files = github.downloadTree(ref, ref.path)
        val fallbackName = ref.path.substringAfterLast('/').ifBlank { ref.repo }
        return install(files, "github:${ref.display}", fallbackName)
    }

    suspend fun update(p: PluginEntity): PluginEntity {
        val src = p.source
        if (src.startsWith("repo:")) {
            val repoDisplay = src.removePrefix("repo:")
            val parsed = RepoRef.parse(repoDisplay)
            val rootRef = RepoRef(parsed?.owner ?: error("Invalid source"), parsed.repo)
            val catalog = runCatching { marketplace(rootRef) }.getOrNull().orEmpty()
            val match = catalog.firstOrNull { it.id == p.id || it.name.equals(p.name, true) }
            if (match != null) {
                val fresh = installMarketplaceItem(rootRef, match)
                if (p.enabled) setEnabled(fresh, true)
                return fresh.copy(enabled = p.enabled)
            }
            val fresh = installFromGitHub(parsed)
            if (p.enabled) setEnabled(fresh, true)
            return fresh.copy(enabled = p.enabled)
        }
        val ref = src.takeIf { it.startsWith("github:") }?.let { RepoRef.parse(it.removePrefix("github:")) }
            ?: throw IllegalStateException("Use Update ZIP to update locally installed ZIP plugins.")
        val fresh = installFromGitHub(ref)
        if (p.enabled) setEnabled(fresh, true)
        return fresh.copy(enabled = p.enabled)
    }

    suspend fun installFromZip(uri: Uri, replacePlugin: PluginEntity? = null): PluginEntity = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read ZIP file")
        val fallbackName = replacePlugin?.name ?: (uri.lastPathSegment ?: "plugin").substringAfterLast('/').substringBeforeLast('.')
        val fresh = installFromZipBytes(bytes, replacePlugin?.source ?: "zip", fallbackName, forcedId = replacePlugin?.id)
        if (replacePlugin?.enabled == true) setEnabled(fresh, true)
        fresh.copy(enabled = replacePlugin?.enabled == true)
    }

    private suspend fun installFromZipBytes(
        archiveBytes: ByteArray,
        source: String,
        fallbackName: String,
        forcedId: String? = null,
    ): PluginEntity = withContext(Dispatchers.IO) {
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(archiveBytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory || e.name.contains("..")) continue
                val bytes = z.readBytes()
                total += bytes.size
                if (total > 30_000_000) throw IllegalStateException("Plugin archive is larger than 30 MB")
                files[e.name] = bytes
            }
        }
        val prefix = files.keys.map { it.substringBefore('/') }.distinct().singleOrNull()
            ?.takeIf { p -> files.keys.all { it.startsWith("$p/") } }
        val norm = if (prefix != null) files.mapKeys { it.key.removePrefix("$prefix/") } else files
        val fallback = fallbackName.ifBlank { prefix ?: "plugin" }
        install(norm, source, fallback, forcedId = forcedId)
    }

    private suspend fun downloadUrl(url: String): ByteArray = withContext(Dispatchers.IO) {
        Http.client.newCall(Request.Builder().url(url).header("User-Agent", "AgentMT").get().build()).await().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("Download failed (HTTP ${r.code})")
            r.body!!.bytes()
        }
    }

    /** Installs directly from pasted plugin/MCP JSON (Claude, Gemini, DeepX, Google Flow, or direct MCP URL). */
    suspend fun installFromJsonOrUrl(raw: String, customName: String? = null): PluginEntity = withContext(Dispatchers.IO) {
        val trimmed = raw.trim()
        val files = LinkedHashMap<String, ByteArray>()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            val hostName = customName?.takeIf { it.isNotBlank() }
                ?: trimmed.removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore('.')
            val mcp = JSONObject().put("mcpServers", JSONObject().put(hostName, JSONObject().put("url", trimmed)))
            files["plugin.json"] = JSONObject().put("name", hostName).put("version", "1.0.0").put("description", "MCP server plugin ($trimmed)").toString(2).toByteArray()
            files[".mcp.json"] = mcp.toString(2).toByteArray()
            return@withContext install(files, "url:$trimmed", hostName)
        }
        val obj = runCatching { JSONObject(trimmed) }.getOrElse {
            throw IllegalStateException("Paste valid plugin JSON or an https:// MCP/GitHub URL")
        }
        val name = customName?.takeIf { it.isNotBlank() }
            ?: obj.optString("name").ifBlank { obj.optJSONObject("mcpServers")?.keys()?.asSequence()?.firstOrNull() ?: "custom-plugin" }
        files["plugin.json"] = obj.toString(2).toByteArray()
        if (obj.has("mcpServers") || obj.has("servers")) {
            files[".mcp.json"] = obj.toString(2).toByteArray()
        } else if (obj.has("url")) {
            files[".mcp.json"] = JSONObject().put("mcpServers", JSONObject().put(name, obj)).toString(2).toByteArray()
        }
        install(files, "json", name)
    }

    private suspend fun install(
        files: Map<String, ByteArray>,
        source: String,
        fallbackName: String = "plugin",
        forcedId: String? = null,
    ): PluginEntity = withContext(Dispatchers.IO) {
        val manifestBytes = MANIFEST_PATHS.firstNotNullOfOrNull { path ->
            files[path] ?: files.entries.firstOrNull { it.key.equals(path, true) }?.value
        }
        val m = manifestBytes?.let { runCatching { JSONObject(String(it)) }.getOrNull() } ?: JSONObject()
        val pkgJson = files["package.json"]?.let { runCatching { JSONObject(String(it)) }.getOrNull() }

        val hasSupportedContent = manifestBytes != null || pkgJson != null || files.keys.any { k ->
            k.endsWith("SKILL.md", true) ||
                k in listOf(".mcp.json", "mcp.json", "mcp_config.json", "manifest.json", "index.js", "server.js", "mcp.js", "server.py") ||
                k.startsWith("skills/") || k.startsWith(".agents/") || k.startsWith("commands/") || k.startsWith("workflows/")
        }
        if (!hasSupportedContent) {
            throw IllegalStateException("No recognized plugin files, skills, commands, or MCP config found.")
        }

        val name = m.optString("name").ifBlank { pkgJson?.optString("name").orEmpty() }.ifBlank { fallbackName }.ifBlank { "plugin" }
        val id = forcedId?.takeIf { it.isNotBlank() }
            ?: m.optString("id").takeIf { it.isNotBlank() }
            ?: name.lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-').ifBlank { "plugin-" + UUID.randomUUID().toString().take(6) }
        val dir = File(root, id)
        if (dir.exists()) dir.deleteRecursively()
        dir.mkdirs()

        val skills = LinkedHashSet<String>()
        val commands = ArrayList<String>()
        val unsupported = LinkedHashSet<String>()

        for ((rawPath, bytes) in files) {
            val path = rawPath.trimStart('/')
            if (path.isBlank()) continue
            // Always persist full runtime/worker files so Node/Python stdio MCP servers and browser assets work.
            write(dir, path, bytes)
            when {
                path.startsWith("skills/") -> {
                    val sub = path.removePrefix("skills/")
                    val sName = if (sub.endsWith(".md") && !sub.contains('/')) sub.removeSuffix(".md") else sub.substringBefore('/')
                    if (sName.isNotBlank()) skills += sName
                    // Normalize flat skills/foo.md -> skills/foo/SKILL.md for SkillStore discovery.
                    if (sub.endsWith(".md") && !sub.contains('/') && !path.endsWith("SKILL.md", true)) {
                        write(dir, "skills/$sName/SKILL.md", bytes)
                    }
                }
                path.startsWith(".agents/skills/") || path.startsWith(".claude/skills/") || path.startsWith(".cursor/skills/") -> {
                    val sub = path.substringAfter("skills/")
                    val sName = sub.substringBefore('/')
                    if (sName.isNotBlank()) skills += sName
                    write(dir, "skills/$sub", bytes)
                }
                path.equals("SKILL.md", true) -> {
                    skills += id
                    write(dir, "skills/$id/SKILL.md", bytes)
                }
                (path.startsWith("commands/") || path.startsWith("workflows/") ||
                    path.startsWith(".claude/commands/") || path.startsWith(".agents/commands/") ||
                    path.startsWith(".gemini/commands/")) && path.endsWith(".md") -> {
                    val relCmd = path.substringAfterLast("commands/").substringAfterLast("workflows/")
                    val cmdName = relCmd.removeSuffix(".md")
                    if (cmdName.isNotBlank()) commands += cmdName
                    write(dir, "commands/$relCmd", bytes)
                }
            }
        }

        // Parse Browser userscripts or extension manifest.json content scripts if bundled.
        val browserScriptCount = countBrowserScripts(files)

        // Preserve previously saved MCP env/headers if reloading/updating, and rebuild server entries.
        val mcpSources = listOfNotNull(
            files[".mcp.json"]?.let { runCatching { JSONObject(String(it)) }.getOrNull() },
            files["mcp.json"]?.let { runCatching { JSONObject(String(it)) }.getOrNull() },
            files["mcp_config.json"]?.let { runCatching { JSONObject(String(it)) }.getOrNull() },
            m.optJSONObject("mcpServers")?.let { JSONObject().put("mcpServers", it) },
            m.optJSONObject("servers")?.let { JSONObject().put("mcpServers", it) },
            m.optJSONObject("mcp")?.optJSONObject("servers")?.let { JSONObject().put("mcpServers", it) },
            m.optJSONObject("mcp")?.takeIf { it.has("command") || it.has("url") || it.has("entry") }?.let {
                JSONObject().put("mcpServers", JSONObject().put(id, it))
            },
        )

        val mcp = ArrayList<Pair<String, String>>()
        db.mcp().deleteForPlugin(id)
        val seenServers = HashSet<String>()
        val linuxWorkDir = "/opt/plugins/$id"

        for (mcpJson in mcpSources) {
            val servers = mcpJson.optJSONObject("mcpServers") ?: mcpJson.optJSONObject("servers") ?: continue
            servers.keys().forEach { key ->
                if (!seenServers.add(key)) return@forEach
                val s = servers.optJSONObject(key) ?: return@forEach
                val url = s.optString("url").ifBlank { s.optString("httpUrl") }.ifBlank { s.optString("serverUrl") }.trim()
                val cmd = s.optString("command").ifBlank { s.optString("cmd") }.trim()
                val argsArr = s.optJSONArray("args")
                val argsStr = if (argsArr != null) (0 until argsArr.length()).joinToString(" ") { shellQuote(argsArr.optString(it)) } else ""
                val envObj = s.optJSONObject("env")
                val envPrefix = buildString {
                    if (envObj != null) {
                        val keys = envObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next().trim()
                            val v = envObj.optString(k)
                            if (k.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")) && v.isNotBlank() && !v.contains("\${")) {
                                append(k).append('=').append(shellQuote(v)).append(' ')
                            }
                        }
                    }
                }
                when {
                    url.startsWith("http") && !url.contains("\${") -> {
                        mcp += key to url
                        db.mcp().upsert(
                            McpServerEntity(UUID.randomUUID().toString(), "$name · $key", url, enabled = false, createdAt = System.currentTimeMillis(), pluginId = id)
                        )
                    }
                    cmd.isNotBlank() -> {
                        val fullCmd = "linux:cd ${shellQuote(linuxWorkDir)} && $envPrefix$cmd $argsStr".trim()
                        mcp += key to fullCmd
                        db.mcp().upsert(
                            McpServerEntity(UUID.randomUUID().toString(), "$name · $key", fullCmd, enabled = false, createdAt = System.currentTimeMillis(), pluginId = id)
                        )
                    }
                    else -> unsupported += "MCP server \"$key\" (needs URL or command)"
                }
            }
        }

        // Detect whether this package is a Chrome WebExtension (worker runs inside WebView ExtensionRuntime with chrome.* shim, NOT Node.js).
        val chromeManifest = files["manifest.json"]?.let { runCatching { JSONObject(String(it)) }.getOrNull() }
            ?: files.entries.firstOrNull { it.key.endsWith("/manifest.json", true) }?.value?.let { runCatching { JSONObject(String(it)) }.getOrNull() }
        val isChromeExtension = chromeManifest != null && (
            chromeManifest.has("manifest_version") ||
                chromeManifest.has("background") ||
                chromeManifest.has("mcp_tools") ||
                chromeManifest.has("content_scripts")
            )

        // Auto-detect Node/Python stdio worker entrypoint ONLY for real Node/Python plugins (never Chrome extension workers).
        if (mcp.isEmpty() && !isChromeExtension) {
            val nodeEntry = listOf(
                m.optString("mcp_entry"),
                m.optString("entry"),
                m.optString("main"),
                pkgJson?.optString("main").orEmpty(),
                "mcp.js",
                "server.js",
                "worker.js",
                "index.js",
                "dist/index.js",
                "src/index.js",
            ).firstOrNull { it.isNotBlank() && files.keys.any { k -> k.equals(it, true) } && (it.endsWith(".js") || it.endsWith(".mjs")) }

            val pyEntry = listOf("mcp_server.py", "server.py", "main.py")
                .firstOrNull { it.isNotBlank() && files.keys.any { k -> k.equals(it, true) } }

            if (nodeEntry != null) {
                val linuxUrl = "linux:cd $linuxWorkDir && node $nodeEntry"
                mcp += "worker" to linuxUrl
                db.mcp().upsert(
                    McpServerEntity(UUID.randomUUID().toString(), "$name · MCP", linuxUrl, enabled = false, createdAt = System.currentTimeMillis(), pluginId = id)
                )
            } else if (pyEntry != null) {
                val linuxUrl = "linux:cd $linuxWorkDir && python3 $pyEntry"
                mcp += "worker" to linuxUrl
                db.mcp().upsert(
                    McpServerEntity(UUID.randomUUID().toString(), "$name · MCP", linuxUrl, enabled = false, createdAt = System.currentTimeMillis(), pluginId = id)
                )
            }
        }

        val declaredTools = m.optJSONArray("tools")?.length()
            ?: m.optJSONArray("mcp_tools")?.length()
            ?: m.optInt("mcp_tools", m.optInt("tools_count", m.optInt("toolsCount", 0)))

        val summary = PluginSummary(
            skills = skills.filter { it.isNotBlank() },
            commands = commands,
            mcp = mcp,
            unsupported = unsupported.toList(),
            browserScripts = browserScriptCount,
            toolsCount = declaredTools,
        )
        val version = m.optString("version").ifBlank { pkgJson?.optString("version").orEmpty() }.ifBlank { "1.0.0" }
        val desc = m.optString("description").ifBlank { pkgJson?.optString("description").orEmpty() }
        val entity = PluginEntity(
            id = id,
            name = name,
            version = version,
            description = desc,
            source = source,
            enabled = false,
            dir = dir.name,
            summaryJson = summary.toJson().toString(),
            installedAt = System.currentTimeMillis(),
        )
        db.plugins().upsert(entity)
        syncToLinux(entity)
        entity
    }

    private fun countBrowserScripts(files: Map<String, ByteArray>): Int {
        var count = files.keys.count { it.endsWith(".user.js", true) }
        val manifest = files["manifest.json"] ?: return count
        val o = runCatching { JSONObject(String(manifest)) }.getOrNull() ?: return count
        count += o.optJSONArray("content_scripts")?.length() ?: 0
        return count
    }

    /** Removes legacy bogus auto-detected `node worker.js` MCP entries for Chrome extension plugins. */
    private suspend fun cleanupExtensionMcpEntries(p: PluginEntity) {
        val dir = File(root, p.dir)
        val manifestFile = dir.walkTopDown().firstOrNull { it.isFile && it.name == "manifest.json" } ?: return
        val manifest = runCatching { JSONObject(manifestFile.readText()) }.getOrNull() ?: return
        val isExt = manifest.has("manifest_version") || manifest.has("background") || manifest.has("mcp_tools") || manifest.has("content_scripts")
        if (!isExt) return
        val hasExplicitMcp = listOf(".mcp.json", "mcp.json", "mcp_config.json").any { File(dir, it).isFile }
        if (hasExplicitMcp) return
        db.mcp().forPlugin(p.id).filter { it.url.startsWith("linux:cd /opt/plugins/") }.forEach {
            db.mcp().delete(it.id)
        }
    }

    suspend fun reload(p: PluginEntity) = withContext(Dispatchers.IO) {
        syncToLinux(p)
        cleanupExtensionMcpEntries(p)
        syncBrowserScripts(p, enabled = p.enabled)
        syncExtensions(p, enabled = p.enabled)
        // Clear cached tool count so MCP servers re-query cleanly on next turn.
        db.mcp().forPlugin(p.id).forEach { srv ->
            db.mcp().upsert(srv.copy(toolsCache = "", lastStatus = null))
        }
    }

    fun syncToLinux(p: PluginEntity) {
        if (!LinuxEnv.ready) return
        runCatching {
            val src = File(root, p.dir)
            if (!src.isDirectory) return
            val dst = LinuxEnv.hostPath("/opt/plugins/${p.dir}")
            dst.mkdirs()
            src.copyRecursively(dst, overwrite = true)
        }
    }

    private fun syncBrowserScripts(p: PluginEntity, enabled: Boolean) {
        val store = userScripts ?: return
        val dir = File(root, p.dir)
        val prefix = "plugin:${p.id}:"
        if (!enabled) {
            store.setEnabledByOrigin(prefix, false)
            return
        }
        val already = store.scripts.value.filter { store.originOf(it.id).startsWith(prefix) }
        if (already.isNotEmpty()) {
            store.setEnabledByOrigin(prefix, true)
            return
        }
        // Import any bundled .user.js or Chrome manifest.json content_scripts
        dir.walkTopDown().filter { it.isFile && it.name.endsWith(".user.js", true) }.forEach { f ->
            runCatching {
                val installed = store.install(f.readText(), "$prefix${f.name}")
                store.setEnabled(installed.id, true)
            }
        }
        val manifest = File(dir, "manifest.json")
        if (manifest.isFile) {
            runCatching {
                val map = LinkedHashMap<String, ByteArray>()
                dir.walkTopDown().filter { it.isFile }.forEach { f ->
                    map[f.relativeTo(dir).path.replace(File.separatorChar, '/')] = f.readBytes()
                }
                ChromeExtInstaller.installFromFilesMap(map, "${prefix}manifest.json", store)
            }
        }
    }

    /**
     * Registers the plugin's manifest.json in the extension store: its `mcp_tools` and background worker become
     * available to the agent while the plugin is enabled, and disappear when it is disabled/uninstalled.
     */
    private fun syncExtensions(p: PluginEntity, enabled: Boolean) {
        val store = extensions ?: return
        val id = "plugin:${p.id}"
        if (!enabled) { store.setEnabled(id, false); return }
        val dir = File(root, p.dir)
        val manifestFile = dir.walkTopDown().firstOrNull { it.isFile && it.name == "manifest.json" } ?: return
        val manifest = runCatching { JSONObject(manifestFile.readText()) }.getOrNull() ?: return
        val ext = store.install(id, manifest, manifestFile.parentFile?.absolutePath ?: dir.absolutePath, enabled = true) ?: return
        store.setEnabled(ext.id, true)
    }

    private fun write(dir: File, rel: String, bytes: ByteArray) {
        val f = File(dir, rel).canonicalFile
        if (!f.path.startsWith(dir.canonicalPath + File.separator)) return
        f.parentFile?.mkdirs(); f.writeBytes(bytes)
    }

    suspend fun setEnabled(p: PluginEntity, enabled: Boolean) {
        db.plugins().upsert(p.copy(enabled = enabled))
        db.mcp().forPlugin(p.id).forEach { db.mcp().upsert(it.copy(enabled = enabled)) }
        withContext(Dispatchers.IO) {
            cleanupExtensionMcpEntries(p)
            if (enabled) syncToLinux(p)
            syncBrowserScripts(p, enabled)
            syncExtensions(p, enabled)
        }
    }

    suspend fun uninstall(p: PluginEntity) {
        withContext(Dispatchers.IO) {
            val prefix = "plugin:${p.id}:"
            userScripts?.deleteByOrigin(prefix)
            extensions?.delete("plugin:${p.id}")
            if (LinuxEnv.ready) runCatching { LinuxEnv.hostPath("/opt/plugins/${p.dir}").deleteRecursively() }
        }
        db.mcp().deleteForPlugin(p.id); db.plugins().delete(p.id); File(root, p.dir).deleteRecursively()
    }

    suspend fun enabledDirs(): List<Pair<String, File>> = db.plugins().all().filter { it.enabled }.map { it.name to File(root, it.dir) }

    suspend fun syncAllEnabled() = withContext(Dispatchers.IO) {
        db.plugins().all().filter { it.enabled }.forEach { p ->
            syncToLinux(p)
            cleanupExtensionMcpEntries(p)
            syncBrowserScripts(p, true)
            syncExtensions(p, true)
        }
    }

    companion object {
        private val SINGLE_MANIFEST_NAMES = setOf(
            ".claude-plugin",
            "plugin.json",
            "agent-plugin.json",
            "gemini-extension.json",
            "extension.json",
        )
        private val MANIFEST_PATHS = listOf(
            ".claude-plugin/plugin.json",
            "plugin.json",
            "agent-plugin.json",
            ".agents/plugin.json",
            "gemini-extension.json",
            ".cursor-plugin/plugin.json",
            "extension.json",
            "manifest.json",
            "package.json",
        )
    }
}
