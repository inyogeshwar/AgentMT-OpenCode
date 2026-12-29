package com.inyogeshwar.agentmt.agent.tools

import com.inyogeshwar.agentmt.feature.browser.UserScriptMeta
import com.inyogeshwar.agentmt.feature.browser.UserScriptStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Installs userscripts from a .zip or folder in the project. Chrome MV3 extension packages cannot run inside
 * Android's WebView, but the userscript inside them (or a Tampermonkey version) can.
 */
class BrowserExtensionTool(private val scripts: UserScriptStore) : Tool {
    override val name = "install_browser_extension"
    override val kind = ToolKind.Write
    override val description = "Install browser extensions from a .zip or folder in the project. Looks for userscripts " +
        "(files with a `// ==UserScript==` header) and installs them into the built-in browser and the agent's browser tools. " +
        "Chrome Web Store MV3 packages cannot run in Android WebView; use their userscript version when available."
    override val schema = schema(
        p("path", "string", "Project-relative path to a .zip or folder containing the extension/userscripts"),
        required = listOf("path"))
    override fun target(args: JSONObject) = args.optString("path")
    override fun summary(args: JSONObject) = "Installed browser scripts from ${target(args).take(60)}"

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
        val src = ctx.ws.resolve(target(args))
        if (!src.exists()) return@withContext ToolResult("Not found: ${target(args)}", true)
        if (src.isFile && (src.name.endsWith(".crx", true) || src.name.endsWith(".zip", true))) {
            return@withContext runCatching {
                val report = com.inyogeshwar.agentmt.feature.browser.ChromeExtInstaller.installFromBytes(
                    src.readBytes(),
                    origin = ctx.ws.rel(src),
                    store = scripts,
                )
                ToolResult(report.note.ifBlank { "Installed ${report.extensionName} (${report.installedScripts.size} script(s))" })
            }.getOrElse {
                ToolResult("Extension install failed: ${it.message ?: it.javaClass.simpleName}", true)
            }
        }
        val dest = File(ctx.ws.root, ".browser-ext").apply { mkdirs() }
        val candidates = ArrayList<File>()
        try {
            if (src.isFile && src.name.endsWith(".zip", true)) {
                val folder = File(dest, src.nameWithoutExtension.replace(Regex("[^A-Za-z0-9._-]"), "_"))
                folder.mkdirs()
                ZipInputStream(src.inputStream().buffered()).use { z ->
                    while (true) {
                        val e = z.nextEntry ?: break
                        if (e.isDirectory) continue
                        val name = e.name.replace('\\', '/')
                        if (!name.endsWith(".js", true)) continue
                        val f = File(folder, name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_"))
                        f.outputStream().use { out -> z.copyTo(out) }
                        candidates += f
                    }
                }
            } else if (src.isDirectory) {
                src.walkTopDown().filter { it.isFile && it.name.endsWith(".js", true) }.take(50).forEach { candidates += it }
            } else return@withContext ToolResult("Expected a .zip file or a folder.", true)
        } catch (e: Exception) {
            return@withContext ToolResult("Could not read ${target(args)}: ${e.message ?: e.javaClass.simpleName}", true)
        }
        if (candidates.isEmpty()) return@withContext ToolResult(
            "No .js userscripts found. Chrome MV3 extensions cannot run in Android WebView — supply a Tampermonkey/Greasemonkey .user.js instead.", true)
        val installed = ArrayList<String>()
        val rejected = ArrayList<String>()
        candidates.forEach { f ->
            val code = runCatching { f.readText() }.getOrNull().orEmpty()
            val meta = UserScriptMeta.parse(code)
            if (meta == null) rejected += f.name
            else { scripts.install(code, ctx.ws.rel(f)); installed += meta.name }
        }
        ToolResult(buildString {
            if (installed.isNotEmpty()) append("Installed: ").append(installed.joinToString(", "))
            if (rejected.isNotEmpty()) append("\nSkipped (no userscript header): ").append(rejected.joinToString(", "))
            if (installed.isEmpty()) append("\nNo valid userscripts. Chrome MV3 packages cannot run in WebView; use a userscript version.")
        }, isError = installed.isEmpty())
    }
}
