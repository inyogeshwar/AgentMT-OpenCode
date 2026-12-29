package com.inyogeshwar.agentmt.feature.browser

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Runs an extension's background worker (`manifest.background.service_worker`, `scripts`, or `page`) in an off-screen
 * WebView served from the extension folder, with a `chrome.*` shim, and also hosts extension popup/options UI pages.
 *
 * Covers what both agent extensions (`mcp_tools`) and real Chrome extensions use: `runtime`, `storage`
 * (local/session/sync with Promises), `tabs` (query/get/create/update/sendMessage over the shared browser),
 * `scripting.executeScript` (supporting both `func + args` and `files`), `cookies`, `permissions`, `windows`,
 * `alarms`, `downloads`, `contextMenus`, `notifications`.
 */
class ExtensionRuntime(
    private val context: Context,
    private val store: ExtensionStore,
    private val browser: BrowserController,
) {
    private inner class Worker(val ext: BrowserExtension) {
        var web: WebView? = null
        val ready = CompletableDeferred<Unit>()
        val toolCalls = ConcurrentHashMap<String, CompletableDeferred<String>>()
        var seq = 0
        @Volatile var lastError: String? = null
    }

    private val workers = ConcurrentHashMap<String, Worker>()
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val running: List<String> get() = workers.keys.toList()
    fun isRunning(extId: String): Boolean = workers.containsKey(extId)
    fun lastErrorOf(extId: String): String? = workers[extId]?.lastError

    /** Starts (or restarts) the extension's worker. */
    suspend fun start(ext: BrowserExtension): String = withContext(Dispatchers.Main) { startOnMain(ext) }

    private fun startOnMain(ext: BrowserExtension): String {
        workers.remove(ext.id)?.web?.let { runCatching { it.destroy() } }
        val w = Worker(ext)
        workers[ext.id] = w
        val manifest = readManifest(ext)
        val bg = manifest?.optJSONObject("background")
        val swEntry = bg?.optString("service_worker")?.takeIf { it.isNotBlank() }
        val scriptsArr = bg?.optJSONArray("scripts")
        val pageEntry = bg?.optString("page")?.takeIf { it.isNotBlank() }
        val module = bg?.optString("type") == "module"

        val bodyScripts = when {
            swEntry != null -> """<script ${if (module) "type=\"module\"" else ""} src="/${escape(cleanRel(swEntry))}"></script>"""
            scriptsArr != null && scriptsArr.length() > 0 -> buildString {
                for (i in 0 until scriptsArr.length()) {
                    val s = scriptsArr.optString(i).takeIf { it.isNotBlank() } ?: continue
                    append("""<script ${if (module) "type=\"module\"" else ""} src="/${escape(cleanRel(s))}"></script>""").append('\n')
                }
            }
            pageEntry != null -> {
                val htmlFile = File(ext.dir, cleanRel(pageEntry))
                val pageHtml = runCatching { htmlFile.readText() }.getOrDefault("")
                if (pageHtml.isNotBlank()) {
                    val injected = """<script>$SHIM_JS</script>"""
                    val finalHtml = if (pageHtml.contains("<head>", true)) {
                        pageHtml.replaceFirst(Regex("<head>", RegexOption.IGNORE_CASE), "<head>$injected")
                    } else {
                        injected + pageHtml
                    }
                    val web = createExtensionWebView(w, blockImages = true)
                    w.web = web
                    web.loadDataWithBaseURL("https://${hostOf(ext.id)}.extension/", finalHtml, "text/html", "utf-8", null)
                    return "Started ${ext.name} background page ($pageEntry)."
                }
                ""
            }
            else -> ""
        }
        if (bodyScripts.isBlank()) {
            w.ready.completeExceptionally(IllegalStateException("No background worker script"))
            return "No background worker script in ${ext.name}."
        }
        val html = """
            <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"></head><body>
            <script>$SHIM_JS</script>
            $bodyScripts
            </body></html>
        """.trimIndent()
        val web = createExtensionWebView(w, blockImages = true)
        w.web = web
        web.loadDataWithBaseURL("https://${hostOf(ext.id)}.extension/", html, "text/html", "utf-8", null)
        return "Started ${ext.name} worker."
    }

    /** Creates an interactive WebView to display an extension's popup.html / options.html in a sheet or dialog. */
    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    fun createPopupWebView(ext: BrowserExtension, entryPath: String = ext.defaultPopup): WebView {
        val w = Worker(ext)
        val web = createExtensionWebView(w, blockImages = false)
        val clean = cleanRel(entryPath).ifBlank { "popup.html" }
        val file = File(ext.dir, clean)
        val rawHtml = runCatching { file.readText() }.getOrElse {
            "<html><body style='font-family:sans-serif;padding:16px'><h3>${ext.name}</h3><p>Popup file not found: $clean</p></body></html>"
        }
        val shimTag = "<script>$SHIM_JS</script>"
        val htmlMatch = Regex("<html[^>]*>", RegexOption.IGNORE_CASE).find(rawHtml)
        val patched = when {
            rawHtml.contains("<head>", true) -> rawHtml.replaceFirst(Regex("<head>", RegexOption.IGNORE_CASE), "<head>$shimTag")
            htmlMatch != null -> rawHtml.replaceRange(htmlMatch.range, "${htmlMatch.value}<head>$shimTag</head>")
            else -> "$shimTag$rawHtml"
        }
        web.loadDataWithBaseURL("https://${hostOf(ext.id)}.extension/$clean", patched, "text/html", "utf-8", null)
        return web
    }

    /** Stops the extension's worker. Safe from any thread: the WebView is destroyed on the main thread. */
    fun stop(extId: String) {
        val w = workers.remove(extId) ?: return
        val destroy = { w.web?.let { runCatching { it.destroy() } }; Unit }
        if (Looper.myLooper() == Looper.getMainLooper()) destroy() else main.post(destroy)
    }

    fun stopAll() = workers.keys.toList().forEach { stop(it) }

    private fun hostOf(id: String): String = ExtensionStore.hostOf(id)
    private fun cleanRel(path: String): String = path.trim().removePrefix("./").trimStart('/').replace('\\', '/')

    /** True when the extension may touch [url]: it declared `scripting` and a host permission that matches. */
    private fun mayScript(ext: BrowserExtension, url: String): Boolean {
        val manifest = readManifest(ext)
        val perms = ext.permissions
        if ("scripting" !in perms && "activeTab" !in perms && "tabs" !in perms) return false
        val hosts = buildList {
            manifest?.optJSONArray("host_permissions")?.let { a -> for (i in 0 until a.length()) add(a.optString(i)) }
            perms.filter { it.contains("://") || it == "<all_urls>" }.forEach { add(it) }
        }
        if (hosts.isEmpty()) return "activeTab" in perms || "scripting" in perms
        return hosts.any { matchPattern(it, url) }
    }

    private fun matchPattern(pattern: String, url: String): Boolean {
        if (pattern == "<all_urls>" || pattern == "*://*/*") return url.startsWith("http")
        val m = Regex("^(\\*|https?)://([^/]+)(/.*)?$").find(pattern) ?: return false
        val scheme = m.groupValues[1]
        val host = m.groupValues[2].lowercase()
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        if (u.scheme != "http" && u.scheme != "https") return false
        if (scheme != "*" && scheme != u.scheme) return false
        val h = u.host?.lowercase() ?: return false
        return when {
            host == "*" -> true
            host.startsWith("*.") -> h == host.removePrefix("*.") || h.endsWith(host.removePrefix("*"))
            else -> h == host
        }
    }

    private fun escape(s: String) = s.replace("\"", "%22").replace("<", "%3C").replace(">", "%3E").replace("#", "%23")

    private fun readManifest(ext: BrowserExtension): JSONObject? =
        runCatching { JSONObject(File(ext.dir, "manifest.json").readText()) }.getOrNull()

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun createExtensionWebView(w: Worker, blockImages: Boolean): WebView {
        val web = WebView(context.applicationContext)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkImage = blockImages
            mediaPlaybackRequiresUserGesture = true
        }
        web.addJavascriptInterface(Bridge(w), "agentmt")
        web.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    w.lastError = "${m.message()} (${m.sourceId().substringAfterLast('/')}:${m.lineNumber()})".take(300)
                }
                return true
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val u = request.url
                if (u.host != "${hostOf(w.ext.id)}.extension") return null
                val rawPath = u.path?.let { cleanRel(it) }?.ifBlank { "index.html" } ?: return null
                val root = File(w.ext.dir).canonicalFile
                val f = File(root, rawPath).canonicalFile
                if (!f.path.startsWith(root.path + File.separator) || !f.isFile) return null
                return WebResourceResponse(
                    mime(rawPath),
                    "utf-8",
                    200,
                    "OK",
                    emptyMap(),
                    ByteArrayInputStream(f.readBytes()),
                )
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (!w.ready.isCompleted) w.ready.complete(Unit)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                if (request.isForMainFrame) {
                    w.lastError = error.description?.toString()
                    if (!w.ready.isCompleted) w.ready.completeExceptionally(IllegalStateException(w.lastError))
                }
            }
        }
        return web
    }

    private fun mime(path: String) = when (path.substringAfterLast('.', "").lowercase()) {
        "js", "mjs", "cjs" -> "application/javascript"
        "json" -> "application/json"
        "css" -> "text/css"
        "html", "htm" -> "text/html"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "md", "txt" -> "text/plain"
        else -> "application/octet-stream"
    }

    /** The `agentmt` object the shim calls into; every method is bridged from the worker or popup page. */
    private inner class Bridge(private val w: Worker) {
        @JavascriptInterface fun ready() {
            // Kept for backwards compatibility; actual ready completes on onPageFinished so module scripts finish registering.
        }

        @JavascriptInterface fun resolveCall(id: String, text: String) {
            w.toolCalls.remove(id)?.complete(text)
        }

        @JavascriptInterface fun rejectCall(id: String, error: String) {
            w.toolCalls.remove(id)?.complete(JSONObject().put("__error", error).toString())
        }

        @JavascriptInterface fun openUrl(url: String) {
            scope.launch { runCatching { browser.open(url) } }
        }

        @JavascriptInterface fun tabsList(): String = JSONObject().put("tabs", JSONArray().apply {
            browser.tabs.value.forEach { t ->
                put(JSONObject().put("id", t.id).put("url", t.url).put("title", t.title).put("active", t.id == browser.activeTabId.value))
            }
        }).toString()

        @JavascriptInterface fun extensionInfo(): String = JSONObject()
            .put("id", w.ext.id).put("host", hostOf(w.ext.id)).put("name", w.ext.name).put("version", w.ext.version)
            .put("permissions", JSONArray(w.ext.permissions)).toString()

        /** Runs JS (sync or async) in one tab and hands a JSON-wrapped result back to the worker's pending promise. */
        @JavascriptInterface fun runInTab(tabId: String, code: String, callId: String) {
            scope.launch {
                val targetId = tabId.takeIf { it.isNotBlank() && it != "undefined" && it != "null" }
                    ?: browser.activeTabId.value.orEmpty()
                val tabUrl = browser.tabs.value.firstOrNull { it.id == targetId }?.url.orEmpty()
                val res = when {
                    tabUrl.isBlank() -> JSONObject().put("error", "No active page open in tab '$targetId'.").toString()
                    !mayScript(w.ext, tabUrl) -> JSONObject().put("error", "${w.ext.name} has no scripting/host permission for $tabUrl").toString()
                    else -> {
                        val raw = withTimeoutOrNull(15_000) { browser.runJsInTab(targetId, code) }
                        raw ?: JSONObject().put("error", "Tab script timed out").toString()
                    }
                }
                main.post { w.web?.evaluateJavascript("window.__agentmt_tab_result(${JSONObject.quote(callId)}, ${JSONObject.quote(res)})", null) }
            }
        }

        /** Executes extension-local JS file(s) (`files: [...]`) inside a tab. */
        @JavascriptInterface fun runFilesInTab(tabId: String, filesJson: String, callId: String) {
            scope.launch {
                val targetId = tabId.takeIf { it.isNotBlank() && it != "undefined" && it != "null" }
                    ?: browser.activeTabId.value.orEmpty()
                val tabUrl = browser.tabs.value.firstOrNull { it.id == targetId }?.url.orEmpty()
                val res = when {
                    tabUrl.isBlank() -> JSONObject().put("error", "No active page open in tab '$targetId'.").toString()
                    !mayScript(w.ext, tabUrl) -> JSONObject().put("error", "${w.ext.name} has no scripting/host permission for $tabUrl").toString()
                    else -> {
                        val root = File(w.ext.dir).canonicalFile
                        val arr = runCatching { JSONArray(filesJson) }.getOrNull() ?: JSONArray()
                        val combined = buildString {
                            for (i in 0 until arr.length()) {
                                val rel = cleanRel(arr.optString(i))
                                if (rel.isBlank()) continue
                                val f = File(root, rel).canonicalFile
                                if (f.path.startsWith(root.path + File.separator) && f.isFile) {
                                    append(f.readText()).append("\n;\n")
                                }
                            }
                        }
                        if (combined.isBlank()) JSONObject().put("error", "No matching extension script files found").toString()
                        else withTimeoutOrNull(15_000) { browser.runJsInTab(targetId, combined) }
                            ?: JSONObject().put("error", "Tab script timed out").toString()
                    }
                }
                main.post { w.web?.evaluateJavascript("window.__agentmt_tab_result(${JSONObject.quote(callId)}, ${JSONObject.quote(res)})", null) }
            }
        }

        /** Sends a runtime message from worker/popup to content scripts running in [tabId]. */
        @JavascriptInterface fun sendToTab(tabId: String, msgJson: String, callId: String) {
            scope.launch {
                val targetId = tabId.takeIf { it.isNotBlank() && it != "undefined" && it != "null" }
                    ?: browser.activeTabId.value.orEmpty()
                val hostJson = JSONObject.quote(hostOf(w.ext.id))
                val js = "window.__agentmt_dispatchRuntimeMsg ? window.__agentmt_dispatchRuntimeMsg($hostJson, $msgJson) : undefined"
                val raw = withTimeoutOrNull(10_000) { browser.evalInTab(targetId, js) }.orEmpty()
                main.post { w.web?.evaluateJavascript("window.__agentmt_tab_result(${JSONObject.quote(callId)}, ${JSONObject.quote(raw)})", null) }
            }
        }

        @JavascriptInterface fun cookiesGetAll(url: String): String = runCatching {
            val raw = CookieManager.getInstance().getCookie(url).orEmpty()
            val arr = JSONArray()
            raw.split(';').forEach { part ->
                val p = part.trim()
                val eq = p.indexOf('=')
                if (eq > 0) {
                    arr.put(JSONObject().put("name", p.substring(0, eq).trim()).put("value", p.substring(eq + 1).trim()))
                }
            }
            arr.toString()
        }.getOrDefault("[]")

        @JavascriptInterface fun storageGet(kind: String, keys: String): String = runCatching {
            val o = JSONObject(storage(w.ext, kind).readText().ifBlank { "{}" })
            val out = JSONObject()
            val wanted = runCatching { JSONArray(keys) }.getOrNull()
            if (wanted == null) o.keys().forEach { k -> out.put(k, o.get(k)) }
            else for (i in 0 until wanted.length()) {
                val k = wanted.optString(i)
                if (o.has(k)) out.put(k, o.get(k))
            }
            out.toString()
        }.getOrDefault("{}")

        @JavascriptInterface fun storageSet(kind: String, values: String) = runCatching {
            val f = storage(w.ext, kind)
            val o = JSONObject(f.readText().ifBlank { "{}" })
            val add = JSONObject(values)
            add.keys().forEach { k -> o.put(k, add.get(k)) }
            f.writeText(o.toString())
        }

        @JavascriptInterface fun storageRemove(kind: String, keys: String) = runCatching {
            val f = storage(w.ext, kind)
            val o = JSONObject(f.readText().ifBlank { "{}" })
            runCatching { JSONArray(keys) }.getOrNull()?.let { a -> for (i in 0 until a.length()) o.remove(a.optString(i)) }
            f.writeText(o.toString())
        }

        @JavascriptInterface fun storageClear(kind: String) = runCatching { storage(w.ext, kind).writeText("{}") }
    }

    private fun storage(ext: BrowserExtension, kind: String): File {
        val area = if (kind == "session") "session" else "local"
        return File(context.filesDir, "extensions/storage/${hostOf(ext.id)}/$area.json").apply { parentFile?.mkdirs() }
    }

    /**
     * Calls one manifest tool: starts the worker when needed, dispatches an `agentmt-tool` event, waits for the shim's
     * answer. Returns (text, null) on success or (null, error).
     */
    suspend fun callTool(ext: BrowserExtension, tool: String, args: JSONObject): Pair<String?, String?> = withContext(Dispatchers.Main) {
        var w = workers[ext.id]
        if (w == null) {
            startOnMain(ext)
            w = workers[ext.id]
        }
        if (w == null) return@withContext null to "Could not start ${ext.name}"
        val ready = withTimeoutOrNull(12_000) { runCatching { w.ready.await() }.isSuccess }
        if (ready != true) return@withContext null to "Extension ${ext.name} did not start: ${w.lastError ?: "worker never became ready"}"
        val web = w.web ?: return@withContext null to "${ext.name} worker is not running"
        val callId = "${ext.id}-${w.seq++}"
        val d = CompletableDeferred<String>()
        w.toolCalls[callId] = d
        val payload = JSONObject().put("tool", tool).put("args", args).put("id", callId)
        web.evaluateJavascript("window.dispatchEvent(new CustomEvent('agentmt-tool',{detail:${JSONObject.quote(payload.toString())}}))", null)
        val raw = withTimeoutOrNull(60_000) { d.await() }
        w.toolCalls.remove(callId)
        if (raw == null) return@withContext null to "Extension ${ext.name} did not answer '$tool' within 60s${w.lastError?.let { ": $it" } ?: ""}"
        val o = runCatching { JSONObject(raw) }.getOrNull()
        if (o?.has("__error") == true) return@withContext null to o.optString("__error")
        raw to null
    }

    companion object {
        /** chrome.* subset plus the tool dispatcher, injected before the worker or popup script. */
        private const val SHIM_JS = """
(function(){
 var seq = 0, tabPending = {}, msgListeners = [], handlers = {};
 var info = JSON.parse(agentmt.extensionInfo());
 window.__agentmt_tab_result = function(id, text) {
   var p = tabPending[id]; if (!p) return; delete tabPending[id]; p(text);
 };
 window.__agentmt_register = function(name, fn) { handlers[name] = fn; };
 var store = {
   get: function(kind, keys) {
     var v = JSON.parse(agentmt.storageGet(kind, JSON.stringify(keys == null ? null : (Array.isArray(keys) ? keys : (typeof keys === 'object' ? Object.keys(keys) : [keys])))));
     if (keys == null) return v;
     if (typeof keys === 'string') { var o = {}; if (v[keys] !== undefined) o[keys] = v[keys]; return o; }
     if (Array.isArray(keys)) return v;
     var out = {}; Object.keys(keys).forEach(function(k){ out[k] = v[k] === undefined ? keys[k] : v[k]; }); return out;
   },
   set: function(kind, items) { agentmt.storageSet(kind, JSON.stringify(items || {})); },
   remove: function(kind, keys) { agentmt.storageRemove(kind, JSON.stringify(Array.isArray(keys) ? keys : [keys])); },
   clear: function(kind) { agentmt.storageClear(kind); }
 };
 function area(kind) {
   return {
     get: function(keys, cb) { var r = store.get(kind, keys); if (cb) { cb(r); return; } return Promise.resolve(r); },
     set: function(items, cb) { store.set(kind, items); if (cb) cb(); return Promise.resolve(); },
     remove: function(keys, cb) { store.remove(kind, keys); if (cb) cb(); return Promise.resolve(); },
     clear: function(cb) { store.clear(kind); if (cb) cb(); return Promise.resolve(); }
   };
 }
 var runtime = {
   id: info.id, lastError: null,
   getManifest: function() { return {name: info.name, version: info.version, manifest_version: 3, permissions: info.permissions}; },
   getURL: function(p) { return 'https://' + info.host + '.extension/' + String(p || '').replace(/^\/+/, ''); },
   onMessage: { addListener: function(f) { msgListeners.push(f); }, removeListener: function(f) { msgListeners = msgListeners.filter(function(x){ return x !== f; }); } },
   onInstalled: { addListener: function(f) { setTimeout(function(){ try{ f({reason: 'install'}); }catch(e){} }, 50); } },
   onStartup: { addListener: function(f) { setTimeout(function(){ try{ f(); }catch(e){} }, 50); } },
   sendMessage: function(msg, cb) {
     var responses = msgListeners.map(function(f){ try { return f(msg, {}, function(){}); } catch (e) { return undefined; } }).filter(function(x){ return x !== undefined; });
     var r = responses[0]; if (cb) cb(r); return Promise.resolve(r);
   },
   connect: function() { return { postMessage: function(){}, onMessage: { addListener: function(){}, removeListener: function(){} }, onDisconnect: { addListener: function(){} }, disconnect: function(){} }; },
   getPlatformInfo: function(cb) { var r = {os: 'android', arch: 'arm64'}; if (cb) cb(r); return Promise.resolve(r); }
 };
 var tabs = {
   query: function(q, cb) {
     var r = JSON.parse(agentmt.tabsList()).tabs.map(function(t){ return {id: t.id, url: t.url, title: t.title, active: t.active, windowId: 1}; });
     if (q && q.active) r = r.filter(function(t){ return t.active; });
     if (q && q.url) r = r.filter(function(t){ return t.url === q.url; });
     if (cb) { cb(r); return; } return Promise.resolve(r);
   },
   get: function(id, cb) {
     var r = JSON.parse(agentmt.tabsList()).tabs.filter(function(t){ return String(t.id) === String(id); })[0];
     if (cb) { cb(r); return; } return Promise.resolve(r);
   },
   create: function(o, cb) { if (o && o.url) agentmt.openUrl(o.url); var t = {id: 'tab-new', url: (o && o.url) || ''}; if (cb) cb(t); return Promise.resolve(t); },
   update: function(id, o, cb) { if (o && o.url) agentmt.openUrl(o.url); var t = {id: id, url: (o && o.url) || ''}; if (cb) cb(t); return Promise.resolve(t); },
   sendMessage: function(id, msg, cb) {
     var cid = 'msg-' + (seq++);
     return new Promise(function(res) {
       tabPending[cid] = function(raw) {
         var parsed = undefined;
         try { parsed = raw ? JSON.parse(raw) : undefined; } catch(e) { parsed = raw; }
         if (cb) cb(parsed); res(parsed);
       };
       agentmt.sendToTab(String(id || ''), JSON.stringify(msg === undefined ? null : msg), cid);
     });
   },
   onUpdated: { addListener: function(){}, removeListener: function(){} }
 };
 var scripting = {
   executeScript: function(o, cb) {
     var cid = 'tab-' + (seq++);
     var tid = String((o && o.target && o.target.tabId) || '');
     return new Promise(function(res, rej) {
       tabPending[cid] = function(raw) {
         var obj = null;
         try { obj = JSON.parse(raw); } catch(e) {}
         if (obj && obj.error) {
           runtime.lastError = { message: obj.error };
           var errOut = [{result: undefined, error: obj.error}];
           if (cb) cb(errOut);
           res(errOut);
           return;
         }
         runtime.lastError = null;
         var val = obj && ('value' in obj) ? obj.value : raw;
         var r = [{result: val}];
         if (cb) cb(r);
         res(r);
       };
       if (o && o.files && o.files.length) {
         agentmt.runFilesInTab(tid, JSON.stringify(o.files), cid);
         return;
       }
       var argsJson = JSON.stringify((o && o.args) || []);
       var code = o && o.func ? 'return await (' + o.func.toString() + ').apply(null, ' + argsJson + ');' : '';
       agentmt.runInTab(tid, code, cid);
     });
   }
 };
 var cookies = {
   get: function(details, cb) {
     var all = JSON.parse(agentmt.cookiesGetAll((details && details.url) || ''));
     var hit = all.filter(function(c){ return c.name === (details && details.name); })[0] || null;
     if (cb) cb(hit); return Promise.resolve(hit);
   },
   getAll: function(details, cb) {
     var all = JSON.parse(agentmt.cookiesGetAll((details && details.url) || ''));
     if (cb) cb(all); return Promise.resolve(all);
   }
 };
 var permissions = {
   contains: function(p, cb) { if (cb) cb(true); return Promise.resolve(true); },
   request: function(p, cb) { if (cb) cb(true); return Promise.resolve(true); },
   getAll: function(cb) { var r = {permissions: info.permissions || [], origins: ['<all_urls>']}; if (cb) cb(r); return Promise.resolve(r); }
 };
 var windows = {
   getCurrent: function(cb) { var w = {id: 1, focused: true, type: 'normal'}; if (cb) cb(w); return Promise.resolve(w); },
   getLastFocused: function(cb) { var w = {id: 1, focused: true, type: 'normal'}; if (cb) cb(w); return Promise.resolve(w); }
 };
 var contextMenus = { create: function(){}, removeAll: function(cb){ if(cb) cb(); return Promise.resolve(); }, onClicked: { addListener: function(){} } };
 var notifications = { create: function(id, o, cb){ if(cb) cb(id||'n1'); return Promise.resolve(id||'n1'); } };
 var alarmListeners = [];
 var alarms = {
   create: function(name, o) {
     var ms = ((o && o.periodInMinutes) || (o && o.delayInMinutes) || 1) * 60000;
     setTimeout(function(){ alarmListeners.forEach(function(f){ f({name: name}); }); }, ms);
   },
   clear: function(name, cb) { if (cb) cb(true); return Promise.resolve(true); },
   onAlarm: { addListener: function(f) { alarmListeners.push(f); } }
 };
 var downloads = { download: function(o, cb) { if (o && o.url) agentmt.openUrl(o.url); var id = seq++; if (cb) cb(id); return Promise.resolve(id); } };
 var chromeObj = {
   runtime: runtime,
   storage: { local: area('local'), session: area('session'), sync: area('local'), onChanged: { addListener: function(){}, removeListener: function(){} } },
   tabs: tabs,
   scripting: scripting,
   cookies: cookies,
   permissions: permissions,
   windows: windows,
   contextMenus: contextMenus,
   notifications: notifications,
   alarms: alarms,
   downloads: downloads,
   action: { onClicked: { addListener: function(){} }, setBadgeText: function(){} },
   browserAction: { onClicked: { addListener: function(){} }, setBadgeText: function(){} }
 };
 try { window.chrome = chromeObj; } catch (e) {}
 window.browser = window.browser || chromeObj;
 window.addEventListener('agentmt-tool', function(ev) {
   var d = JSON.parse(ev.detail), id = d.id;
   var h = handlers[d.tool];
   if (!h) {
     setTimeout(function(){
       var h2 = handlers[d.tool];
       if (!h2) { agentmt.rejectCall(id, 'Unknown tool ' + d.tool); return; }
       Promise.resolve().then(function(){ return h2(d.args || {}); })
         .then(function(text){ agentmt.resolveCall(id, typeof text === 'string' ? text : JSON.stringify(text)); })
         .catch(function(e){ agentmt.rejectCall(id, String(e && e.message || e)); });
     }, 250);
     return;
   }
   Promise.resolve().then(function(){ return h(d.args || {}); })
     .then(function(text){ agentmt.resolveCall(id, typeof text === 'string' ? text : JSON.stringify(text)); })
     .catch(function(e){ agentmt.rejectCall(id, String(e && e.message || e)); });
 });
 agentmt.ready();
})();
"""
    }
}
