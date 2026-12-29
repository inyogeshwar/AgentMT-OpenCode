package com.inyogeshwar.agentmt.feature.browser

import com.inyogeshwar.agentmt.agent.llm.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

data class ChromeExtInstallReport(
    val extensionName: String,
    val installedScripts: List<UserScript>,
    val note: String = "",
    /** Set when the package also declared agent tools (`mcp_tools`) or a background worker. */
    val extension: BrowserExtension? = null,
)

/**
 * Installs Chrome Web Store (.crx) and unpacked/packed .zip WebExtensions into [UserScriptStore]
 * by extracting manifest.json content_scripts (JS + CSS) and injecting a lightweight chrome.* shim.
 */
object ChromeExtInstaller {

    /** Where unpacked extension files land, so a manifest's worker and tools can run later. */
    @Volatile var extensionStore: ExtensionStore? = null

    private const val MAX_EXT_PACKAGE_BYTES = 120_000_000L

    /** Unpacks [entries] under the extension folder and registers the manifest when it declares tools/worker/DNR/popup. */
    private fun registerExtension(
        entries: Map<String, ByteArray>,
        basePrefix: String,
        manifest: JSONObject,
        extId: String,
        origin: String,
        enabledByDefault: Boolean = false,
    ): BrowserExtension? {
        val store = extensionStore ?: return null
        val safeDirName = ExtensionStore.hostOf(extId)
        val dir = java.io.File(store.dir, safeDirName).apply { mkdirs() }
        entries.forEach { (path, data) ->
            val rel = path.removePrefix(basePrefix)
            if (rel.isBlank()) return@forEach
            val f = java.io.File(dir, rel).canonicalFile
            if (!f.path.startsWith(dir.canonicalPath + java.io.File.separator)) return@forEach
            f.parentFile?.mkdirs()
            f.writeBytes(data)
        }
        return store.install(extId, manifest, dir.absolutePath, enabled = enabledByDefault, origin = origin)
    }

    private val EXT_ID_REGEX = Regex("""(?<![a-p])[a-p]{32}(?![a-p])""")

