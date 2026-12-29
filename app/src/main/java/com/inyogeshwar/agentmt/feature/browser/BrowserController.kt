package com.inyogeshwar.agentmt.feature.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

data class BrowserTab(
    val id: String,
    val title: String = "New tab",
    val url: String = "",
    val progress: Int = 100,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val desktop: Boolean = false,
    val error: String? = null,
    val blockedCount: Int = 0,
)

data class RecentVisit(
    val url: String,
    val title: String,
    val visitedAt: Long = System.currentTimeMillis(),
)

/**
 * Shared multi-tab in-app browser. The user browses and switches tabs on the Browser screen;
 * the agent drives any tab (same cookies, same logins) through the browser tools, even while closed.
 */
class BrowserController(
    private val context: Context,
    val scripts: UserScriptStore,
    private val settings: com.inyogeshwar.agentmt.data.prefs.SettingsStore? = null,
    val credentials: BrowserCredentialStore? = null,
) {
    private val tabViews = LinkedHashMap<String, WebView>()
    private val tabMeta = LinkedHashMap<String, BrowserTab>()
    private val tabUrls = java.util.concurrent.ConcurrentHashMap<String, String>()
    private var nextTabSeq = 1
    private val _tabs = MutableStateFlow<List<BrowserTab>>(emptyList())
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()
    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()
    private val _agentTabId = MutableStateFlow<String?>(null)
    /** Dedicated tab driven by the agent so the user can keep browsing in another tab uninterrupted. */
    val agentTabId: StateFlow<String?> = _agentTabId.asStateFlow()

    private val currentWeb: WebView? get() = _activeTabId.value?.let { tabViews[it] }
    val url = MutableStateFlow("")
    val title = MutableStateFlow("")
    val progress = MutableStateFlow(100)
    val canGoBack = MutableStateFlow(false)
    val canGoForward = MutableStateFlow(false)
    val desktop = MutableStateFlow(false)
    val pageError = MutableStateFlow<String?>(null)
    val blockedAdsCount = MutableStateFlow(0)
    val adBlockRulesCount = MutableStateFlow(0)
    val tabThumbs = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    private val historyFile = java.io.File(context.filesDir, "browser_history.json")
    val recentHistory = MutableStateFlow(loadHistory())
    private val downloadsFile = java.io.File(context.filesDir, "browser_downloads.json")
    val downloads = MutableStateFlow(BrowserDownloads.load(downloadsFile))
    val latestDownload = MutableStateFlow<BrowserDownload?>(null)
    private val pendingBlobs = java.util.concurrent.ConcurrentHashMap<String, Triple<String, String?, String?>>()

    @androidx.annotation.Keep
    private inner class DownloadJsBridge {
        @Suppress("unused")
        @android.webkit.JavascriptInterface
        fun onBlobReady(token: String, dataUrl: String) {
            val meta = pendingBlobs.remove(token) ?: return
            ioScope.launch {
                val decoded = BrowserDownloads.decodeDataUri(dataUrl) ?: return@launch
                val resolvedMime = meta.second?.takeIf { it.isNotBlank() } ?: decoded.first
                val entry = BrowserDownloads.saveBytesDownload(
                    ctx = context.applicationContext,
                    bytes = decoded.second,
                    sourceUrl = meta.first,
                    mimeType = resolvedMime,
                    suggestedName = meta.third,
                )
                recordDownload(entry)
            }
        }

        @Suppress("unused")
        @android.webkit.JavascriptInterface
        fun onBlobError(token: String, message: String) {
            val meta = pendingBlobs.remove(token) ?: return
            val failed = BrowserDownload(
                id = -System.currentTimeMillis(),
                fileName = BrowserDownloads.sanitizeFileName(meta.third, meta.first, meta.second, null),
                url = meta.first.take(512),
                mimeType = meta.second.orEmpty(),
                status = android.app.DownloadManager.STATUS_FAILED,
                reason = message.take(120).ifBlank { "Blob download failed" },
            )
            recordDownload(failed)
        }
    }

    private val downloadBridge = DownloadJsBridge()
    val adBlocker = NetRequestBlocker()
    var extensionStore: ExtensionStore? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val ioScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    /** Last thing the agent did, shown as a banner on the Browser screen. */
    val agentAction = MutableStateFlow<String?>(null)
    /** True while an agent browser action is currently executing. */
    val agentActive = MutableStateFlow(false)
    /** Small screenshot of the active tab taken after each agent step, for the live card in chat. Replaced, never recycled. */
    val agentShot = MutableStateFlow<Bitmap?>(null)
    /** Non-null when the active page is a Google Sign-In flow that can be opened in phone Chrome. */
    val googleSignInUrl = MutableStateFlow<String?>(null)
    /** Non-null when the active page is a Chrome Web Store extension detail page. */
    val chromeExtensionOffer = MutableStateFlow<String?>(null)
    /** Active in-app OAuth / dialog popup WebView keeping window.opener intact. */
    val popupWebView = MutableStateFlow<WebView?>(null)
    val popupUrl = MutableStateFlow<String?>(null)
    data class LinkHitResult(
        val url: String,
        val cleanUrl: String,
        val title: String = "",
        val imageUrl: String? = null,
    )
    val longPressLink = MutableStateFlow<LinkHitResult?>(null)
    fun dismissLongPressLink() { longPressLink.value = null }
    private var pendingPopupWebView: WebView? = null
    data class ConsoleEntry(val level: String, val message: String, val source: String)
    val consoleLogs = MutableStateFlow<List<ConsoleEntry>>(emptyList())
    private val loadingTabs = Collections.synchronizedSet(HashSet<String>())
    private var mobileUa: String = ""
    private var desktopUa: String = DEFAULT_DESKTOP_UA
    private var uaChromeVersion: String = DEFAULT_CHROME_VERSION
    @Volatile private var defaultMetadata: UserAgentMetadata? = null
    @Volatile private var clientHintsUnavailable: Boolean = false

    /** Set by the visible Browser screen to open the system file picker for <input type=file>. */
    var fileChooser: ((ValueCallback<Array<Uri>>, Intent) -> Boolean)? = null
    /** Set by the Browser screen: a link to a .user.js was tapped (Greasy Fork's Install button). */
    var onUserScriptLink: ((String) -> Unit)? = null
    /** Set by the Browser screen for downloads. */
    var onDownload: ((url: String, userAgent: String?, contentDisposition: String?, mimeType: String?) -> Unit)? = null
    /**
     * JavaScript alert/confirm/prompt from the page. WebView's default WebChromeClient drops them, so a page that
     * waits for the user's answer (or an onbeforeunload confirm) just hangs and every later tool call times out.
     * When a handler is set it answers: true accepts, false dismisses, a string fills a prompt.
     */
    var jsDialogHandler: ((kind: String, message: String) -> Any?)? = null
    /** Dialogs seen while nobody answered them (agent runs with the Browser screen closed), newest last. */
    val pendingDialogs = MutableStateFlow<List<ConsoleEntry>>(emptyList())

    private fun answerDialog(kind: String, message: String, fallback: (Boolean) -> Unit, prompt: ((String) -> Unit)? = null) {
        val answer = runCatching { jsDialogHandler?.invoke(kind, message) }.getOrNull()
        when {
            prompt != null -> prompt(answer as? String ?: "")
            answer is Boolean -> fallback(answer)
            else -> {
                pendingDialogs.value = (pendingDialogs.value + ConsoleEntry(kind, message.take(300), url.value)).takeLast(20)
                // Nobody is there to answer: accept alerts and leave-page prompts (a cancelled beforeunload silently
                // blocks the agent's navigation), dismiss confirms and prompts.
                fallback(kind == "alert" || kind == "beforeunload")
            }
        }
    }

    val created get() = tabViews.isNotEmpty()

    private fun syncActiveFlows() {
        val active = _activeTabId.value?.let { tabMeta[it] }
        url.value = active?.url.orEmpty()
        title.value = active?.title.orEmpty()
        progress.value = active?.progress ?: 100
        canGoBack.value = active?.canGoBack ?: false
        canGoForward.value = active?.canGoForward ?: false
        desktop.value = active?.desktop ?: false
        pageError.value = active?.error
        blockedAdsCount.value = active?.blockedCount ?: 0
        val activeUrl = active?.url.orEmpty()
        googleSignInUrl.value = activeUrl.takeIf { isGoogleSignIn(it) }
        chromeExtensionOffer.value = activeUrl.takeIf { ChromeExtInstaller.extractExtensionId(it) != null }
        _tabs.value = tabMeta.values.toList()
    }

    private fun updateTab(tabId: String, f: (BrowserTab) -> BrowserTab) {
        val cur = tabMeta[tabId] ?: return
        val next = f(cur)
        tabMeta[tabId] = next
        tabUrls[tabId] = next.url
        if (_activeTabId.value == tabId) syncActiveFlows() else _tabs.value = tabMeta.values.toList()
    }

    fun refreshAdBlocker(exts: List<BrowserExtension>) {
        ioScope.launch {
            adBlocker.reloadFromExtensions(exts)
            adBlockRulesCount.value = adBlocker.loadedExtensionRuleCount
        }
    }

    private fun extMime(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "js", "mjs", "cjs" -> "application/javascript"
        "json" -> "application/json"
        "css" -> "text/css"
        "html", "htm" -> "text/html"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "application/octet-stream"
    }

    private fun createTabWebView(tabId: String, desktopMode: Boolean): WebView {
        val w = WebView(context.applicationContext)
        w.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        w.setBackgroundColor(android.graphics.Color.WHITE)
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = true
            allowContentAccess = true
            loadWithOverviewMode = true
            useWideViewPort = true
            layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
            builtInZoomControls = true
            displayZoomControls = false
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            mediaPlaybackRequiresUserGesture = true
        }
        ensureReducedUserAgents(w.settings)
        applyUaSettings(w.settings, desktopMode)
        w.addJavascriptInterface(downloadBridge, "__agentmtDl")
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url.toString()
                if (u.substringBefore('?').endsWith(".user.js") || u.substringBefore('?').endsWith(".crx")) {
                    onUserScriptLink?.let { it(u); return true }
                }
                if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("about:") || u.startsWith("data:") || u.startsWith("blob:")) return false
                // Handle intent:// URIs properly: whenever an http(s) fallback exists, keep navigation inside the browser.
                if (u.startsWith("intent://", ignoreCase = true)) {
                    val parsed = runCatching { Intent.parseUri(u, Intent.URI_INTENT_SCHEME) }.getOrNull()
                    val fallback = parsed?.getStringExtra("browser_fallback_url")
                    if (!fallback.isNullOrBlank() && (fallback.startsWith("http://") || fallback.startsWith("https://"))) {
                        view.loadUrl(fallback)
                        return true
                    }
                    if (parsed != null) {
                        parsed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(parsed) }
                    }
                    return true
                }
                // market://, tel:, mailto: … hand to Android
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                return true
            }
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val u = request.url
                interceptExtensionUrl(u)?.let { return it }
                val uStr = u.toString()
                val pageUrl = tabUrls[tabId].orEmpty()
                if (isGoogleAuthSupportUrl(pageUrl) || isGoogleAuthSupportUrl(uStr)) {
                    return super.shouldInterceptRequest(view, request)
                }
                val resType = NetRequestBlocker.inferResourceType(
                    uStr,
                    request.requestHeaders?.get("Accept"),
                    request.isForMainFrame,
                )
                val builtIn = settings?.state?.value?.browserAdBlock != false
                if (adBlocker.shouldBlock(uStr, pageUrl, resType, request.isForMainFrame, builtIn)) {
                    mainHandler.post {
                        updateTab(tabId) { it.copy(blockedCount = it.blockedCount + 1) }
                    }
                    return emptyBlockedResponse()
                }
                return super.shouldInterceptRequest(view, request)
            }
            override fun onPageStarted(view: WebView, u: String, favicon: Bitmap?) {
                loadingTabs.add(tabId)
                updateTab(tabId) { it.copy(url = u, progress = it.progress.coerceAtMost(20), canGoBack = view.canGoBack(), canGoForward = view.canGoForward(), error = null, blockedCount = 0) }
                if (_activeTabId.value == tabId) {
                    googleSignInUrl.value = u.takeIf { isGoogleSignIn(it) }
                    chromeExtensionOffer.value = u.takeIf { ChromeExtInstaller.extractExtensionId(it) != null }
                }
                if (!isGoogleAuthSupportUrl(u)) {
                    scripts.forUrl(u, "document-start").forEach { view.evaluateJavascript(UserScriptMeta.wrap(it), null) }
                }
            }
            override fun onPageFinished(view: WebView, u: String) {
                loadingTabs.remove(tabId)
                val cleanUrl = if (u == "about:blank") "" else u
                val t = if (cleanUrl.isEmpty()) "Home" else view.title.orEmpty().ifBlank { cleanUrl }
                updateTab(tabId) { it.copy(url = cleanUrl, title = t, progress = 100, canGoBack = view.canGoBack(), canGoForward = view.canGoForward()) }
                if (cleanUrl.startsWith("http")) recordVisit(cleanUrl, t)
                if (tabMeta[tabId]?.desktop == true && cleanUrl.startsWith("http")) {
                    view.evaluateJavascript(DESKTOP_VIEWPORT_JS, null)
                }
                if (_activeTabId.value == tabId) {
                    googleSignInUrl.value = cleanUrl.takeIf { isGoogleSignIn(it) }
                    chromeExtensionOffer.value = cleanUrl.takeIf { ChromeExtInstaller.extractExtensionId(it) != null }
                }
                if (cleanUrl.startsWith("http") && !isGoogleAuthSupportUrl(cleanUrl)) {
                    scripts.forUrl(cleanUrl).filter { it.runAt != "document-start" }.forEach { view.evaluateJavascript(UserScriptMeta.wrap(it), null) }
                    // Auto-fill saved logins from the encrypted vault when landing on a matching site's login form.
                    credentials?.let { store ->
                        val saved = store.findForUrl(cleanUrl).firstOrNull()
                        if (saved != null) {
                            val (user, pass) = store.revealForUserUi(saved.id)
                            if (user.isNotBlank() || pass.isNotBlank()) {
                                val ju = JSONObject.quote(user)
                                val jp = JSONObject.quote(pass)
                                val js = """
                                    (function(){
                                      try {
                                        var p = document.querySelector('input[type="password"]');
                                        if (!p || p.value) return;
                                        var set = function(el, val){
                                          var proto = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                                          if (proto && proto.set) proto.set.call(el, val); else el.value = val;
                                          el.dispatchEvent(new Event('input', {bubbles:true}));
                                          el.dispatchEvent(new Event('change', {bubbles:true}));
                                        };
                                        var f = p.form;
                                        var u = f ? f.querySelector('input[type="email"], input[autocomplete="username"], input[name*="user" i], input[name*="email" i], input[name*="login" i]') : null;
                                        if (u && !u.value && $ju) set(u, $ju);
                                        if ($jp) set(p, $jp);
                                      } catch(e){}
                                    })();
                                """.trimIndent()
                                view.evaluateJavascript(js, null)
                            }
                        }
                    }
                }
                flushCookiesAsync()
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    loadingTabs.remove(tabId)
                    val desc = error.description?.toString().orEmpty().ifBlank { "Page failed to load (${error.errorCode})" }
                    updateTab(tabId) { it.copy(progress = 100, error = desc) }
                }
            }
            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                if (request.isForMainFrame) {
                    loadingTabs.remove(tabId)
                    updateTab(tabId) { it.copy(progress = 100) }
                }
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                loadingTabs.remove(tabId)
                val lastUrl = tabMeta[tabId]?.url
                val desktopOn = tabMeta[tabId]?.desktop == true
                runCatching {
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.destroy()
                }
                if (tabMeta.containsKey(tabId)) {
                    val fresh = createTabWebView(tabId, desktopOn)
                    tabViews[tabId] = fresh
                    updateTab(tabId) { it.copy(progress = 100) }
                    // Loading the URL again marks the tab loading; keep the set honest so waitForLoad can finish.
                    if (!lastUrl.isNullOrBlank() && lastUrl.startsWith("http")) {
                        loadingTabs.add(tabId)
                        fresh.loadUrl(lastUrl)
                    }
                }
                return true
            }
            override fun doUpdateVisitedHistory(view: WebView, u: String, isReload: Boolean) {
                val cleanUrl = if (u == "about:blank") "" else u
                updateTab(tabId) {
                    it.copy(
                        url = cleanUrl,
                        title = if (cleanUrl.isEmpty()) "Home" else it.title,
                        canGoBack = view.canGoBack(),
                        canGoForward = view.canGoForward(),
                    )
                }
                if (_activeTabId.value == tabId) {
                    googleSignInUrl.value = cleanUrl.takeIf { isGoogleSignIn(it) }
                    chromeExtensionOffer.value = cleanUrl.takeIf { ChromeExtInstaller.extractExtensionId(it) != null }
                }
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (newProgress >= 100) loadingTabs.remove(tabId)
                val cur = tabMeta[tabId] ?: return
                if (cur.progress == newProgress) return
                tabMeta[tabId] = cur.copy(progress = newProgress)
                if (_activeTabId.value == tabId) progress.value = newProgress
                if (newProgress >= 100) _tabs.value = tabMeta.values.toList()
            }
            override fun onReceivedTitle(view: WebView, t: String?) {
                val cur = tabMeta[tabId]
                if (!t.isNullOrBlank() && cur?.url?.isNotBlank() == true) {
                    updateTab(tabId) { it.copy(title = t) }
                }
            }
            override fun onJsAlert(view: WebView?, u: String?, message: String?, result: JsResult?): Boolean {
                answerDialog("alert", message.orEmpty(), { result?.confirm() })
                return true
            }
            override fun onJsConfirm(view: WebView?, u: String?, message: String?, result: JsResult?): Boolean {
                answerDialog("confirm", message.orEmpty(), { ok -> if (ok) result?.confirm() else result?.cancel() })
                return true
            }
            override fun onJsBeforeUnload(view: WebView?, u: String?, message: String?, result: JsResult?): Boolean {
                answerDialog("beforeunload", message.orEmpty(), { ok -> if (ok) result?.confirm() else result?.cancel() })
                return true
            }
            override fun onJsPrompt(view: WebView?, u: String?, message: String?, defaultValue: String?, result: JsPromptResult?): Boolean {
                answerDialog("prompt", message.orEmpty(), { ok -> if (ok) result?.confirm(defaultValue.orEmpty()) else result?.cancel() }, { text -> result?.confirm(text) })
                return true
            }
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?,
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val hostView = view ?: currentWeb ?: return false
                // OAuth / dialog popups keep window.opener intact in an in-place overlay; normal links open in a new tab.
                if (isDialog) {
                    val pop = createPopupWebView(desktopMode)
                    transport.webView = pop
                    resultMsg.sendToTarget()
                    popupWebView.value = pop
                    return true
                }
                val oneTab = settings?.state?.value?.browserOneTab == true
                lateinit var pop: WebView
                pop = createPopupWebView(desktopMode) { v, u ->
                    val isOAuth = isOAuthPopupUrl(u)
                    if (isOAuth) {
                        if (pendingPopupWebView === v) pendingPopupWebView = null
                        popupUrl.value = u
                        popupWebView.value = v
                        false
                    } else {
                        if (pendingPopupWebView === v) pendingPopupWebView = null
                        mainHandler.post {
                            runCatching {
                                (v.parent as? ViewGroup)?.removeView(v)
                                v.stopLoading()
                                v.destroy()
                            }
                            if (oneTab) hostView.loadUrl(u)
                            else newTab(u, select = true)
                        }
                        true
                    }
                }
                pendingPopupWebView = pop
                transport.webView = pop
                resultMsg.sendToTarget()
                // Fallback for script-only popups that open about:blank and write content without an immediate URL.
                mainHandler.postDelayed({
                    if (pendingPopupWebView === pop) {
                        pendingPopupWebView = null
                        popupWebView.value = pop
                    }
                }, 350L)
                return true
            }
            override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                val f = fileChooser ?: run { cb.onReceiveValue(null); return true }
                return f(cb, params.createIntent())
            }
            override fun onConsoleMessage(cm: android.webkit.ConsoleMessage): Boolean {
                val lvl = cm.messageLevel().name.take(4)
                val entry = ConsoleEntry(
                    level = lvl,
                    message = cm.message().orEmpty().take(500),
                    source = "${cm.sourceId().substringAfterLast('/')}:${cm.lineNumber()}",
                )
                consoleLogs.value = (consoleLogs.value + entry).takeLast(120)
                return super.onConsoleMessage(cm)
            }
        }
        w.setDownloadListener { u, ua, cd, mt, _ ->
            onDownload?.invoke(u, ua, cd, mt) ?: downloadUrl(u, ua, cd, mt, webView = w)
        }
        w.setOnLongClickListener { view ->
            val hit = (view as? WebView)?.hitTestResult ?: return@setOnLongClickListener false
            when (hit.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                    val raw = hit.extra.orEmpty()
                    if (raw.startsWith("http://") || raw.startsWith("https://")) {
                        longPressLink.value = LinkHitResult(raw, unwrapRedirectUrl(raw))
                        true
                    } else false
                }
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE, WebView.HitTestResult.IMAGE_TYPE -> {
                    val msg = android.os.Message.obtain(object : android.os.Handler(android.os.Looper.getMainLooper()) {
                        override fun handleMessage(m: android.os.Message) {
                            val b = m.data
                            val href = b?.getString("url").orEmpty()
                            val src = b?.getString("src").orEmpty().ifBlank { hit.extra.orEmpty() }
                            val titleText = b?.getString("title").orEmpty().trim()
                            val target = href.ifBlank { src }
                            if (target.startsWith("http://") || target.startsWith("https://") || target.startsWith("data:")) {
                                longPressLink.value = LinkHitResult(
                                    url = target,
                                    cleanUrl = if (target.startsWith("http")) unwrapRedirectUrl(target) else target,
                                    title = titleText,
                                    imageUrl = src.takeIf { it.startsWith("http://") || it.startsWith("https://") || it.startsWith("data:") },
                                )
                            }
                        }
                    })
                    (view as WebView).requestFocusNodeHref(msg)
                    true
                }
                else -> false
            }
        }
        detachedLayout(w, desktopMode)
        return w
    }

    /**
     * [onFirstUrl] is called with the popup's first http(s) URL; return true when it was handled elsewhere (the popup is
     * then discarded). Without it the popup is shown as an overlay right away.
     */
    private fun createPopupWebView(desktopMode: Boolean, onFirstUrl: ((WebView, String) -> Boolean)? = null): WebView {
        val pop = WebView(context.applicationContext)
        var decided = onFirstUrl == null
        pop.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = true
            allowContentAccess = true
            loadWithOverviewMode = true
            useWideViewPort = true
            layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            ensureReducedUserAgents(this)
            applyUaSettings(this, desktopMode)
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(pop, true)
        pop.addJavascriptInterface(downloadBridge, "__agentmtDl")
        pop.setDownloadListener { u, ua, cd, mt, _ ->
            onDownload?.invoke(u, ua, cd, mt) ?: downloadUrl(u, ua, cd, mt, webView = pop)
        }
        pop.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val u = request.url
                interceptExtensionUrl(u)?.let { return it }
                val uStr = u.toString()
                val pageUrl = popupUrl.value.orEmpty()
                if (isGoogleAuthSupportUrl(pageUrl) || isGoogleAuthSupportUrl(uStr)) {
                    return super.shouldInterceptRequest(view, request)
                }
                val resType = NetRequestBlocker.inferResourceType(
                    uStr,
                    request.requestHeaders?.get("Accept"),
                    request.isForMainFrame,
                )
                val builtIn = settings?.state?.value?.browserAdBlock != false
                if (adBlocker.shouldBlock(uStr, pageUrl, resType, request.isForMainFrame, builtIn)) {
                    return emptyBlockedResponse()
                }
                return super.shouldInterceptRequest(view, request)
            }
            override fun onPageStarted(view: WebView, u: String, favicon: Bitmap?) {
                popupUrl.value = u
                if (!decided && u.startsWith("http")) { decided = true; onFirstUrl?.invoke(view, u) }
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url.toString()
                if (!decided && u.startsWith("http")) { decided = true; if (onFirstUrl?.invoke(view, u) == true) return true }
                if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("about:")) return false
                if (u.startsWith("intent://", ignoreCase = true)) {
                    val parsed = runCatching { Intent.parseUri(u, Intent.URI_INTENT_SCHEME) }.getOrNull()
                    val fallback = parsed?.getStringExtra("browser_fallback_url")
                    if (!fallback.isNullOrBlank() && (fallback.startsWith("http://") || fallback.startsWith("https://"))) {
                        view.loadUrl(fallback)
                        return true
                    }
                }
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                return true
            }
            override fun onPageFinished(view: WebView, u: String) {
                popupUrl.value = u
                flushCookiesAsync()
            }
        }
        pop.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView?) {
                dismissPopup()
            }
            override fun onJsAlert(view: WebView?, u: String?, message: String?, result: JsResult?): Boolean {
                answerDialog("alert", message.orEmpty(), { result?.confirm() })
                return true
            }
            override fun onJsConfirm(view: WebView?, u: String?, message: String?, result: JsResult?): Boolean {
                answerDialog("confirm", message.orEmpty(), { ok -> if (ok) result?.confirm() else result?.cancel() })
                return true
            }
        }
        return pop
    }

    fun dismissPopup() {
        val pop = popupWebView.value ?: return
        popupWebView.value = null
        popupUrl.value = null
        runCatching {
            (pop.parent as? ViewGroup)?.removeView(pop)
            pop.stopLoading()
            pop.destroy()
        }
        CookieManager.getInstance().flush()
    }

    fun newTab(initialUrl: String? = null, select: Boolean = true): String {
        val id = "tab-${nextTabSeq++}"
        val desktopDefault = settings?.state?.value?.browserDesktopDefault == true
        val w = createTabWebView(id, desktopDefault)
        tabViews[id] = w
        tabMeta[id] = BrowserTab(id = id, title = "New tab", url = initialUrl.orEmpty(), desktop = desktopDefault)
        tabUrls[id] = initialUrl.orEmpty()
        if (select || _activeTabId.value == null) {
            currentWeb?.let { detach(it) }
            _activeTabId.value = id
        }
        syncActiveFlows()
        if (!initialUrl.isNullOrBlank()) {
            w.loadUrl(normalizeUrl(initialUrl, settings?.state?.value?.searchEngine ?: "Google"))
        }
        return id
    }

    fun switchTab(tabId: String): Boolean {
        if (!tabViews.containsKey(tabId)) return false
        if (_activeTabId.value != tabId) {
            currentWeb?.let { detach(it) }
            _activeTabId.value = tabId
        }
        syncActiveFlows()
        return true
    }

    fun closeTab(tabId: String): Boolean {
        val w = tabViews.remove(tabId) ?: return false
        tabMeta.remove(tabId)
        tabUrls.remove(tabId)
        tabThumbs.value = tabThumbs.value - tabId
        if (_agentTabId.value == tabId) _agentTabId.value = null
        runCatching {
            (w.parent as? ViewGroup)?.removeView(w)
            w.stopLoading()
            w.destroy()
        }
        if (tabViews.isEmpty()) {
            _activeTabId.value = null
            newTab(select = true)
        } else if (_activeTabId.value == tabId) {
            _activeTabId.value = tabViews.keys.last()
            syncActiveFlows()
        } else {
            _tabs.value = tabMeta.values.toList()
        }
        return true
    }

    fun tabView(tabId: String): WebView? = tabViews[tabId]

    fun view(): WebView {
        currentWeb?.let { return it }
        val id = newTab(select = true)
        return tabViews[id]!!
    }

    /** Returns the agent's target tab id without switching the user's active tab. */
    private fun ensureAgentTab(requestedTabId: String? = null): String {
        if (!requestedTabId.isNullOrBlank() && tabViews.containsKey(requestedTabId)) return requestedTabId
        val existing = _agentTabId.value
        if (existing != null && tabViews.containsKey(existing)) return existing
        // Only select automatically when no tab exists yet; otherwise run in a background tab.
        val id = newTab(select = tabViews.isEmpty())
        _agentTabId.value = id
        return id
    }

    fun viewFor(tabId: String?): WebView {
        if (!tabId.isNullOrBlank() && tabViews.containsKey(tabId)) {
            return tabViews[tabId]!!
        }
        val id = ensureAgentTab()
        return tabViews[id]!!
    }

    /** A WebView that isn't on screen still needs a size so pages lay out and elements can be clicked. */
    fun detachedLayout(target: WebView? = currentWeb, isDesktop: Boolean = desktop.value) {
        val w = target ?: return
        if (w.parent != null) return
        val dm = context.resources.displayMetrics
        val wPx = if (isDesktop) 1280 else dm.widthPixels.coerceAtLeast(720)
        val hPx = if (isDesktop) 800 else dm.heightPixels.coerceAtLeast(1280)
        w.measure(View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hPx, View.MeasureSpec.EXACTLY))
        w.layout(0, 0, wPx, hPx)
    }

    fun openHome() {
        val id = _activeTabId.value ?: return
        val w = tabViews[id] ?: return
        w.stopLoading()
        w.loadUrl("about:blank")
        updateTab(id) { it.copy(url = "", title = "Home", progress = 100, error = null) }
    }

    fun detach(target: WebView? = currentWeb) {
        target?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            detachedLayout(it)
            if (!agentActive.value) it.onPause()
        }
    }

    private fun loadHistory(): List<RecentVisit> = runCatching {
        if (!historyFile.isFile) return emptyList()
        val arr = JSONArray(historyFile.readText())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val u = o.optString("url")
            if (u.isBlank()) null
            else RecentVisit(u, o.optString("title").ifBlank { u }, o.optLong("visitedAt", System.currentTimeMillis()))
        }.distinctBy { it.url }
    }.getOrDefault(emptyList())

    private fun saveHistory(list: List<RecentVisit>) {
        ioScope.launch {
            runCatching {
                val arr = JSONArray()
                list.forEach {
                    arr.put(JSONObject().put("url", it.url).put("title", it.title).put("visitedAt", it.visitedAt))
                }
                historyFile.writeText(arr.toString())
            }
        }
    }

    private fun recordVisit(u: String, title: String) {
        val cleanUrl = u.trim()
        if (!cleanUrl.startsWith("http")) return
        val cur = recentHistory.value.filterNot { it.url == cleanUrl }
        val updated = (listOf(RecentVisit(cleanUrl, title.ifBlank { cleanUrl }, System.currentTimeMillis())) + cur).take(300)
        recentHistory.value = updated
        saveHistory(updated)
    }

    fun removeHistoryEntry(targetUrl: String) {
        val updated = recentHistory.value.filterNot { it.url == targetUrl }
        recentHistory.value = updated
        saveHistory(updated)
    }

    fun clearHistoryOnly() {
        recentHistory.value = emptyList()
        saveHistory(emptyList())
    }

    private fun recordDownload(entry: BrowserDownload) {
        val updated = (listOf(entry) + downloads.value.filterNot { it.id == entry.id }).take(200)
        downloads.value = updated
        latestDownload.value = entry
        ioScope.launch { BrowserDownloads.save(downloadsFile, updated) }
    }

    fun downloadUrl(
        rawUrl: String,
        userAgent: String? = null,
        contentDisposition: String? = null,
        mimeType: String? = null,
        suggestedName: String? = null,
        webView: WebView? = null,
    ): BrowserDownload? {
        val u = rawUrl.trim()
        if (u.isEmpty()) return null
        if (u.startsWith("data:", ignoreCase = true)) {
            val decoded = BrowserDownloads.decodeDataUri(u) ?: return null
            val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: decoded.first
            val placeholder = BrowserDownload(
                id = -System.currentTimeMillis(),
                fileName = BrowserDownloads.sanitizeFileName(suggestedName, u, resolvedMime, contentDisposition),
                url = "data:$resolvedMime",
                mimeType = resolvedMime,
                status = android.app.DownloadManager.STATUS_RUNNING,
                totalBytes = decoded.second.size.toLong(),
            )
            ioScope.launch {
                val entry = BrowserDownloads.saveBytesDownload(
                    ctx = context.applicationContext,
                    bytes = decoded.second,
                    sourceUrl = "data:$resolvedMime",
                    mimeType = resolvedMime,
                    suggestedName = suggestedName,
                )
                recordDownload(entry)
            }
            return placeholder
        }
        if (u.startsWith("blob:", ignoreCase = true)) {
            val targetWeb = webView ?: currentWeb ?: return null
            val token = java.util.UUID.randomUUID().toString()
            val nameHint = suggestedName ?: BrowserDownloads.sanitizeFileName(null, u, mimeType, contentDisposition)
            pendingBlobs[token] = Triple(u, mimeType, nameHint)
            val js = """
                (function() {
                    try {
                        fetch(${JSONObject.quote(u)}).then(function(r) {
                            return r.blob();
                        }).then(function(b) {
                            var fr = new FileReader();
                            fr.onloadend = function() {
                                if (typeof fr.result === 'string') {
                                    __agentmtDl.onBlobReady(${JSONObject.quote(token)}, fr.result);
                                } else {
                                    __agentmtDl.onBlobError(${JSONObject.quote(token)}, 'Empty blob result');
                                }
                            };
                            fr.onerror = function() {
                                __agentmtDl.onBlobError(${JSONObject.quote(token)}, 'Failed reading blob');
                            };
                            fr.readAsDataURL(b);
                        }).catch(function(e) {
                            __agentmtDl.onBlobError(${JSONObject.quote(token)}, String(e));
                        });
                    } catch (e) {
                        __agentmtDl.onBlobError(${JSONObject.quote(token)}, String(e));
                    }
                })();
            """.trimIndent()
            mainHandler.post { runCatching { targetWeb.evaluateJavascript(js, null) } }
            return BrowserDownload(
                id = -System.currentTimeMillis(),
                fileName = nameHint,
                url = u.take(512),
                mimeType = mimeType.orEmpty(),
                status = android.app.DownloadManager.STATUS_RUNNING,
            )
        }
        if (u.startsWith("http://", ignoreCase = true) || u.startsWith("https://", ignoreCase = true)) {
            val entry = runCatching {
                BrowserDownloads.enqueueHttpDownload(
                    ctx = context.applicationContext,
                    url = u,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                    mimeType = mimeType,
                    suggestedName = suggestedName,
                )
            }.getOrNull()
            if (entry != null) {
                recordDownload(entry)
                ioScope.launch {
                    delay(1200)
                    refreshDownloads()
                }
                return entry
            }
        }
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        return null
    }

    fun refreshDownloads() {
        ioScope.launch {
            val updated = BrowserDownloads.refreshFromSystem(context.applicationContext, downloads.value)
            if (updated != downloads.value) {
                downloads.value = updated
                BrowserDownloads.save(downloadsFile, updated)
            }
        }
    }

    fun removeDownload(id: Long, deleteFile: Boolean = false) {
        val target = downloads.value.firstOrNull { it.id == id }
        val updated = downloads.value.filterNot { it.id == id }
        downloads.value = updated
        ioScope.launch {
            if (deleteFile && target != null) {
                BrowserDownloads.deleteBackingFile(context.applicationContext, target)
            }
            BrowserDownloads.save(downloadsFile, updated)
        }
    }

    fun cancelDownload(id: Long) {
        if (id > 0) {
            runCatching {
                (context.applicationContext.getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager).remove(id)
            }
        }
        val updated = downloads.value.map {
            if (it.id == id) it.copy(status = android.app.DownloadManager.STATUS_FAILED, reason = "Cancelled") else it
        }
        downloads.value = updated
        ioScope.launch { BrowserDownloads.save(downloadsFile, updated) }
    }

    fun clearDownloads() {
        downloads.value = emptyList()
        ioScope.launch { BrowserDownloads.save(downloadsFile, emptyList()) }
    }

    fun siteCookieStats(targetUrl: String): Pair<Int, Int> {
        if (!targetUrl.startsWith("http")) return 0 to 0
        val raw = runCatching { CookieManager.getInstance().getCookie(targetUrl).orEmpty() }.getOrDefault("")
        if (raw.isBlank()) return 0 to 0
        val count = raw.split(';').count { it.contains('=') }
        return count to raw.toByteArray().size
    }

    fun clearSiteData(targetUrl: String) {
        val host = NetRequestBlocker.extractHost(targetUrl)
        if (host.isEmpty()) return
        val cm = CookieManager.getInstance()
        val raw = runCatching { cm.getCookie(targetUrl).orEmpty() }.getOrDefault("")
        if (raw.isNotBlank()) {
            val baseHost = host.removePrefix("www.")
            raw.split(';').forEach { part ->
                val name = part.substringBefore('=').trim()
                if (name.isNotEmpty()) {
                    cm.setCookie(targetUrl, "$name=; Max-Age=0; Path=/")
                    cm.setCookie("https://$host", "$name=; Max-Age=0; Domain=$host; Path=/")
                    cm.setCookie("https://$baseHost", "$name=; Max-Age=0; Domain=.$baseHost; Path=/")
                }
            }
            cm.flush()
        }
        currentWeb?.let { w ->
            w.evaluateJavascript("try{localStorage.clear();sessionStorage.clear();}catch(e){}", null)
            w.reload()
        }
    }

    fun captureAllTabThumbs() {
        val activeId = _activeTabId.value ?: return
        captureTabThumb(activeId, maxWidth = 280)
    }

    fun clearGoogleCookies() {
        val cm = CookieManager.getInstance()
        val domains = listOf(
            "google.com", "accounts.google.com", "mail.google.com", "gemini.google.com",
            "flow.google.com", "labs.google", "contacts.google.com", "myaccount.google.com",
            "youtube.com", "accounts.youtube.com", "music.youtube.com",
        )
        for (domain in domains) {
            val baseUrl = "https://$domain"
            val raw = runCatching { cm.getCookie(baseUrl).orEmpty() }.getOrDefault("")
            if (raw.isBlank()) continue
            val apex = domain.split('.').takeLast(2).joinToString(".")
            raw.split(';').forEach { part ->
                val name = part.substringBefore('=').trim()
                if (name.isNotEmpty()) {
                    cm.setCookie(baseUrl, "$name=; Max-Age=0; Path=/")
                    cm.setCookie("https://$apex", "$name=; Max-Age=0; Domain=.$apex; Path=/")
                }
            }
        }
        flushCookiesAsync()
        currentWeb?.let { w ->
            w.evaluateJavascript("try{localStorage.clear();sessionStorage.clear();}catch(e){}", null)
            w.reload()
        }
    }

    private fun flushCookiesAsync() {
        ioScope.launch { runCatching { CookieManager.getInstance().flush() } }
    }

    private fun captureTabThumb(tabId: String, maxWidth: Int = 360) {
        val w = tabViews[tabId] ?: return
        val isDesktop = tabMeta[tabId]?.desktop == true
        runCatching {
            if (w.width <= 0 || w.height <= 0) detachedLayout(w, isDesktop)
            if (w.width <= 0 || w.height <= 0) return
            val scale = minOf(1f, maxWidth.toFloat() / w.width)
            val outW = (w.width * scale).toInt().coerceAtLeast(1)
            val outH = minOf((w.height * scale).toInt(), (outW * 4f / 3f).toInt()).coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.RGB_565)
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(android.graphics.Color.WHITE)
            canvas.scale(scale, scale)
            canvas.translate(-w.scrollX.toFloat(), -w.scrollY.toFloat())
            w.draw(canvas)
            tabThumbs.value = tabThumbs.value + (tabId to bmp)
        }
    }

    fun trimMemory(deep: Boolean) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        main.post {
            val activeId = _activeTabId.value
            tabViews.forEach { (id, w) ->
                if (id != activeId || !agentActive.value) {
                    if (w.parent == null) w.onPause()
                }
                if (deep && (id != activeId || w.parent == null)) {
                    runCatching { w.clearCache(false) }
                }
            }
            if (deep && !agentActive.value && tabViews.size > 3) {
                val toDrop = tabViews.keys.filter { it != activeId }.dropLast(2)
                toDrop.forEach { closeTab(it) }
            }
        }
    }

    fun setDesktop(on: Boolean) {
        val id = _activeTabId.value ?: return
        val w = view()
        updateTab(id) { it.copy(desktop = on, error = null) }
        applyUaSettings(w.settings, on)
        w.setInitialScale(0)
        if (!on) {
            w.evaluateJavascript(MOBILE_VIEWPORT_RESET_JS, null)
        }
        detachedLayout(w, on)
        w.reload()
    }

    private fun ensureReducedUserAgents(ws: WebSettings) {
        if (mobileUa.isNotBlank()) return
        val rawUa = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: ws.userAgentString
        uaChromeVersion = Regex("""\bChrome/([\d.]+)""").find(rawUa)?.groupValues?.getOrNull(1) ?: DEFAULT_CHROME_VERSION
        val major = uaChromeVersion.substringBefore('.').ifBlank { "131" }
        val hasMobileToken = Regex("""\bMobile\b""").containsMatchIn(rawUa)
        mobileUa = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0${if (hasMobileToken) " Mobile" else ""} Safari/537.36"
        desktopUa = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"
    }

    private fun applyUaSettings(ws: WebSettings, isDesktop: Boolean) {
        ensureReducedUserAgents(ws)
        ws.userAgentString = if (isDesktop) desktopUa else mobileUa
        // Clear X-Requested-With so the app's package name isn't sent to servers.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            runCatching { WebSettingsCompat.setRequestedWithHeaderOriginAllowList(ws, emptySet()) }
        }
        if (clientHintsUnavailable || !WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return
        val base = defaultMetadata ?: runCatching { WebSettingsCompat.getUserAgentMetadata(ws) }.getOrNull()
        if (base == null) {
            clientHintsUnavailable = true
            return
        }
        defaultMetadata = base
        runCatching {
            // Preserve WebView's real GREASE / architecture / bitness / model; only rename "Android WebView" -> "Google Chrome".
            val brands = base.brandVersionList.map { bv ->
                if (bv.brand.contains("WebView", ignoreCase = true)) {
                    UserAgentMetadata.BrandVersion.Builder(bv)
                        .setBrand("Google Chrome")
                        .build()
                } else {
                    bv
                }
            }.takeIf { it.isNotEmpty() } ?: base.brandVersionList
            val builder = UserAgentMetadata.Builder(base)
                .setBrandVersionList(brands)
                .setMobile(!isDesktop)
            if (isDesktop) {
                builder
                    .setPlatform("Linux")
                    .setPlatformVersion("")
                    .setArchitecture("x86")
                    .setBitness(64)
                    .setModel("")
            }
            WebSettingsCompat.setUserAgentMetadata(ws, builder.build())
        }
    }

    private fun interceptExtensionUrl(u: Uri): WebResourceResponse? {
        val host = u.host.orEmpty()
        if (!host.endsWith(".extension")) return null
        val ext = extensionStore?.findByHost(host.removeSuffix(".extension")) ?: return null
        val rawPath = u.path?.trimStart('/')?.removePrefix("./")?.ifBlank { "index.html" } ?: return null
        val root = java.io.File(ext.dir).canonicalFile
        val f = java.io.File(root, rawPath).canonicalFile
        if (!f.path.startsWith(root.path + java.io.File.separator) || !f.isFile) return null
        return WebResourceResponse(
            extMime(rawPath),
            "utf-8",
            200,
            "OK",
            emptyMap(),
            java.io.ByteArrayInputStream(f.readBytes()),
        )
    }

    private fun emptyBlockedResponse(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "utf-8",
        204,
        "No Content",
        mapOf("Access-Control-Allow-Origin" to "*"),
        java.io.ByteArrayInputStream(ByteArray(0)),
    )

    fun openInPhoneChrome(targetUrl: String, hostContext: Context? = null, toolbarColor: Int? = null) {
        val u = targetUrl.takeIf { it.startsWith("http") } ?: return
        val launchCtx = hostContext ?: context
        val builder = CustomTabsIntent.Builder().setShowTitle(true).setUrlBarHidingEnabled(true)
        if (toolbarColor != null) {
            builder.setDefaultColorSchemeParams(
                CustomTabColorSchemeParams.Builder().setToolbarColor(toolbarColor).build()
            )
        }
        val customIntent = builder.build()
        if (launchCtx === context) customIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching {
            customIntent.launchUrl(launchCtx, Uri.parse(u))
        }.onFailure {
            val chromeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(u))
                .setPackage("com.android.chrome")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(chromeIntent) }.onFailure {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }

    fun clearCacheAndHistory(clearCookies: Boolean = false) {
        if (clearCookies) {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        tabViews.values.forEach { w ->
            w.clearCache(true)
            w.clearHistory()
            w.clearFormData()
        }
        android.webkit.WebStorage.getInstance().deleteAllData()
        android.webkit.WebViewDatabase.getInstance(context).clearFormData()
        consoleLogs.value = emptyList()
        recentHistory.value = emptyList()
        saveHistory(emptyList())
        tabThumbs.value = emptyMap()
        _activeTabId.value?.let { tid ->
            updateTab(tid) { it.copy(canGoBack = false, canGoForward = false, error = null) }
        }
    }

    fun dismissPageError() {
        _activeTabId.value?.let { tid -> updateTab(tid) { it.copy(error = null) } }
    }

    fun clearData() = clearCacheAndHistory(clearCookies = true)

    fun clearConsole() { consoleLogs.value = emptyList() }

    fun listTabsSummary(): String {
        val cur = _activeTabId.value
        val list = _tabs.value
        if (list.isEmpty()) return "No browser tabs open."
        return "Open browser tabs (${list.size}):\n" + list.joinToString("\n") { t ->
            val mark = if (t.id == cur) "* " else "  "
            "${mark}[${t.id}] ${t.title.ifBlank { "New tab" }} — ${t.url.ifBlank { "(blank)" }}"
        }
    }

    fun isAiAccessAllowed(): Boolean = settings?.state?.value?.browserAiAccess ?: true

    private suspend fun <T> withAgent(label: String, block: suspend () -> T): T {
        withContext(Dispatchers.Main) {
            agentActive.value = true
            agentAction.value = label
        }
        return try {
            block()
        } finally {
            withContext(Dispatchers.Main) {
                agentActive.value = false
                captureThumb()
            }
        }
    }

    /**
     * Draws the active tab, scaled to [maxWidth] px and cropped to its top 16:10, into [agentShot]. Works for a detached
     * (off-screen) WebView too, since it is laid out at a real size. Main thread only; failures just keep the old shot.
     */
    private fun captureThumb(maxWidth: Int = 480) {
        val w = _agentTabId.value?.let { tabViews[it] } ?: currentWeb ?: return
        runCatching {
            if (w.width <= 0 || w.height <= 0) detachedLayout(w)
            if (w.width <= 0 || w.height <= 0) return
            val scale = minOf(1f, maxWidth.toFloat() / w.width)
            val outW = (w.width * scale).toInt().coerceAtLeast(1)
            val outH = minOf((w.height * scale).toInt(), (outW * 10f / 16f).toInt()).coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.RGB_565)
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(android.graphics.Color.WHITE)
            canvas.scale(scale, scale)
            canvas.translate(-w.scrollX.toFloat(), -w.scrollY.toFloat())
            w.draw(canvas)
            agentShot.value = bmp
        }
    }

    // ---------------- agent API (call from any thread) ----------------

    private suspend fun selectTabOrError(tabId: String?): String? {
        if (tabId.isNullOrBlank()) return null
        val exists = withContext(Dispatchers.Main) { tabViews.containsKey(tabId) }
        return if (exists) null else "No browser tab '$tabId' found.\n${listTabsSummary()}"
    }

    suspend fun open(raw: String, tabId: String? = null): String = withAgent("Opening ${raw.take(60)}") {
        selectTabOrError(tabId)?.let { return@withAgent it }
        val target = normalizeUrl(raw, settings?.state?.value?.searchEngine ?: "Google")
        val resolvedId = withContext(Dispatchers.Main) {
            agentAction.value = "Opening $target"
            val tid = ensureAgentTab(tabId)
            val w = tabViews[tid]!!
            loadingTabs.add(tid)
            w.loadUrl(target)
            tid
        }
        waitForLoad(12_000L, resolvedId)
        snapshot()
    }

    suspend fun openNewTab(raw: String?): String = withAgent("Opening new tab") {
        val id = withContext(Dispatchers.Main) {
            val tid = newTab(initialUrl = raw?.takeIf { it.isNotBlank() }, select = true)
            if (!raw.isNullOrBlank()) loadingTabs.add(tid)
            tid
        }
        if (!raw.isNullOrBlank()) waitForLoad(12_000L, id)
        "Opened tab [$id].\n\n" + snapshot()
    }

    suspend fun back(tabId: String? = null): String = withAgent("Going back") {
        selectTabOrError(tabId)?.let { return@withAgent it }
        withContext(Dispatchers.Main) { viewFor(tabId).takeIf { it.canGoBack() }?.goBack() }
        waitForLoad(8_000L, _activeTabId.value)
        snapshot()
    }

    suspend fun snapshot(maxText: Int = 12_000, tabId: String? = null): String {
        selectTabOrError(tabId)?.let { return it }
        val raw = eval(SNAPSHOT_JS.replace("MAXT", maxText.toString()))
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return "Page not readable yet (${url.value})."
        val curId = _activeTabId.value ?: "tab-1"
        val tabs = _tabs.value
        val gate = o.optString("gate").trim()
        return buildString {
            append("Tab: ").append(curId).append(" (").append(tabs.size.coerceAtLeast(1)).append(" open)\n")
            if (tabs.size > 1) {
                append("Open tabs: ").append(tabs.joinToString(" | ") { t ->
                    val star = if (t.id == curId) "*" else ""
                    "[${t.id}$star] ${t.url.ifBlank { "(blank)" }.take(60)}"
                }).append('\n')
            }
            append("URL: ").append(o.optString("url")).append('\n')
            append("Title: ").append(o.optString("title")).append('\n')
            val frames = o.optInt("frames", 0)
            val docH = o.optInt("docHeight", 0)
            val y = o.optInt("scrollY", 0)
            append("Page: scroll ").append(y)
            if (docH > 0) append('/').append(docH)
            if (frames > 0) append(" · ").append(frames).append(" iframe(s) scanned")
            append('\n')
            if (gate.isNotEmpty()) {
                append("\n[GATE_DETECTED] ").append(gate).append('\n')
            }
            append("\n# Page text\n").append(o.optString("text").ifBlank { "(no text)" }).append("\n\n")
            append("# Interactive elements (use the number with browser click / type)\n").append(o.optString("elements").ifBlank { "(none)" })
            val skipped = o.optInt("skipped", 0)
            if (skipped > 0) append("\n(").append(skipped).append(" hidden/disabled element(s) skipped)")
        }
    }

    suspend fun click(index: Int, tabId: String? = null, force: Boolean = false): String = withAgent("Clicking element [$index]") {
        selectTabOrError(tabId)?.let { return@withAgent it }
        val r = eval("""(function(){$FIND_JS$DOM_CLICK_JS
            var e=__agentmtFind($index); if(!e) return 'missing';
            e.scrollIntoView({block:'center', inline:'center'});
            var doc=e.ownerDocument||document;
            var r=e.getBoundingClientRect();
            var pts=[[r.left+r.width/2, r.top+r.height/2],[r.left+Math.min(12,r.width/4), r.top+Math.min(12,r.height/4)],[r.right-Math.min(12,r.width/4), r.bottom-Math.min(12,r.height/4)]];
            var hit=null, direct=false;
            for(var i=0;i<pts.length;i++){
                var h=doc.elementFromPoint(pts[i][0], pts[i][1]);
                if(!h){ continue; }
                if(h===e || e.contains(h) || h.contains(e)){ direct=true; hit=null; break; }
                if(!hit) hit=h;
            }
            if(!direct && hit && !${force}){
                var hs=getComputedStyle(hit);
                var hitText=String(hit.innerText||hit.getAttribute('aria-label')||'').trim();
                var interactive=hit.matches('a,button,input,select,textarea,[role=button],[role=link],[role=menuitem]');
                var insideDialog=!!e.closest('[role=dialog],[aria-modal=true],dialog');
                var hitIsDialog=!!hit.closest('[role=dialog],[aria-modal=true],dialog');
                var emptyDeco=!interactive && hitText==='' && (parseFloat(hs.opacity)<0.15 || hs.backgroundColor==='rgba(0, 0, 0, 0)' || hs.backgroundColor==='transparent' || insideDialog || !hitIsDialog);
                if(!emptyDeco){
                    var hint='';
                    var scopeEl=hit.closest('[role=dialog],[aria-modal=true],dialog')||hit.parentElement||hit;
                    var btns=scopeEl.querySelectorAll('button,[role=button],a');
                    for(var j=0;j<btns.length;j++){
                        var bt=String(btns[j].innerText||btns[j].getAttribute('aria-label')||'').trim();
                        if(/^(not now|dismiss|close|skip|no thanks|cancel|accept|allow|got it|ok)$/i.test(bt)){
                            var bid=btns[j].getAttribute('data-agentmt-id');
                            hint=' Overlay action available: '+(bid?'['+bid+'] ':'')+'"'+bt+'".';
                            break;
                        }
                    }
                    return 'covered:'+hit.tagName.toLowerCase()+':'+hitText.slice(0,60)+'|'+hint;
                }
            }
            __agentmtDomClick(e); return 'ok';})()""")
        if (r.startsWith("covered:")) {
            val payload = r.removePrefix("covered:")
            val hint = payload.substringAfter("|", "")
            val parts = payload.substringBefore("|").split(":", limit = 2)
            return@withAgent "Element [$index] is covered by <${parts.getOrNull(0)}> \"${parts.getOrNull(1).orEmpty()}\".$hint Call browser(action=\"dismiss_overlay\") or re-run click with force=true."
        }
        if (r != "ok") return@withAgent "No element [$index] on this page. Call browser_read to get fresh numbers."
        delay(250); waitForLoad(5_000L, _activeTabId.value)
        snapshot()
    }

    suspend fun dismissOverlay(tabId: String? = null): String = withAgent("Dismissing overlay") {
        selectTabOrError(tabId)?.let { return@withAgent it }
        val r = eval("""(function(){$DOM_CLICK_JS
            var acted=[];
            try{ document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',code:'Escape',keyCode:27,which:27,bubbles:true})); }catch(err){}
            var rx=/^(not now|no thanks|dismiss|close|skip|cancel|maybe later|got it|accept all|accept|allow all|allow)$/i;
            var dialogs=Array.prototype.slice.call(document.querySelectorAll('[role="dialog"],[aria-modal="true"],dialog,[id*="cookie" i],[class*="cookie" i],[class*="modal" i],[class*="overlay" i]'));
            for(var d=dialogs.length-1; d>=0; d--){
                var dlg=dialogs[d];
                var btns=dlg.querySelectorAll('button,[role="button"],a');
                for(var i=0;i<btns.length;i++){
                    var b=btns[i];
                    var st=getComputedStyle(b);
                    if(st.display==='none'||st.visibility==='hidden') continue;
                    var lbl=String(b.innerText||b.getAttribute('aria-label')||b.getAttribute('title')||'').trim().replace(/\s+/g,' ');
                    if(rx.test(lbl) || /^close$/i.test(String(b.getAttribute('aria-label')||'').trim())){
                        __agentmtDomClick(b);
                        acted.push('clicked "'+lbl.slice(0,40)+'"');
                        return JSON.stringify({acted:acted});
                    }
                }
            }
            var fixed=document.querySelectorAll('div,section,aside');
            var unblocked=0;
            for(var k=0;k<fixed.length;k++){
                var el=fixed[k], cs=getComputedStyle(el);
                if(cs.position!=='fixed' && cs.position!=='absolute') continue;
                if(cs.pointerEvents==='none' || cs.display==='none' || cs.visibility==='hidden') continue;
                var rect=el.getBoundingClientRect();
                if(rect.width < window.innerWidth*0.75 || rect.height < window.innerHeight*0.75) continue;
                var z=parseInt(cs.zIndex,10)||0;
                if(z<1) continue;
                var hasControls=el.querySelector('input,textarea,select,button,[role="button"],a[href]');
                if(!hasControls){
                    el.style.setProperty('pointer-events','none','important');
                    el.style.setProperty('opacity','0','important');
                    unblocked++;
                }
            }
            return JSON.stringify({acted:acted, unblocked:unblocked});
        })()""")
        delay(350)
        "Overlay dismiss result: $r\n\n" + snapshot()
    }

    suspend fun type(index: Int, text: String, submit: Boolean, tabId: String? = null): String = withAgent("Typing into [$index]") {
        selectTabOrError(tabId)?.let { return@withAgent it }
        val v = JSONObject.quote(text)
        val r = eval("""(function(){$REACT_SET_VALUE_JS$FIND_JS
            var e=__agentmtFind($index); if(!e) return 'missing';
            e.scrollIntoView({block:'center'}); if(e.focus) e.focus(); var v=$v;
            if(e.isContentEditable){ e.textContent=v; e.dispatchEvent(new Event('input',{bubbles:true})); e.dispatchEvent(new Event('change',{bubbles:true})); }
            else { __agentmtSetVal(e, v); }
            if(${submit}){ var f=e.form; if(f){ if(f.requestSubmit) f.requestSubmit(); else f.submit(); }
              else { ['keydown','keypress','keyup'].forEach(function(t){ e.dispatchEvent(new KeyboardEvent(t,{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true})); }); } }
            return 'ok';})()""")
        if (r != "ok") return@withAgent "No element [$index] on this page. Call browser_read to get fresh numbers."
        if (submit) { delay(300); waitForLoad(6_000L, _activeTabId.value) }
        snapshot()
    }

    suspend fun scroll(down: Boolean, tabId: String? = null): String = withAgent(if (down) "Scrolling down" else "Scrolling up") {
        selectTabOrError(tabId)?.let { return@withAgent it }
        eval("window.scrollBy(0, ${if (down) "" else "-"}Math.round(window.innerHeight*0.8)); 'ok'")
        delay(300)
        snapshot()
    }

    suspend fun waitMs(ms: Long, tabId: String? = null): String = withAgent("Waiting for page") {
        selectTabOrError(tabId)?.let { return@withAgent it }
        delay(ms.coerceIn(200L, 10_000L))
        snapshot()
    }

    suspend fun autofill(
        credentialId: String?,
        usernameIndex: Int?,
        passwordIndex: Int?,
        submit: Boolean,
        tabId: String? = null,
    ): String {
        selectTabOrError(tabId)?.let { return it }
        val store = credentials ?: return "Saved logins vault is not configured."
        val curId = _activeTabId.value ?: "tab-1"
        val currentUrl = url.value
        if (currentUrl.isBlank()) return "No page is open in browser tab [$curId]."
        val login = if (!credentialId.isNullOrBlank()) {
            store.findById(credentialId) ?: return "No saved login found with id '$credentialId'."
        } else {
            store.findForUrl(currentUrl).firstOrNull()
                ?: return "No saved login matches ${BrowserCredentialStore.extractHost(currentUrl).ifBlank { currentUrl }} (active tab [$curId]: $currentUrl). Ask the user to add it in Settings -> Browser -> Saved logins."
        }
        if (!store.matchesUrl(login, currentUrl)) {
            return "Security block: saved login '${login.label}' is for ${login.domain}, which does not match active tab [$curId] ($currentUrl). Use list_tabs / switch_tab if you meant another tab."
        }
        val (user, pass) = store.decryptForAutofill(login.id)
            ?: return "Saved login '${login.label}' has no stored credentials."

        return withAgent("Autofilling ${login.label} (${login.domain})") {
            val uJson = JSONObject.quote(user)
            val pJson = JSONObject.quote(pass)
            val uIdx = usernameIndex?.toString() ?: "null"
            val pIdx = passwordIndex?.toString() ?: "null"
            val js = """
                (function(){
                    $REACT_SET_VALUE_JS
                    function setVal(el, val){
                        if(!el || !val) return false;
                        el.scrollIntoView({block:'center'});
                        if(el.focus) el.focus();
                        return __agentmtSetVal(el, val);
                    }
                    function visible(el){
                        if(!el || el.disabled) return false;
                        var r = el.getBoundingClientRect(), st = getComputedStyle(el);
                        return (r.width >= 2 || r.height >= 2) && st.visibility !== 'hidden' && st.display !== 'none';
                    }
                    var uVal = $uJson, pVal = $pJson;
                    var uEl = $uIdx !== null ? document.querySelector('[data-agentmt-id="' + $uIdx + '"]') : null;
                    var pEl = $pIdx !== null ? document.querySelector('[data-agentmt-id="' + $pIdx + '"]') : null;
                    if(!pEl){
                        var pws = Array.prototype.slice.call(document.querySelectorAll('input[type="password"]')).filter(visible);
                        if(pws.length > 0) pEl = pws[0];
                    }
                    if(!uEl){
                        var cands = Array.prototype.slice.call(document.querySelectorAll('input[type="email"],input[type="text"],input:not([type]),input[type="tel"]')).filter(visible);
                        var scored = cands.filter(function(e){
                            var s = ((e.name||'') + ' ' + (e.id||'') + ' ' + (e.autocomplete||'') + ' ' + (e.placeholder||'') + ' ' + (e.getAttribute('aria-label')||'')).toLowerCase();
                            return /user|email|login|account|phone|identifier/.test(s) || e.type === 'email';
                        });
                        uEl = scored[0] || cands[0] || null;
                    }
                    var uOk = uVal ? setVal(uEl, uVal) : false;
                    var pOk = pVal ? setVal(pEl, pVal) : false;
                    if(${submit} && (pOk || uOk)){
                        var target = pEl || uEl;
                        var f = target && target.form;
                        if(f){ if(f.requestSubmit) f.requestSubmit(); else f.submit(); }
                        else if(target){
                            ['keydown','keypress','keyup'].forEach(function(t){
                                target.dispatchEvent(new KeyboardEvent(t, {key:'Enter', code:'Enter', keyCode:13, which:13, bubbles:true}));
                            });
                        }
                    }
                    return JSON.stringify({userFilled: uOk, passFilled: pOk});
                })()
            """.trimIndent()
            val res = eval(js)
            val obj = runCatching { JSONObject(res) }.getOrNull()
            val uOk = obj?.optBoolean("userFilled") == true
            val pOk = obj?.optBoolean("passFilled") == true
            if (submit && (uOk || pOk)) { delay(600); waitForLoad(10_000) }
            val status = "Blind autofill on tab [$curId] for '${login.label}' (${login.domain}): username=${if (uOk) "filled" else "not found"}, password=${if (pOk) "filled (hidden)" else "not found"}."
            status + "\n\n" + snapshot()
        }
    }

    suspend fun runJs(code: String, tabId: String? = null): String = withAgent("Running script on page") {
        selectTabOrError(tabId)?.let { return@withAgent it }
        val token = "__agentmt_js_${System.nanoTime()}"
        val kick = """
            (function(){
                var t = ${JSONObject.quote(token)};
                window[t] = { done: false, result: '' };
                (async function(){
                    try {
                        var __r = await (async function(){ $code })();
                        window[t].result = (__r === undefined) ? '' : (typeof __r === 'string' ? __r : JSON.stringify(__r));
                    } catch(e) {
                        window[t].result = 'Error: ' + e;
                    } finally {
                        window[t].done = true;
                    }
                })();
                return 'started';
            })()
        """.trimIndent()
        val started = eval(kick)
        if (started != "started") return@withAgent started.ifEmpty { "Error: failed to start script" }.take(20_000)
        val deadline = System.currentTimeMillis() + 15_000L
        var finalResult: String? = null
        while (System.currentTimeMillis() < deadline) {
            val poll = eval("(function(){ var s = window[${JSONObject.quote(token)}]; if(!s) return JSON.stringify({missing:true}); if(!s.done) return JSON.stringify({done:false}); delete window[${JSONObject.quote(token)}]; return JSON.stringify({done:true, result:String(s.result||'')}); })()")
            val obj = runCatching { JSONObject(poll) }.getOrNull()
            if (obj?.optBoolean("missing") == true) return@withAgent "(page navigated during script execution)"
            if (obj?.optBoolean("done") == true) {
                finalResult = obj.optString("result")
                break
            }
            delay(80)
        }
        if (finalResult == null) {
            eval("delete window[${JSONObject.quote(token)}]")
            return@withAgent "Error: run_js timed out after 15s (await never settled)"
        }
        finalResult.ifEmpty { "(no result)" }.take(20_000)
    }

    suspend fun eval(js: String): String = withContext(Dispatchers.Main) {
        val w = view()
        withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine { cont ->
                w.evaluateJavascript(js) { res -> if (cont.isActive) cont.resume(decode(res)) }
            }
        } ?: ""
    }

    /** Runs JS (sync or async) in a specific tab and returns JSON `{"value": ...}` or `{"error": ...}` for extension runtime. */
    suspend fun runJsInTab(tabId: String, code: String): String {
        val token = "__agentmt_ext_${System.nanoTime()}"
        val kick = """
            (function(){
                var t = ${JSONObject.quote(token)};
                window[t] = { done: false, payload: '' };
                (async function(){
                    try {
                        var __r = await (async function(){ $code })();
                        window[t].payload = JSON.stringify({ value: (__r === undefined ? null : __r) });
                    } catch(e) {
                        window[t].payload = JSON.stringify({ error: String(e && e.message || e) });
                    } finally {
                        window[t].done = true;
                    }
                })();
                return 'started';
            })()
        """.trimIndent()
        val started = evalInTab(tabId, kick)
        if (started != "started") return JSONObject().put("error", started.ifBlank { "Tab unavailable" }).toString()
        val deadline = System.currentTimeMillis() + 15_000L
        while (System.currentTimeMillis() < deadline) {
            val poll = evalInTab(
                tabId,
                "(function(){ var s = window[${JSONObject.quote(token)}]; if(!s) return 'MISSING'; if(!s.done) return 'WAIT'; delete window[${JSONObject.quote(token)}]; return s.payload; })()",
            )
            if (poll == "MISSING") return JSONObject().put("error", "Page navigated during script").toString()
            if (poll != "WAIT" && poll.isNotBlank()) return poll
            delay(60)
        }
        evalInTab(tabId, "delete window[${JSONObject.quote(token)}]")
        return JSONObject().put("error", "Extension script timed out").toString()
    }

    /** Runs JS in a specific tab (used by extension workers' chrome.scripting shim); "" on timeout or unknown tab. */
    suspend fun evalInTab(tabId: String, js: String): String = withContext(Dispatchers.Main) {
        val w = tabViews[tabId] ?: return@withContext ""
        withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine { cont ->
                w.evaluateJavascript(js) { res -> if (cont.isActive) cont.resume(decode(res)) }
            }
        } ?: ""
    }

    private suspend fun waitForLoad(timeout: Long = 12_000L, targetTabId: String? = _activeTabId.value) {
        withTimeoutOrNull(timeout) {
            delay(150)
            while ((targetTabId != null && loadingTabs.contains(targetTabId)) ||
                (targetTabId == _activeTabId.value && progress.value < 95)
            ) {
                delay(100)
            }
            repeat(12) {
                val rs = eval("document.readyState")
                if (rs == "complete" || rs == "interactive") return@withTimeoutOrNull
                delay(120)
            }
        }
        delay(150)
    }

    companion object {
        private const val DEFAULT_CHROME_VERSION = "131.0.0.0"
        private const val DEFAULT_DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$DEFAULT_CHROME_VERSION Safari/537.36"
        private const val DESKTOP_VIEWPORT_JS = "(function(){try{var m=document.querySelector('meta[name=\"viewport\"]');if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}m.content='width=1280';}catch(e){}})()"
        private const val MOBILE_VIEWPORT_RESET_JS = "(function(){try{var m=document.querySelector('meta[name=\"viewport\"]');if(m&&/1280/.test(m.content)){m.content='width=device-width, initial-scale=1.0';}}catch(e){}})()"
        private const val DOM_CLICK_JS = "function __agentmtDomClick(e){if(!e)return;try{if(e.focus)e.focus();}catch(err){}var r=e.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2;['pointerdown','mousedown','pointerup','mouseup'].forEach(function(t){try{e.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,view:window,clientX:x,clientY:y}));}catch(err){}});try{e.click();}catch(err){}}"
        private const val REACT_SET_VALUE_JS = "function __agentmtSetVal(el,val){if(!el)return false;var prev=el.value;var proto=Object.getPrototypeOf(el);var d=Object.getOwnPropertyDescriptor(proto,'value')||Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value');if(d&&d.set)d.set.call(el,val);else el.value=val;if(el._valueTracker)el._valueTracker.setValue(prev===val?'__stale__':prev);el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));return true;}"
    /** Finds a snapshot number in the page or (same-origin) frames, since refs may live in an iframe. */
    private const val FIND_JS = "function __agentmtFind(n){var e=document.querySelector('[data-agentmt-id=\"'+n+'\"]');if(e)return e;var fr=document.querySelectorAll('iframe,frame');for(var i=0;i<fr.length;i++){try{var d=fr[i].contentDocument;if(!d)continue;e=d.querySelector('[data-agentmt-id=\"'+n+'\"]');if(e)return e;}catch(err){}}return null;}"

        private val AUTH_HOSTS = listOf("accounts.google.com", "accounts.youtube.com", "appleid.apple.com", "login.microsoftonline.com", "login.live.com",
            "auth0.com", "okta.com", "id.atlassian.com", "discord.com/oauth2", "github.com/login", "gitlab.com/oauth", "x.com/i/oauth2", "twitter.com/i/oauth2")
        private val AUTH_PATH = Regex("""(?i)/(oauth2?|authorize|signin|sign-in|login|sso|auth)(/|\?|$)|/dialog/oauth""")

        /** A sign-in page that should stay in a popup (it reports back to the opener when done). */
        fun isAuthUrl(u: String): Boolean {
            val noScheme = u.substringAfter("://").lowercase()
            val path = "/" + noScheme.substringAfter('/', "")
            return AUTH_HOSTS.any { noScheme.startsWith(it) || noScheme.contains(".$it") } || AUTH_PATH.containsMatchIn(path)
        }

        /** Google's "This browser or app may not be secure" page. */
        fun isGoogleRejected(u: String): Boolean = isGoogleSignIn(u) && (u.contains("/rejected", true) || u.contains("disallowed_useragent", true))

        private val GOOGLE_ACCOUNTS_HOST = Regex("""^accounts\.google\.[a-z.]+$""")

        fun isGoogleSignIn(u: String): Boolean {
            val host = extractHostFast(u)
            return host == "accounts.youtube.com" ||
                host == "myaccount.google.com" ||
                GOOGLE_ACCOUNTS_HOST.matches(host)
        }

        fun isGoogleAuthSupportUrl(u: String): Boolean {
            if (isGoogleSignIn(u)) return true
            val host = extractHostFast(u)
            return host == "ogs.google.com" ||
                host == "apis.google.com" ||
                host.startsWith("consent.google.") ||
                host == "consent.youtube.com"
        }

        private fun isOAuthPopupUrl(u: String): Boolean =
            isAuthUrl(u) || isGoogleSignIn(u) || u.contains("oauth", true) ||
                u.contains("accounts.", true) || u.contains("consent", true) ||
                u.contains("/signin", true) || u.contains("/login", true) || u.contains("/sso", true)

        fun unwrapRedirectUrl(raw: String): String {
            val trimmed = raw.trim()
            val parsed = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return trimmed
            val host = parsed.host?.lowercase().orEmpty()
            val path = parsed.path.orEmpty()
            val query = parsed.rawQuery.orEmpty()
            if ((host.contains("google.") && (path == "/url" || path == "/goto")) && query.isNotBlank()) {
                for (pair in query.split('&')) {
                    val eq = pair.indexOf('=')
                    if (eq <= 0) continue
                    val key = pair.substring(0, eq)
                    if (key == "q" || key == "url") {
                        val decoded = runCatching { java.net.URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrNull()
                        if (!decoded.isNullOrBlank() && (decoded.startsWith("http://") || decoded.startsWith("https://"))) {
                            return unwrapRedirectUrl(decoded)
                        }
                    }
                }
            }
            if (query.isBlank()) return trimmed
            val kept = query.split('&').filter { pair ->
                val key = pair.substringBefore('=').lowercase()
                !key.startsWith("utm_") && key != "fbclid" && key != "gclid" && key != "ved" && key != "usg"
            }
            val base = trimmed.substringBefore('?')
            return if (kept.isEmpty()) base else "$base?${kept.joinToString("&")}"
        }

        private fun extractHostFast(u: String): String =
            runCatching { java.net.URI(u).host?.lowercase() }.getOrNull()
                ?: u.substringAfter("://", "").substringBefore('/').substringBefore(':').lowercase()

        fun normalizeUrl(raw: String, engine: String = "Google"): String {
            val t = raw.trim()
            return when {
                t.startsWith("http://") || t.startsWith("https://") || t.startsWith("about:") -> t
                t.contains(' ') || !t.contains('.') -> searchUrl(t, engine)
                else -> "https://$t"
            }
        }

        private fun searchUrl(query: String, engine: String): String {
            val q = Uri.encode(query)
            return when (engine) {
                "Bing" -> "https://www.bing.com/search?q=$q"
                "DuckDuckGo" -> "https://duckduckgo.com/?q=$q"
                "Brave" -> "https://search.brave.com/search?q=$q"
                "Qwant" -> "https://www.qwant.com/?q=$q"
                "Yahoo" -> "https://search.yahoo.com/search?p=$q"
                "Startpage" -> "https://www.startpage.com/sp/search?query=$q"
                "Ecosia" -> "https://www.ecosia.org/search?q=$q"
                "Mojeek" -> "https://www.mojeek.com/search?q=$q"
                "SearX" -> "https://searx.be/search?q=$q"
                else -> "https://www.google.com/search?q=$q"
            }
        }

        /** evaluateJavascript returns a JSON value; strings come back quoted. */
        fun decode(res: String?): String {
            if (res == null || res == "null" || res == "undefined") return ""
            return if (res.startsWith("\"")) runCatching { JSONArray("[$res]").getString(0) }.getOrDefault(res) else res
        }

        private val SNAPSHOT_JS = """
(function(){
 var sel='a[href],button,input:not([type=hidden]),textarea,select,summary,[role=button],[role=link],[role=tab],[role=menuitem],[role=checkbox],[role=option],[onclick],[contenteditable=""],[contenteditable=true],label[for]';
 var out=[],n=0,skipped=0,frames=0,seen={};
 document.querySelectorAll('[data-agentmt-id]').forEach(function(e){e.removeAttribute('data-agentmt-id');});
 function vis(e){ if(!e) return false; var r=e.getBoundingClientRect(); var st=getComputedStyle(e);
  return !((r.width<2&&r.height<2)||st.visibility==='hidden'||st.display==='none'||e.disabled); }
 function label(e){ var t=e.getAttribute('aria-label')||e.getAttribute('aria-labelledby')&&(document.getElementById(e.getAttribute('aria-labelledby'))||{}).innerText||e.innerText||e.value||e.getAttribute('placeholder')||e.getAttribute('title')||e.getAttribute('alt')||e.name||'';
  if(!t&&e.labels&&e.labels.length) t=e.labels[0].innerText||'';
  if(!t&&e.id) { var l=document.querySelector('label[for="'+e.id.replace(/"/g,'\\"')+'"]'); if(l) t=l.innerText||''; }
  return String(t).trim().replace(/\s+/g,' ').slice(0,80); }
 function scan(doc,depth){
  var els;
  try{ els=doc.querySelectorAll(sel); }catch(err){ return; }
  for(var i=0;i<els.length&&n<150;i++){ var e=els[i];
   if(!vis(e)){ skipped++; continue; }
   var key=(depth||0)+'|'+e.tagName+'|'+(e.id||'')+'|'+label(e);
   if(seen[key]) continue; seen[key]=1;
   n++; e.setAttribute('data-agentmt-id',n);
   var tag=e.tagName.toLowerCase(), ty=e.type&&tag==='input'?(' type='+e.type):'';
   var lb=label(e);
   if(tag==='input'&&e.value&&e.type!=='password') lb+=' (value: '+String(e.value).slice(0,40)+')';
   if(e.checked) lb+=' [checked]';
   if(e.getAttribute('aria-expanded')) lb+=' [expanded='+e.getAttribute('aria-expanded')+']';
   var href=(tag==='a'&&e.href)?(' -> '+String(e.href).slice(0,120)):'';
   out.push('['+n+'] '+tag+ty+' "'+lb+'"'+href+(depth?' (frame)':''));
  }
  if(depth<1){ var fr=doc.querySelectorAll('iframe,frame'); for(var j=0;j<fr.length&&n<150;j++){ var fw=fr[j];
   try{ if(fw.contentDocument && fw.contentDocument.body){ frames++; scan(fw.contentDocument,depth+1); } }catch(err){} } }
 }
 scan(document,0);
 var text=(document.body?document.body.innerText:'').replace(/[ \t]+/g,' ').replace(/\n\s*\n+/g,'\n').slice(0,MAXT);
 var gate='';
 if(location.href.indexOf('accounts.google.com/v3/signin/rejected')>=0||/This browser or app may not be secure/i.test(text)){
  gate='Google Sign-In rejected embedded WebView. Stop retrying here and tell the user to tap "Use Chrome Tab" or sign in with real Chrome.';
 } else if(document.querySelector('.cf-turnstile,[data-testid="captcha-slot"],input[name="cf-turnstile-response"],iframe[src*="challenges.cloudflare.com"],script[src*="challenges.cloudflare.com/turnstile"]')||typeof window.turnstile!=='undefined'){
  gate='Cloudflare Turnstile CAPTCHA detected. Do not bypass or blind-retry; ask the user to open Browser / Chrome Tab to complete verification manually.';
 } else if(document.querySelector('.g-recaptcha,iframe[src*="google.com/recaptcha"],.h-captcha,iframe[src*="hcaptcha.com"]')){
  gate='CAPTCHA challenge detected. Do not bypass or blind-retry; ask the user to complete verification manually in Browser.';
 }
 return JSON.stringify({title:document.title,url:location.href,text:text,elements:out.join('\n'),gate:gate,frames:frames,skipped:skipped,scrollY:Math.round(scrollY),docHeight:(document.documentElement?document.documentElement.scrollHeight:0)});
})()
""".trimIndent()
    }
}