    fun extractExtensionId(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.matches(Regex("^[a-p]{32}$"))) return trimmed
        if (!trimmed.contains("chromewebstore.google.com", true) &&
            !trimmed.contains("chrome.google.com/webstore", true)
        ) return null
        return EXT_ID_REGEX.find(trimmed)?.value
    }

    fun crxDownloadUrl(extId: String): String =
        "https://clients2.google.com/service/update2/crx?response=redirect&prodversion=131.0.0.0&acceptformat=crx2,crx3&x=id%3D${extId}%26uc"

    suspend fun installFromWebStore(
        urlOrId: String,
        store: UserScriptStore,
    ): ChromeExtInstallReport = withContext(Dispatchers.IO) {
        val extId = extractExtensionId(urlOrId)
            ?: error("Could not find a 32-character Chrome extension ID in: $urlOrId")
        val dlUrl = crxDownloadUrl(extId)
        val req = Request.Builder()
            .url(dlUrl)
            .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .get()
            .build()
        Http.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("Chrome Web Store download failed (HTTP ${r.code})")
            val body = r.body ?: error("Empty response from Chrome Web Store")
            installFromStream(body.byteStream(), origin = "cws:$extId", store = store)
        }
    }

    suspend fun installFromStream(
        stream: InputStream,
        origin: String,
        store: UserScriptStore,
    ): ChromeExtInstallReport = withContext(Dispatchers.IO) {
        val tmp = java.io.File.createTempFile("agentmt_ext_", ".pkg")
        try {
            var total = 0L
            stream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_EXT_PACKAGE_BYTES) {
                            error("Extension package too large (>${MAX_EXT_PACKAGE_BYTES / 1_000_000} MB)")
                        }
                        out.write(buf, 0, n)
                    }
                }
            }
            require(total >= 16L) { "Extension package is empty ($total bytes)" }
            val head = ByteArray(minOf(total, 65_536L).toInt())
            tmp.inputStream().use { it.read(head) }
            val headText = head.take(512).toByteArray().toString(Charsets.UTF_8)
            if (headText.contains("==UserScript==")) {
                val script = store.install(tmp.readText(), origin)
                return@withContext ChromeExtInstallReport(script.name, listOf(script))
            }
            val zipOffset = findZipOffset(head)
                ?: error("Not a valid .crx, .zip, or .user.js extension package.")
            tmp.inputStream().buffered().use { fis ->
                var rem = zipOffset.toLong()
                while (rem > 0) {
                    val skipped = fis.skip(rem)
                    if (skipped <= 0) {
                        if (fis.read() < 0) break
                        rem--
                    } else {
                        rem -= skipped
                    }
                }
                installFromZipStream(fis, origin, store)
            }
        } finally {
            tmp.delete()
        }
    }

    fun installFromBytes(
        bytes: ByteArray,
        origin: String,
        store: UserScriptStore,
    ): ChromeExtInstallReport {
        val headText = bytes.take(512).toByteArray().toString(Charsets.UTF_8)
        if (headText.contains("==UserScript==")) {
            val script = store.install(bytes.toString(Charsets.UTF_8), origin)
            return ChromeExtInstallReport(script.name, listOf(script))
        }
        val zipOffset = findZipOffset(bytes)
            ?: error("Not a valid .crx, .zip, or .user.js extension package.")
        return installFromZipStream(ByteArrayInputStream(bytes, zipOffset, bytes.size - zipOffset), origin, store)
    }

    private fun installFromZipStream(
        zipStream: InputStream,
        origin: String,
        store: UserScriptStore,
    ): ChromeExtInstallReport {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(zipStream).use { z ->
            var count = 0
            while (count < 4000) {
                val e = z.nextEntry ?: break
                count++
                if (e.isDirectory) continue
                val path = e.name.replace('\\', '/').trimStart('/')
                val lower = path.lowercase()
                // Skip non-English translation bundles in giant Web Store extensions to keep memory & unpack fast.
                if (lower.contains("/_locales/") && !lower.contains("/_locales/en") && !lower.startsWith("_locales/en")) continue
                if (lower.startsWith("_locales/") && !lower.startsWith("_locales/en")) continue
                if (lower.endsWith(".json") || lower.endsWith(".js") || lower.endsWith(".mjs") ||
                    lower.endsWith(".cjs") || lower.endsWith(".css") || lower.endsWith(".html") ||
                    lower.endsWith(".htm") || lower.endsWith(".svg") || lower.endsWith(".png") ||
                    lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") ||
                    lower.endsWith(".txt")
                ) {
                    val data = z.readBytes()
                    if (data.size <= 15_000_000) entries[path] = data
                }
            }
        }
        return installFromFilesMap(entries, origin, store)
    }

    fun installFromFilesMap(
        entries: Map<String, ByteArray>,
        origin: String,
        store: UserScriptStore,
    ): ChromeExtInstallReport {
        // Locate manifest.json (root or one directory deep)
        val manifestEntry = entries.entries.firstOrNull {
            it.key.equals("manifest.json", true) || it.key.endsWith("/manifest.json", true) && it.key.count { c -> c == '/' } == 1
        }
        if (manifestEntry != null) {
            val basePrefix = manifestEntry.key.substringBeforeLast("manifest.json", "")
            val manifest = JSONObject(manifestEntry.value.toString(Charsets.UTF_8))
            val extName = resolveMsg(manifest.optString("name").ifBlank { "Chrome Extension" }, basePrefix, entries)
            val extDesc = resolveMsg(manifest.optString("description"), basePrefix, entries)
            val extVer = manifest.optString("version")
            val csArr = manifest.optJSONArray("content_scripts") ?: JSONArray()
            val isPluginOrigin = origin.startsWith("plugin:")
            val extId = when {
                isPluginOrigin -> origin.removePrefix("plugin:").substringBefore(":")
                origin.startsWith("cws:") -> origin
                else -> "zip:" + Integer.toHexString(origin.hashCode()) + ":" + extName.lowercase().replace(Regex("[^a-z0-9]+"), "-").take(40)
            }
            // Plugins already register themselves under "plugin:<id>" via PluginManager.syncExtensions; don't double-register!
            val registered = if (isPluginOrigin) null else runCatching {
                registerExtension(entries, basePrefix, manifest, extId, origin = origin, enabledByDefault = true)
            }.getOrNull()

            val installed = ArrayList<UserScript>()
            for (i in 0 until csArr.length()) {
                val cs = csArr.optJSONObject(i) ?: continue
                val matches = jsonStrings(cs.optJSONArray("matches")).ifEmpty { listOf("<all_urls>") }
                val excludes = jsonStrings(cs.optJSONArray("exclude_matches"))
                val runAt = when (cs.optString("run_at")) {
                    "document_start" -> "document-start"
                    "document_idle" -> "document-idle"
                    else -> "document-end"
                }
                val jsFiles = jsonStrings(cs.optJSONArray("js"))
                val cssFiles = jsonStrings(cs.optJSONArray("css"))
                if (jsFiles.isEmpty() && cssFiles.isEmpty()) continue

                val scriptName = if (csArr.length() == 1) extName else "$extName (${i + 1})"
                val header = buildString {
                    appendLine("// ==UserScript==")
                    appendLine("// @name        $scriptName")
                    if (extVer.isNotBlank()) appendLine("// @version     $extVer")
                    if (extDesc.isNotBlank()) appendLine("// @description ${extDesc.replace('\n', ' ').take(160)}")
                    matches.forEach { appendLine("// @match       $it") }
                    excludes.forEach { appendLine("// @exclude-match $it") }
                    appendLine("// @run-at      $runAt")
                    appendLine("// ==/UserScript==")
                }

                val cssBlob = cssFiles.mapNotNull { rel ->
                    findAsset(basePrefix, rel, entries)?.toString(Charsets.UTF_8)
                }.joinToString("\n")

                val jsBlob = jsFiles.mapNotNull { rel ->
                    findAsset(basePrefix, rel, entries)?.toString(Charsets.UTF_8)
                }.joinToString("\n;\n")

                val safeExtId = origin.removePrefix("cws:").replace(Regex("[^A-Za-z0-9_]"), "_")
                val extHost = registered?.let { ExtensionStore.hostOf(it.id) } ?: ExtensionStore.hostOf(extId)
                val fullCode = buildString {
                    append(header).append('\n')
                    append(chromeShim(safeExtId, extHost, extName, extVer)).append('\n')
                    if (cssBlob.isNotBlank()) {
                        append("GM_addStyle(").append(JSONObject.quote(cssBlob)).append(");\n")
                    }
                    if (jsBlob.isNotBlank()) {
                        append(jsBlob).append('\n')
                    }
                }
                installed += store.install(fullCode, origin)
            }

            if (installed.isNotEmpty() || registered != null) {
                val parts = buildList {
                    if (installed.isNotEmpty()) add("${installed.size} content script(s)")
                    if (registered != null && registered.dnrRulesCount > 0) add("${registered.dnrRulesCount} ad-block rule(s)")
                    if (registered != null && registered.defaultPopup.isNotBlank()) add("popup UI")
                    if (registered != null && registered.tools.isNotEmpty()) add("${registered.tools.size} agent tool(s)")
                    if (registered != null && registered.hasBackground) add("background worker")
                }
                return ChromeExtInstallReport(
                    extensionName = extName,
                    installedScripts = installed,
                    note = "Installed $extName" + (if (parts.isNotEmpty()) ": " + parts.joinToString(" · ") + "." else "."),
                    extension = registered,
                )
            }
        }

        // Fallback: scan for any ==UserScript== files inside the zip
        val userScripts = entries.entries
            .filter { it.key.endsWith(".js", true) }
            .mapNotNull { (name, data) ->
                val text = data.toString(Charsets.UTF_8)
                if (UserScriptMeta.parse(text) != null) store.install(text, "$origin:$name") else null
            }
        if (userScripts.isNotEmpty()) {
            return ChromeExtInstallReport(
                extensionName = userScripts.first().name,
                installedScripts = userScripts,
                note = "Installed ${userScripts.size} userscript(s) found in the package.",
            )
        }

        error("This extension has no web content scripts (it only uses Chrome popup/background APIs not available in Android WebView).")
    }

    private fun findZipOffset(b: ByteArray): Int? {
        if (b.size < 4) return null
        // Standard ZIP: PK\x03\x04
        if (b[0] == 0x50.toByte() && b[1] == 0x4B.toByte() && b[2] == 0x03.toByte() && b[3] == 0x04.toByte()) {
            return 0
        }
        // CRX2 / CRX3: starts with "Cr24"
        if (b[0] == 0x43.toByte() && b[1] == 0x72.toByte() && b[2] == 0x32.toByte() && b[3] == 0x34.toByte() && b.size >= 16) {
            val version = readUInt32LE(b, 4)
            if (version == 3L && b.size >= 12) {
                val headerSize = readUInt32LE(b, 8).toInt()
                val off = 12 + headerSize
                if (off in 12 until b.size - 4 && b[off] == 0x50.toByte() && b[off + 1] == 0x4B.toByte()) return off
            } else if (version == 2L && b.size >= 16) {
                val pubLen = readUInt32LE(b, 8).toInt()
                val sigLen = readUInt32LE(b, 12).toInt()
                val off = 16 + pubLen + sigLen
                if (off in 16 until b.size - 4 && b[off] == 0x50.toByte() && b[off + 1] == 0x4B.toByte()) return off
            }
            // Scan first 64 KB for PK\x03\x04 as fallback
            val limit = minOf(b.size - 4, 65_536)
            for (i in 4 until limit) {
                if (b[i] == 0x50.toByte() && b[i + 1] == 0x4B.toByte() && b[i + 2] == 0x03.toByte() && b[i + 3] == 0x04.toByte()) {
                    return i
                }
            }
        }
        return null
    }

    private fun readUInt32LE(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xFF) or
            ((b[off + 1].toLong() and 0xFF) shl 8) or
            ((b[off + 2].toLong() and 0xFF) shl 16) or
            ((b[off + 3].toLong() and 0xFF) shl 24)

    private fun jsonStrings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }

    private fun findAsset(basePrefix: String, rel: String, entries: Map<String, ByteArray>): ByteArray? {
        val clean = rel.replace('\\', '/').trimStart('/', '.')
        return entries[basePrefix + clean] ?: entries[clean]
            ?: entries.entries.firstOrNull { it.key.endsWith("/$clean", true) }?.value
    }

    private fun resolveMsg(raw: String, basePrefix: String, entries: Map<String, ByteArray>): String {
        if (!raw.startsWith("__MSG_") || !raw.endsWith("__")) return raw
        val key = raw.removePrefix("__MSG_").removeSuffix("__")
        val msgBytes = findAsset(basePrefix, "_locales/en/messages.json", entries)
            ?: findAsset(basePrefix, "_locales/en_US/messages.json", entries)
            ?: entries.entries.firstOrNull { it.key.endsWith("/messages.json", true) }?.value
            ?: return raw
        return runCatching {
            val o = JSONObject(msgBytes.toString(Charsets.UTF_8))
            o.optJSONObject(key)?.optString("message")?.takeIf { it.isNotBlank() }
                ?: o.keys().asSequence().firstOrNull { it.equals(key, true) }?.let { k ->
                    o.optJSONObject(k)?.optString("message")?.takeIf { it.isNotBlank() }
                }
        }.getOrNull() ?: raw
    }

    private fun chromeShim(extId: String, extHost: String, name: String, version: String): String {
        val idJson = JSONObject.quote(extId)
        val hostJson = JSONObject.quote(extHost)
        val manifestJson = JSONObject().put("name", name).put("version", version).toString()
        return """
(function(){
  if (typeof window.chrome === 'undefined') window.chrome = {};
  var c = window.chrome;
  var msgListeners = window.__agentmt_cs_listeners = window.__agentmt_cs_listeners || {};
  var hostListeners = msgListeners[$hostJson] = msgListeners[$hostJson] || [];
  if (!window.__agentmt_dispatchRuntimeMsg) {
    window.__agentmt_dispatchRuntimeMsg = function(host, msg) {
      var list = (window.__agentmt_cs_listeners && window.__agentmt_cs_listeners[host]) || [];
      var result = undefined;
      for (var i = 0; i < list.length; i++) {
        try {
          list[i](msg, { id: host }, function(r){ result = r; });
        } catch(e){}
      }
      return result;
    };
  }
  if (!c.runtime) {
    c.runtime = {
      id: $idJson,
      getManifest: function(){ return $manifestJson; },
      getURL: function(p){ return 'https://' + $hostJson + '.extension/' + String(p || '').replace(/^\/+/, ''); },
      sendMessage: function(msg, cb){ if (typeof cb === 'function') try{ cb(null); }catch(e){} return Promise.resolve(null); },
      onMessage: {
        addListener: function(fn){ if (typeof fn === 'function') hostListeners.push(fn); },
        removeListener: function(fn){ var idx = hostListeners.indexOf(fn); if (idx >= 0) hostListeners.splice(idx, 1); }
      },
      lastError: null
    };
  }
  if (!c.i18n) {
    c.i18n = {
      getMessage: function(k){ return k || ''; },
      getUILanguage: function(){ return navigator.language || 'en'; }
    };
  }
  if (!c.storage) {
    var mkStore = function(ns){
      var prefix = '__ext_' + $idJson + '_' + ns + '_';
      return {
        get: function(keys, cb){
          var out = {};
          try {
            var list = Array.isArray(keys) ? keys : (typeof keys === 'string' ? [keys] : (keys && typeof keys === 'object' ? Object.keys(keys) : []));
            if (list.length === 0) {
              for (var i = 0; i < localStorage.length; i++) {
                var k = localStorage.key(i);
                if (k && k.indexOf(prefix) === 0) {
                  var raw = localStorage.getItem(k);
                  try { out[k.slice(prefix.length)] = JSON.parse(raw); } catch(e) { out[k.slice(prefix.length)] = raw; }
                }
              }
            } else {
              list.forEach(function(k){
                var raw = localStorage.getItem(prefix + k);
                if (raw !== null) {
                  try { out[k] = JSON.parse(raw); } catch(e) { out[k] = raw; }
                } else if (keys && typeof keys === 'object' && !Array.isArray(keys) && k in keys) {
                  out[k] = keys[k];
                }
              });
            }
          } catch(e) {}
          if (typeof cb === 'function') try{ cb(out); }catch(e){}
          return Promise.resolve(out);
        },
        set: function(items, cb){
          try {
            if (items && typeof items === 'object') {
              Object.keys(items).forEach(function(k){ localStorage.setItem(prefix + k, JSON.stringify(items[k])); });
            }
          } catch(e) {}
          if (typeof cb === 'function') try{ cb(); }catch(e){}
          return Promise.resolve();
        },
        remove: function(keys, cb){
          try {
            var list = Array.isArray(keys) ? keys : [keys];
            list.forEach(function(k){ localStorage.removeItem(prefix + k); });
          } catch(e) {}
          if (typeof cb === 'function') try{ cb(); }catch(e){}
          return Promise.resolve();
        }
      };
    };
    c.storage = {
      local: mkStore('local'),
      sync: mkStore('sync'),
      session: mkStore('session'),
      onChanged: { addListener: function(){}, removeListener: function(){} }
    };
  }
})();
""".trimIndent()
    }
}
