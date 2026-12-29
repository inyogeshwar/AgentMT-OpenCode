package com.inyogeshwar.agentmt.feature.browser

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LayersClear
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.inyogeshwar.agentmt.app.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private val QUICK_SITES = listOf(
    "Google" to "https://www.google.com",
    "Gemini" to "https://gemini.google.com",
    "Flow" to "https://flow.google.com",
    "YT Music" to "https://music.youtube.com",
    "Contacts" to "https://contacts.google.com",
    "Gmail" to "https://mail.google.com",
    "GitHub" to "https://github.com",
    "Web Store" to "https://chromewebstore.google.com",
)

private val HOME_SEARCH_ENGINES = listOf(
    "Google", "Brave", "DuckDuckGo", "Qwant", "Bing", "Startpage", "Ecosia",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BrowserScreen(c: AppContainer, onBack: () -> Unit, onExtensions: () -> Unit) {
    val b = c.browser
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val settings by c.settings.state.collectAsState()
    val url by b.url.collectAsState()
    val title by b.title.collectAsState()
    val progress by b.progress.collectAsState()
    val canBack by b.canGoBack.collectAsState()
    val canFwd by b.canGoForward.collectAsState()
    val desktop by b.desktop.collectAsState()
    val agent by b.agentAction.collectAsState()
    val scripts by b.scripts.scripts.collectAsState()
    val extensions by c.extensions.extensions.collectAsState()
    val blockedAds by b.blockedAdsCount.collectAsState()
    val dnrRulesCount by b.adBlockRulesCount.collectAsState()
    val tabs by b.tabs.collectAsState()
    val activeTabId by b.activeTabId.collectAsState()
    val tabThumbs by b.tabThumbs.collectAsState()
    val recentHistory by b.recentHistory.collectAsState()
    val pageError by b.pageError.collectAsState()
    val googleSignInUrl by b.googleSignInUrl.collectAsState()
    val chromeExtUrl by b.chromeExtensionOffer.collectAsState()
    val popupWeb by b.popupWebView.collectAsState()
    val popupUrl by b.popupUrl.collectAsState()
    val longPressLink by b.longPressLink.collectAsState()
    var homeShortcutHit by remember { mutableStateOf<BrowserController.LinkHitResult?>(null) }
    val toolbarColor = MaterialTheme.colorScheme.surface.toArgb()

    var hideGoogleBanner by remember(googleSignInUrl) { mutableStateOf(false) }
    var showTabsSheet by remember { mutableStateOf(false) }
    var tabSearch by remember { mutableStateOf("") }
    var showHistorySheet by remember { mutableStateOf(false) }
    var historySearch by remember { mutableStateOf("") }
    val browserDownloads by b.downloads.collectAsState()
    val latestDownload by b.latestDownload.collectAsState()
    var showDownloadsSheet by remember { mutableStateOf(false) }
    var downloadSearch by remember { mutableStateOf("") }
    var downloadCategory by remember { mutableStateOf(DownloadCategory.All) }
    var downloadBanner by remember { mutableStateOf<BrowserDownload?>(null) }
    var showSiteInfo by remember { mutableStateOf(false) }
    var showCookieDialog by remember { mutableStateOf(false) }
    var cookiePasteText by remember { mutableStateOf("") }
    var extQuickMenu by remember { mutableStateOf(false) }
    var popupExt by remember { mutableStateOf<BrowserExtension?>(null) }
    var showDevTools by remember { mutableStateOf(false) }
    var alsoClearCookies by remember { mutableStateOf(false) }
    var addressField by remember { mutableStateOf(TextFieldValue(url)) }
    var editing by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var pullFraction by remember { mutableFloatStateOf(0f) }
    var pullRefreshing by remember { mutableStateOf(false) }

    val focus = LocalFocusManager.current
    val searchFocusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (b.activeTabId.value == null) b.view()
    }
    LaunchedEffect(url) {
        if (!editing) addressField = TextFieldValue(url)
    }
    LaunchedEffect(progress) {
        if (progress >= 100 && pullRefreshing) {
            delay(250)
            pullRefreshing = false
        }
    }
    LaunchedEffect(pullRefreshing) {
        if (pullRefreshing) {
            delay(6000)
            pullRefreshing = false
        }
    }
    LaunchedEffect(editing) {
        if (editing) {
            delay(40)
            runCatching { searchFocusRequester.requestFocus() }
        }
    }
    LaunchedEffect(agent) { if (agent != null) { delay(4000); b.agentAction.value = null } }
    LaunchedEffect(latestDownload) {
        val dl = latestDownload ?: return@LaunchedEffect
        downloadBanner = dl
        delay(5500)
        if (downloadBanner?.id == dl.id) {
            downloadBanner = null
            b.latestDownload.value = null
        }
    }
    val hasActiveDownloads = remember(browserDownloads) { browserDownloads.any { it.isActive } }
    LaunchedEffect(showDownloadsSheet, hasActiveDownloads) {
        if (showDownloadsSheet) {
            b.refreshDownloads()
            while (showDownloadsSheet && hasActiveDownloads) {
                delay(800)
                b.refreshDownloads()
            }
        }
    }

    var offer by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        pending?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data)); pending = null
    }
    var cookieMsg by remember { mutableStateOf<String?>(null) }
    val cookiePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            cookieMsg = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                    val n = CookieImporter.importToWebView(text, popupUrl ?: url)
                    if (n > 0) {
                        showCookieDialog = false
                        "Imported $n cookies. Reload the page."
                    } else {
                        "No valid cookies found (supports Netscape .txt, JSON, or Cookie header)."
                    }
                }.getOrElse { "Cookie import failed: ${it.message}" }
            }
        }
    }
    DisposableEffect(Unit) {
        b.fileChooser = { cb, intent -> pending?.onReceiveValue(null); pending = cb
            runCatching { picker.launch(intent) }.onFailure { cb.onReceiveValue(null); pending = null }; true }
        b.onDownload = { u, ua, cd, mt ->
            val base = u.substringBefore('?')
            if (base.endsWith(".user.js") || base.endsWith(".crx") || ChromeExtInstaller.extractExtensionId(u) != null) {
                offer = u
            } else {
                val entry = b.downloadUrl(u, userAgent = ua, contentDisposition = cd, mimeType = mt)
                if (entry != null) {
                    android.widget.Toast.makeText(
                        ctx,
                        "Downloading to Downloads/AgentMT/${entry.fileName}",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
        b.onUserScriptLink = { u -> offer = u }
        onDispose { b.fileChooser = null; b.onDownload = null; b.onUserScriptLink = null; b.dismissPopup(); b.detach() }
    }
    BackHandler(enabled = editing || popupWeb != null || canBack) {
        when {
            editing -> {
                editing = false
                addressField = TextFieldValue(url)
                focus.clearFocus()
            }
            popupWeb != null -> b.dismissPopup()
            else -> b.view().goBack()
        }
    }

    fun openEditor(initialText: String = url, selectAll: Boolean = true) {
        addressField = TextFieldValue(
            text = initialText,
            selection = if (selectAll) TextRange(0, initialText.length) else TextRange(initialText.length),
        )
        editing = true
    }

    fun go(text: String) {
        val clean = text.trim()
        if (clean.isNotBlank()) {
            b.view().loadUrl(BrowserController.normalizeUrl(clean, settings.searchEngine))
            editing = false
            focus.clearFocus()
        }
    }

    fun shareUrl(targetUrl: String) {
        if (targetUrl.isBlank()) return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, targetUrl)
            if (title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
        }
        runCatching { ctx.startActivity(Intent.createChooser(send, "Share link")) }
    }

    val displayAddress = remember(url) {
        val clean = url.trim()
        if (clean.startsWith("https://")) clean.removePrefix("https://").removePrefix("www.").trimEnd('/')
        else if (clean.startsWith("http://")) clean.removePrefix("http://").trimEnd('/')
        else clean
    }

    Scaffold(
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
                if (editing) {
                    // Expanded Chrome-style Omnibox editor with auto-select, clear (X), and Cancel
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shadowElevation = 4.dp,
                            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                            modifier = Modifier.weight(1f).height(44.dp),
                        ) {
                            Row(
                                Modifier.fillMaxSize().padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Outlined.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (addressField.text.isEmpty()) {
                                        Text(
                                            "Search ${settings.searchEngine} or type URL",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = addressField,
                                        onValueChange = { addressField = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Uri,
                                            imeAction = ImeAction.Go,
                                        ),
                                        keyboardActions = KeyboardActions(onGo = { go(addressField.text) }),
                                        modifier = Modifier.fillMaxWidth().focusRequester(searchFocusRequester),
                                    )
                                }
                                if (addressField.text.isNotEmpty()) {
                                    IconButton(
                                        onClick = { addressField = TextFieldValue("") },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Clear search",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        TextButton(
                            onClick = {
                                editing = false
                                addressField = TextFieldValue(url)
                                focus.clearFocus()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text("Cancel")
                        }
                    }
                } else {
                    // Clean idle Chrome-style top bar with wide clickable URL pill
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Filled.Close, "Close browser", modifier = Modifier.size(20.dp))
                        }
                        Surface(
                            onClick = { openEditor(url, selectAll = true) },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shadowElevation = 1.5.dp,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.weight(1f).height(40.dp),
                        ) {
                            Row(
                                Modifier.fillMaxSize().padding(start = 4.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = { if (url.startsWith("http")) showSiteInfo = true else openEditor(url, selectAll = true) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = when {
                                            url.startsWith("https://") -> Icons.Outlined.Lock
                                            url.startsWith("http://") -> Icons.Outlined.Public
                                            else -> Icons.Outlined.Search
                                        },
                                        contentDescription = "Site info",
                                        modifier = Modifier.size(16.dp),
                                        tint = if (url.startsWith("https://")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = displayAddress.ifBlank { "Search or type URL" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (displayAddress.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (desktop) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.padding(end = 4.dp),
                                    ) {
                                        Text(
                                            "PC",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        if (progress < 100) b.view().stopLoading() else b.view().reload()
                                    },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        if (progress < 100) Icons.Filled.Close else Icons.Filled.Refresh,
                                        contentDescription = if (progress < 100) "Stop" else "Reload",
                                        modifier = Modifier.size(17.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        val popupExtsQuick = extensions.filter { it.enabled && it.defaultPopup.isNotBlank() }
                        val standaloneEnabledCount = scripts.count { s ->
                            if (!s.enabled) return@count false
                            val orig = b.scripts.originOf(s.id)
                            extensions.none { ext ->
                                (ext.id.startsWith("plugin:") && orig.startsWith("${ext.id}:")) ||
                                    (ext.origin.isNotBlank() && orig == ext.origin) ||
                                    (ext.id.startsWith("cws:") && orig == ext.id)
                            }
                        }
                        val activeExtTotal = extensions.count { it.enabled } + standaloneEnabledCount
                        Box {
                            IconButton(
                                onClick = {
                                    if (popupExtsQuick.isNotEmpty()) extQuickMenu = true
                                    else onExtensions()
                                },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Extension,
                                    contentDescription = "Extensions ($activeExtTotal)",
                                    modifier = Modifier.size(20.dp),
                                    tint = if (activeExtTotal > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DropdownMenu(expanded = extQuickMenu, onDismissRequest = { extQuickMenu = false }) {
                                popupExtsQuick.forEach { pe ->
                                    DropdownMenuItem(
                                        text = { Text(pe.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        onClick = { extQuickMenu = false; popupExt = pe },
                                        leadingIcon = { Icon(Icons.Outlined.Extension, null, tint = MaterialTheme.colorScheme.primary) },
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Manage extensions ($activeExtTotal)") },
                                    onClick = { extQuickMenu = false; onExtensions() },
                                    leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                                )
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        Surface(
                            onClick = {
                                b.captureAllTabThumbs()
                                tabSearch = ""
                                showTabsSheet = true
                            },
                            shape = RoundedCornerShape(7.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.6.dp, MaterialTheme.colorScheme.onSurfaceVariant),
                            modifier = Modifier.size(26.dp),
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    tabs.size.coerceAtLeast(1).toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { menu = true }, modifier = Modifier.size(38.dp)) {
                                Icon(Icons.Filled.MoreVert, "More")
                            }
                            DropdownMenu(menu, { menu = false }, modifier = Modifier.widthIn(min = 248.dp)) {
                                // Chrome-style top quick-action icon row
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(onClick = { menu = false; b.view().goBack() }, enabled = canBack, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = { menu = false; b.view().goForward() }, enabled = canFwd, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, "Forward", Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = { menu = false; b.view().loadUrl("https://www.google.com") }, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Filled.Home, "Home", Modifier.size(20.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            menu = false
                                            scope.launch {
                                                b.dismissOverlay()
                                                cookieMsg = "Cleared page overlays."
                                            }
                                        },
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Icon(Icons.Outlined.LayersClear, "Dismiss overlays", Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = { menu = false; b.view().reload() }, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Filled.Refresh, "Reload", Modifier.size(20.dp))
                                    }
                                }
                                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                DropdownMenuItem(
                                    text = { Text("New tab") },
                                    onClick = { menu = false; b.newTab("https://www.google.com", select = true) },
                                    leadingIcon = { Icon(Icons.Filled.Add, null) },
                                )
                                DropdownMenuItem(
                                    text = { Text("History (${recentHistory.size})") },
                                    onClick = { menu = false; historySearch = ""; showHistorySheet = true },
                                    leadingIcon = { Icon(Icons.Outlined.History, null) },
                                )
                                val activeDlCount = browserDownloads.count { it.isActive }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (activeDlCount > 0) "Downloads · $activeDlCount active"
                                            else "Downloads (${browserDownloads.size})",
                                        )
                                    },
                                    onClick = {
                                        menu = false
                                        downloadSearch = ""
                                        b.refreshDownloads()
                                        showDownloadsSheet = true
                                    },
                                    leadingIcon = { Icon(Icons.Outlined.Download, null) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Desktop site") },
                                    onClick = { menu = false; b.setDesktop(!desktop) },
                                    leadingIcon = { Icon(Icons.Outlined.DesktopWindows, null) },
                                    trailingIcon = {
                                        if (desktop) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            buildString {
                                                append("Ad blocker")
                                                if (blockedAds > 0) append(" · $blockedAds blocked")
                                                else if (dnrRulesCount > 0) append(" · ${dnrRulesCount} rules")
                                            },
                                        )
                                    },
                                    onClick = {
                                        menu = false
                                        c.settings.update { it.copy(browserAdBlock = !it.browserAdBlock) }
                                        b.view().reload()
                                    },
                                    leadingIcon = { Icon(Icons.Outlined.Shield, null) },
                                    trailingIcon = {
                                        if (settings.browserAdBlock || dnrRulesCount > 0) {
                                            Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                    },
                                )
                                val popupExts = extensions.filter { it.enabled && it.defaultPopup.isNotBlank() }
                                popupExts.forEach { pe ->
                                    DropdownMenuItem(
                                        text = { Text("${pe.name} (popup)") },
                                        onClick = { menu = false; popupExt = pe },
                                        leadingIcon = { Icon(Icons.Outlined.Extension, null, tint = MaterialTheme.colorScheme.primary) },
                                    )
                                }
                                val standaloneEnabledScripts = scripts.count { s ->
                                    if (!s.enabled) return@count false
                                    val orig = b.scripts.originOf(s.id)
                                    extensions.none { ext ->
                                        (ext.id.startsWith("plugin:") && orig.startsWith("${ext.id}:")) ||
                                            (ext.origin.isNotBlank() && orig == ext.origin) ||
                                            (ext.id.startsWith("cws:") && orig == ext.id)
                                    }
                                }
                                val totalActiveExt = extensions.count { it.enabled } + standaloneEnabledScripts
                                DropdownMenuItem(
                                    text = { Text("Extensions ($totalActiveExt)") },
                                    onClick = { menu = false; onExtensions() },
                                    leadingIcon = { Icon(Icons.Outlined.Extension, null) },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (showDevTools) "Hide Developer tools" else "Developer tools (Inspect)") },
                                    onClick = { menu = false; showDevTools = !showDevTools },
                                    leadingIcon = { Icon(Icons.Outlined.Code, null) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Import cookies (.txt / JSON / Paste)") },
                                    onClick = { menu = false; showCookieDialog = true },
                                    leadingIcon = { Icon(Icons.Outlined.Storage, null) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Open in Chrome Tab") },
                                    onClick = { menu = false; b.openInPhoneChrome(url, ctx, toolbarColor) },
                                    enabled = url.startsWith("http"),
                                    leadingIcon = { Icon(Icons.Outlined.Language, null) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Open in another app") },
                                    onClick = { menu = false; runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                                    enabled = url.startsWith("http"),
                                )
                                DropdownMenuItem(
                                    text = { Text("Clear cache & history") },
                                    onClick = { menu = false; alsoClearCookies = false; confirmClear = true },
                                    leadingIcon = { Icon(Icons.Outlined.DeleteSweep, null) },
                                )
                            }
                        }
                    }
                }
                cookieMsg?.let { m ->
                    Text(
                        m,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp).clickable { cookieMsg = null },
                    )
                }
                if (progress < 100) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth().height(2.dp))
                else Spacer(Modifier.height(2.dp))
                downloadBanner?.let { dl ->
                    val currentDl = browserDownloads.firstOrNull { it.id == dl.id } ?: dl
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Download, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (currentDl.isComplete) "Downloaded ${currentDl.fileName}"
                                else "Downloading ${currentDl.fileName}…",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (currentDl.isComplete) {
                                TextButton(
                                    onClick = {
                                        downloadBanner = null
                                        if (!BrowserDownloads.openDownload(ctx, currentDl)) {
                                            showDownloadsSheet = true
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                ) { Text("Open") }
                            }
                            TextButton(
                                onClick = {
                                    downloadBanner = null
                                    b.refreshDownloads()
                                    showDownloadsSheet = true
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp),
                            ) { Text("View") }
                            IconButton(onClick = { downloadBanner = null }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Filled.Close, "Dismiss", Modifier.size(14.dp))
                            }
                        }
                    }
                }
                pageError?.let { err ->
                    Surface(color = MaterialTheme.colorScheme.errorContainer) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Couldn't load page: $err",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = { b.dismissPageError(); b.view().reload() }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Text("Retry")
                            }
                            if (url.startsWith("http")) {
                                TextButton(onClick = { b.openInPhoneChrome(url, ctx, toolbarColor) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                    Text("Chrome Tab")
                                }
                            }
                            IconButton(onClick = { b.dismissPageError() }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Filled.Close, "Dismiss", Modifier.size(15.dp))
                            }
                        }
                    }
                }
                googleSignInUrl?.takeIf { !hideGoogleBanner }?.let { gUrl ->
                    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (BrowserController.isGoogleRejected(gUrl)) "Google blocked sign-in in this browser. Sign in with Chrome Tab, or use the site's email login here. A Chrome Tab login stays in Chrome; the agent can't use that session."
                                else "Google sign-in: type your login here yourself. If Google says this browser isn't secure, use Sign in with Chrome Tab.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = { b.openInPhoneChrome(gUrl, ctx, toolbarColor) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("Chrome Tab")
                            }
                            TextButton(
                                onClick = {
                                    b.clearGoogleCookies()
                                    cookieMsg = "Google session cleared. Sign in or import new cookies."
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp),
                            ) {
                                Text("Switch")
                            }
                            IconButton(onClick = { hideGoogleBanner = true }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Filled.Close, "Dismiss", Modifier.size(16.dp))
                            }
                        }
                    }
                }
                chromeExtUrl?.let { extUrl ->
                    Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Chrome Web Store extension detected",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = { offer = extUrl }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("Install")
                            }
                        }
                    }
                }
                agent?.let {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.SmartToy, null, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                            Text("Agent: $it", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (!editing) {
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(
                            Modifier.fillMaxWidth().navigationBarsPadding().height(50.dp).padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            IconButton(onClick = { b.view().goBack() }, enabled = canBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                            IconButton(onClick = { b.view().goForward() }, enabled = canFwd) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Forward") }
                            IconButton(onClick = { b.openHome() }) { Icon(Icons.Filled.Home, "Home") }
                            Surface(
                                onClick = {
                                    b.captureAllTabThumbs()
                                    tabSearch = ""
                                    showTabsSheet = true
                                },
                                shape = RoundedCornerShape(7.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant),
                                modifier = Modifier.size(26.dp),
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(tabs.size.coerceAtLeast(1).toString(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Browser menu") }
                        }
                    }
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val curTabId = activeTabId
                if (curTabId != null) {
                    key(curTabId) {
                        val onRefreshTriggered = remember(curTabId) {
                            {
                                pullRefreshing = true
                                (b.tabView(curTabId) ?: b.view()).reload()
                            }
                        }
                        DisposableEffect(curTabId) {
                            b.tabView(curTabId)?.let { web ->
                                runCatching {
                                    web.onResume()
                                    web.resumeTimers()
                                }
                            }
                            onDispose { }
                        }
                        AndroidView(
                            factory = { viewCtx ->
                                val w = (b.tabView(curTabId) ?: b.view()).also { web ->
                                    (web.parent as? ViewGroup)?.removeView(web)
                                    web.layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    )
                                    runCatching {
                                        web.onResume()
                                        web.resumeTimers()
                                    }
                                }
                                PullRefreshWebContainer(
                                    context = viewCtx,
                                    webView = w,
                                    onPullFraction = { f -> pullFraction = f },
                                    onRefresh = onRefreshTriggered,
                                )
                            },
                            update = { container ->
                                val w = b.tabView(curTabId) ?: return@AndroidView
                                if (w.parent !== container) {
                                    (w.parent as? ViewGroup)?.removeView(w)
                                    container.setWebView(w)
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                if (!editing && (url.isBlank() || url == "about:blank")) {
                    BrowserHomeOverlay(
                        searchEngine = settings.searchEngine,
                        history = recentHistory,
                        onSelectEngine = { eng -> c.settings.update { it.copy(searchEngine = eng) } },
                        onOpenSearch = { openEditor("", selectAll = true) },
                        onOpenUrl = { u -> go(u) },
                        onLongPressUrl = { label, u ->
                            homeShortcutHit = BrowserController.LinkHitResult(
                                url = u,
                                cleanUrl = BrowserController.unwrapRedirectUrl(u),
                                title = label,
                            )
                        },
                    )
                }

                // Chrome-style floating circular pull-to-refresh spinner
                val indicatorFraction = if (pullRefreshing) 1f else pullFraction
                if (indicatorFraction > 0.05f) {
                    val maxTravelPx = with(LocalDensity.current) { 56.dp.toPx() }
                    val offsetY = ((indicatorFraction.coerceIn(0f, 1.25f) * maxTravelPx) - maxTravelPx * 0.45f).roundToInt()
                    Surface(
                        shape = CircleShape,
                        shadowElevation = 6.dp,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset { IntOffset(0, offsetY) }
                            .size(40.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (pullRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.4.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Icon(
                                    Icons.Filled.Refresh,
                                    contentDescription = "Pull to refresh",
                                    tint = if (pullFraction >= 1f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .graphicsLayer { rotationZ = pullFraction * 260f },
                                )
                            }
                        }
                    }
                }

                // Chrome-style Omnibox overlay with current page Share/Copy/Edit, quick sites & history
                androidx.compose.animation.AnimatedVisibility(
                    visible = editing,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val q = addressField.text.trim()
                    val filteredHistory = remember(recentHistory, q) {
                        val list = if (q.isEmpty()) recentHistory else recentHistory.filter {
                            it.url.contains(q, true) || it.title.contains(q, true)
                        }
                        list.take(10)
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 8.dp),
                        ) {
                            if (url.startsWith("http")) {
                                item {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Outlined.Public, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(10.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    title.ifBlank { displayAddress },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    url,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            IconButton(onClick = { shareUrl(url) }, modifier = Modifier.size(34.dp)) {
                                                Icon(Icons.Outlined.Share, "Share link", Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(url))
                                                    cookieMsg = "URL copied."
                                                    editing = false
                                                    focus.clearFocus()
                                                },
                                                modifier = Modifier.size(34.dp),
                                            ) {
                                                Icon(Icons.Outlined.ContentCopy, "Copy link", Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = {
                                                    addressField = TextFieldValue(url, TextRange(url.length))
                                                },
                                                modifier = Modifier.size(34.dp),
                                            ) {
                                                Icon(Icons.Outlined.Edit, "Edit URL", Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            if (q.isNotBlank()) {
                                val looksLikeUrl = !q.contains(' ') && q.contains('.')
                                item {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { go(q) }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            if (looksLikeUrl) Icons.Outlined.Public else Icons.Outlined.Search,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            if (looksLikeUrl) "Open $q" else "Search ${settings.searchEngine} for \"$q\"",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                            item {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    QUICK_SITES.forEach { (label, siteUrl) ->
                                        AssistChip(
                                            onClick = { go(siteUrl) },
                                            label = { Text(label) },
                                        )
                                    }
                                }
                            }
                            if (filteredHistory.isNotEmpty()) {
                                item {
                                    Text(
                                        "Recent",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                    )
                                }
                                itemsIndexed(filteredHistory, key = { idx, item -> "$idx:${item.url}" }) { _, item ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { go(item.url) }
                                            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Outlined.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                item.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                item.url,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                addressField = TextFieldValue(item.url, TextRange(item.url.length))
                                            },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                Icons.Filled.NorthWest,
                                                contentDescription = "Fill into search bar",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (showDevTools && !editing) {
                BrowserDevToolsPanel(
                    b = b,
                    url = url,
                    desktop = desktop,
                    onToggleDesktop = { b.setDesktop(!desktop) },
                    onClearCache = { b.clearCacheAndHistory(clearCookies = false); cookieMsg = "Cache & history cleared." },
                    onClose = { showDevTools = false },
                )
            }
        }
    }

    if (showTabsSheet) {
        ModalBottomSheet(onDismissRequest = { showTabsSheet = false }) {
            val filteredTabs = remember(tabs, tabSearch) {
                val q = tabSearch.trim()
                if (q.isEmpty()) tabs else tabs.filter {
                    it.title.contains(q, true) || it.url.contains(q, true)
                }
            }
            Column(
                Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tabs (${tabs.size.coerceAtLeast(1)})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        c.settings.update { it.copy(browserOneTab = !it.browserOneTab) }
                    }) {
                        Text(if (settings.browserOneTab) "One-tab: On" else "One-tab: Off")
                    }
                    TextButton(onClick = {
                        tabs.forEach { b.closeTab(it.id) }
                        b.newTab("https://www.google.com", select = true)
                    }) {
                        Text("Close all", color = MaterialTheme.colorScheme.error)
                    }
                }
                OutlinedTextField(
                    value = tabSearch,
                    onValueChange = { tabSearch = it },
                    placeholder = { Text("Search your tabs") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (tabSearch.isNotEmpty()) {
                            IconButton(onClick = { tabSearch = "" }) {
                                Icon(Icons.Filled.Close, "Clear", Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(filteredTabs, key = { _, t -> t.id }) { idx, tab ->
                        val selected = tab.id == activeTabId
                        val thumb = tabThumbs[tab.id]
                        Surface(
                            onClick = { b.switchTab(tab.id); showTabsSheet = false },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                if (selected) 2.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            ),
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Outlined.Public, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        tab.title.ifBlank { "Tab ${idx + 1}" },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = { b.closeTab(tab.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Filled.Close, "Close tab", Modifier.size(15.dp))
                                    }
                                }
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp)
                                        .aspectRatio(1.05f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (thumb != null && !thumb.isRecycled) {
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = tab.title,
                                            contentScale = ContentScale.Crop,
                                            alignment = Alignment.TopCenter,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(
                                            Icons.Outlined.Language,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = (tab.url.removePrefix("https://").removePrefix("http://").ifBlank { "about:blank" }) +
                                        if (tab.desktop) " · Desktop" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
                Button(
                    onClick = { b.newTab(null, select = true); showTabsSheet = false },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New tab")
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    popupWeb?.let { pop ->
        Dialog(
            onDismissRequest = { b.dismissPopup() },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { b.dismissPopup() }) {
                            Icon(Icons.Filled.Close, "Close sign-in popup")
                        }
                        Text("Sign in popup", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                val target = (popupUrl ?: url).takeIf { it.startsWith("http") } ?: return@TextButton
                                b.openInPhoneChrome(target, ctx, toolbarColor)
                                b.dismissPopup()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text("Chrome Tab")
                        }
                        TextButton(
                            onClick = { showCookieDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text("Cookies")
                        }
                        TextButton(
                            onClick = {
                                b.clearGoogleCookies()
                                b.dismissPopup()
                                cookieMsg = "Google session cleared. Sign in or import cookies."
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp),
                        ) {
                            Text("Switch")
                        }
                    }
                    HorizontalDivider()
                    AndroidView(
                        factory = { _ ->
                            pop.also { w ->
                                (w.parent as? ViewGroup)?.removeView(w)
                                w.onResume()
                                w.resumeTimers()
                            }
                        },
                        update = { w -> w.onResume(); w.requestLayout() },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            }
        }
    }

    offer?.let { link -> InstallScriptDialog(c, link, onDone = { offer = null }) }
    popupExt?.let { ext -> ExtensionPopupDialog(c = c, ext = ext, onDismiss = { popupExt = null }) }

    if (showDownloadsSheet) {
        BrowserDownloadsSheet(
            downloads = browserDownloads,
            search = downloadSearch,
            onSearch = { downloadSearch = it },
            category = downloadCategory,
            onCategory = { downloadCategory = it },
            onOpen = { item ->
                if (!BrowserDownloads.openDownload(ctx, item)) {
                    cookieMsg = "File not found on device (${item.fileName})."
                }
            },
            onShare = { item ->
                if (!BrowserDownloads.shareDownload(ctx, item)) {
                    cookieMsg = "Couldn't share ${item.fileName}."
                }
            },
            onRetry = { item ->
                b.downloadUrl(item.url, suggestedName = item.fileName)
            },
            onCancel = { item -> b.cancelDownload(item.id) },
            onRemove = { item, deleteFile -> b.removeDownload(item.id, deleteFile = deleteFile) },
            onClearAll = { b.clearDownloads() },
            onCopyUrl = { urlText ->
                clipboard.setText(AnnotatedString(urlText))
                cookieMsg = "Download URL copied."
            },
            onDismiss = { showDownloadsSheet = false },
        )
    }

    if (showHistorySheet) {
        ModalBottomSheet(onDismissRequest = { showHistorySheet = false }) {
            val filtered = remember(recentHistory, historySearch) {
                val q = historySearch.trim()
                if (q.isEmpty()) recentHistory else recentHistory.filter {
                    it.title.contains(q, true) || it.url.contains(q, true)
                }
            }
            val fmt = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT) }
            Column(
                Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("History (${recentHistory.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(
                        enabled = recentHistory.isNotEmpty(),
                        onClick = { b.clearHistoryOnly(); cookieMsg = "Browsing history cleared." },
                    ) {
                        Text("Clear all", color = MaterialTheme.colorScheme.error)
                    }
                }
                OutlinedTextField(
                    value = historySearch,
                    onValueChange = { historySearch = it },
                    placeholder = { Text("Search history") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (historySearch.isNotEmpty()) {
                            IconButton(onClick = { historySearch = "" }) {
                                Icon(Icons.Filled.Close, "Clear", Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (filtered.isEmpty()) {
                    Text(
                        "No browsing history yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp).align(Alignment.CenterHorizontally),
                    )
                } else {
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        itemsIndexed(filtered, key = { idx, item -> "$idx:${item.url}:${item.visitedAt}" }) { _, item ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        showHistorySheet = false
                                        b.view().loadUrl(item.url)
                                    }
                                    .padding(start = 8.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Outlined.History, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${item.url.removePrefix("https://").removePrefix("http://")} · ${fmt.format(java.util.Date(item.visitedAt))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { b.removeHistoryEntry(item.url) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Filled.Close, "Remove from history", Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    if (showSiteInfo) {
        ModalBottomSheet(onDismissRequest = { showSiteInfo = false }) {
            val host = remember(url) { NetRequestBlocker.extractHost(url).ifBlank { url } }
            var siteStats by remember(url, showSiteInfo) { mutableStateOf(b.siteCookieStats(url)) }
            val lastVisit = remember(recentHistory, url) { recentHistory.firstOrNull { it.url == url } }
            val fmt = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT) }
            Column(
                Modifier.navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (url.startsWith("https://")) Icons.Outlined.Lock else Icons.Outlined.Public,
                        null,
                        tint = if (url.startsWith("https://")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(host, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (url.startsWith("https://")) "Connection is secure (HTTPS)" else "Connection is not encrypted (HTTP)",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Storage, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Cookies and site data", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${siteStats.first} cookie(s) · ${siteStats.second} B stored",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { showSiteInfo = false; showCookieDialog = true },
                        ) {
                            Icon(Icons.Outlined.Download, "Import cookies")
                        }
                        IconButton(
                            onClick = {
                                b.clearSiteData(url)
                                siteStats = b.siteCookieStats(url)
                                cookieMsg = "Cleared cookies & data for $host."
                                showSiteInfo = false
                            },
                        ) {
                            Icon(Icons.Outlined.Delete, "Delete site data", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (lastVisit != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.History, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "Last visited: ${fmt.format(java.util.Date(lastVisit.visitedAt))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.DesktopWindows, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Text("Desktop site", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = desktop, onCheckedChange = { b.setDesktop(it) })
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Shield, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Ad blocker", style = MaterialTheme.typography.bodyMedium)
                        if (blockedAds > 0) {
                            Text("$blockedAds blocked on this page", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Switch(
                        checked = settings.browserAdBlock,
                        onCheckedChange = { v -> c.settings.update { it.copy(browserAdBlock = v) }; b.view().reload() },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear browser cache & history?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Clears cached pages, search history, visited history, form data and site storage in one tap.")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = alsoClearCookies, onCheckedChange = { alsoClearCookies = it })
                    Spacer(Modifier.width(6.dp))
                    Text("Also clear cookies & sign out of all sites", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                b.clearCacheAndHistory(clearCookies = alsoClearCookies)
                confirmClear = false
                cookieMsg = if (alsoClearCookies) "Cache, history & cookies cleared." else "Cache & history cleared."
                b.view().reload()
            }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )

    if (showCookieDialog) AlertDialog(
        onDismissRequest = { showCookieDialog = false },
        title = { Text("Import cookies") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Paste Netscape cookies.txt, Cookie-Editor JSON, or a Cookie: header string.\nTip: For Gemini, Flow, Contacts & YT Music, export All Domains (cookies.txt) or cookies from accounts.google.com + youtube.com (Gmail-only export signs in Gmail only).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = cookiePasteText,
                    onValueChange = { cookiePasteText = it },
                    placeholder = { Text("[{\"name\":\"SID\",\"value\":\"...\",\"domain\":\".google.com\"}]") },
                    minLines = 4,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodySmall,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { cookiePicker.launch("*/*") },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.FolderOpen, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick file")
                    }
                    OutlinedButton(
                        onClick = {
                            b.clearGoogleCookies()
                            cookieMsg = "Old Google cookies cleared."
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear Google")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = cookiePasteText.isNotBlank(),
                onClick = {
                    val text = cookiePasteText
                    scope.launch {
                        cookieMsg = withContext(Dispatchers.IO) {
                            runCatching {
                                val n = CookieImporter.importToWebView(text, popupUrl ?: url)
                                if (n > 0) {
                                    cookiePasteText = ""
                                    showCookieDialog = false
                                    "Imported $n cookies. Reload the page."
                                } else {
                                    "No valid cookies found."
                                }
                            }.getOrElse { "Cookie import failed: ${it.message}" }
                        }
                    }
                },
            ) { Text("Import paste") }
        },
        dismissButton = { TextButton(onClick = { showCookieDialog = false }) { Text("Cancel") } },
    )

    val activeHit = longPressLink ?: homeShortcutHit
    activeHit?.let { hit ->
        val dismissHit = {
            b.dismissLongPressLink()
            homeShortcutHit = null
        }
        val host = remember(hit.cleanUrl) {
            NetRequestBlocker.extractHost(hit.cleanUrl).ifBlank { hit.cleanUrl }
        }
        ModalBottomSheet(onDismissRequest = dismissHit) {
            Column(
                Modifier.navigationBarsPadding().padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                host.take(1).uppercase(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        if (hit.title.isNotBlank()) {
                            Text(
                                hit.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            hit.cleanUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                LinkMenuAction(Icons.Outlined.OpenInNew, "Open in new tab") {
                    dismissHit()
                    b.newTab(hit.url, select = true)
                }
                LinkMenuAction(Icons.Outlined.Tab, "Open in background tab") {
                    dismissHit()
                    b.newTab(hit.url, select = false)
                    cookieMsg = "Opened in background tab"
                }
                LinkMenuAction(Icons.Outlined.ContentCopy, "Copy link address") {
                    clipboard.setText(AnnotatedString(hit.url))
                    dismissHit()
                    cookieMsg = "Link copied"
                }
                if (hit.cleanUrl != hit.url) {
                    LinkMenuAction(Icons.Outlined.ContentCopy, "Copy clean link") {
                        clipboard.setText(AnnotatedString(hit.cleanUrl))
                        dismissHit()
                        cookieMsg = "Clean link copied"
                    }
                }
                val imgTarget = hit.imageUrl
                if (!imgTarget.isNullOrBlank()) {
                    LinkMenuAction(Icons.Outlined.Download, "Download image") {
                        dismissHit()
                        val entry = b.downloadUrl(imgTarget)
                        if (entry != null) cookieMsg = "Downloading ${entry.fileName}"
                    }
                }
                if (imgTarget == null || hit.url != imgTarget) {
                    val lowerPath = hit.url.substringBefore('?').lowercase()
                    val linkLabel = if (
                        lowerPath.endsWith(".mp4") || lowerPath.endsWith(".webm") ||
                        lowerPath.endsWith(".mov") || lowerPath.endsWith(".mkv")
                    ) "Download video" else "Download link"
                    LinkMenuAction(Icons.Outlined.Download, linkLabel) {
                        val dl = hit.url
                        dismissHit()
                        val entry = b.downloadUrl(dl)
                        if (entry != null) cookieMsg = "Downloading ${entry.fileName}"
                    }
                }
                LinkMenuAction(Icons.Outlined.Share, "Share link") {
                    val target = hit.cleanUrl
                    dismissHit()
                    shareUrl(target)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun LinkMenuAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowserHomeOverlay(
    searchEngine: String,
    history: List<RecentVisit>,
    onSelectEngine: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onLongPressUrl: (label: String, url: String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Spacer(Modifier.height(12.dp)) }
        item {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    searchEngine,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Surface(
                    onClick = onOpenSearch,
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) {
                    Row(
                        Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = "Search",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "Search $searchEngine or type URL",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HOME_SEARCH_ENGINES.forEach { eng ->
                        FilterChip(
                            selected = eng == searchEngine,
                            onClick = { onSelectEngine(eng) },
                            label = { Text(eng) },
                        )
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Shortcuts (long-press for new tab)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                QUICK_SITES.chunked(4).forEach { rowSites ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowSites.forEach { (label, siteUrl) ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .combinedClickable(
                                        onClick = { onOpenUrl(siteUrl) },
                                        onLongClick = { onLongPressUrl(label, siteUrl) },
                                    ),
                            ) {
                                Column(
                                    Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                label.take(1).uppercase(),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                    }
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (history.isNotEmpty()) {
            item {
                Text(
                    "Recent sites",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            itemsIndexed(history.take(8), key = { idx, visit -> "$idx:${visit.url}" }) { _, visit ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .combinedClickable(
                            onClick = { onOpenUrl(visit.url) },
                            onLongClick = { onLongPressUrl(visit.title, visit.url) },
                        )
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.History, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(visit.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(visit.url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/**
 * Wraps a WebView so pulling straight down when scrolled to the very top triggers a Chrome-style pull-to-refresh
 * without interfering with normal WebView vertical/horizontal scrolling or multi-touch pinch-to-zoom.
 */
private class PullRefreshWebContainer(
    context: Context,
    private var webView: WebView,
    private val onPullFraction: (Float) -> Unit,
    private val onRefresh: () -> Unit,
) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val triggerPx = (92f * context.resources.displayMetrics.density)
    private val maxPullPx = (132f * context.resources.displayMetrics.density)
    private var startX = 0f
    private var startY = 0f
    private var pulling = false
    private var crossedThreshold = false

    init {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        addView(webView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun setWebView(newWeb: WebView) {
        if (webView === newWeb) return
        removeAllViews()
        webView = newWeb
        addView(newWeb, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun atTop(): Boolean = webView.scrollY <= 0 && !webView.canScrollVertically(-1)

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.pointerCount > 1) {
            if (pulling) {
                pulling = false
                crossedThreshold = false
                onPullFraction(0f)
            }
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = ev.x
                startY = ev.y
                pulling = false
                crossedThreshold = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - startX
                val dy = ev.y - startY
                if (atTop() && dy > touchSlop && dy > abs(dx) * 1.6f) {
                    pulling = true
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pulling = false
                onPullFraction(0f)
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!pulling) return super.onTouchEvent(ev)
        if (ev.pointerCount > 1) {
            pulling = false
            crossedThreshold = false
            onPullFraction(0f)
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val pull = ((ev.y - startY) * 0.48f).coerceIn(0f, maxPullPx)
                val fraction = pull / triggerPx
                if (!crossedThreshold && fraction >= 1f) {
                    crossedThreshold = true
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                } else if (crossedThreshold && fraction < 1f) {
                    crossedThreshold = false
                }
                onPullFraction(fraction)
                return true
            }
            MotionEvent.ACTION_UP -> {
                val pull = ((ev.y - startY) * 0.48f).coerceIn(0f, maxPullPx)
                pulling = false
                crossedThreshold = false
                onPullFraction(0f)
                if (pull >= triggerPx) onRefresh()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pulling = false
                crossedThreshold = false
                onPullFraction(0f)
                return true
            }
        }
        return super.onTouchEvent(ev)
    }
}

@Composable
private fun BrowserDevToolsPanel(
    b: BrowserController,
    url: String,
    desktop: Boolean,
    onToggleDesktop: () -> Unit,
    onClearCache: () -> Unit,
    onClose: () -> Unit,
) {
    val logs by b.consoleLogs.collectAsState()
    val scope = rememberCoroutineScope()
    var devTab by remember { mutableIntStateOf(0) }
    var jsCmd by remember { mutableStateOf("") }
    var storageDump by remember { mutableStateOf("Tap Refresh to inspect cookies & localStorage") }
    var pageInfo by remember { mutableStateOf("Tap Refresh to inspect DOM, viewport & User-Agent") }

    fun refreshStorage() {
        scope.launch {
            val js = """
                var ls = []; try { for(var i=0;i<localStorage.length;i++){ var k=localStorage.key(i); ls.push(k+'='+String(localStorage.getItem(k)).slice(0,80)); } } catch(e){}
                return 'Cookies: ' + (document.cookie || '(none)') + '\n\nlocalStorage (' + ls.length + '):\n' + (ls.join('\n') || '(empty)');
            """.trimIndent()
            storageDump = b.runJs(js)
        }
    }

    fun refreshInfo() {
        scope.launch {
            val js = """
                return 'URL: ' + location.href +
                    '\nViewport: ' + window.innerWidth + 'x' + window.innerHeight +
                    '\nReadyState: ' + document.readyState +
                    '\nScripts: ' + document.scripts.length + ' · Links: ' + document.links.length + ' · Inputs: ' + document.querySelectorAll('input,textarea,select').length +
                    '\nUser-Agent: ' + navigator.userAgent;
            """.trimIndent()
            pageInfo = b.runJs(js)
        }
    }

    Surface(
        tonalElevation = 4.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().height(250.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("DevTools", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = devTab == 0, onClick = { devTab = 0 }, label = { Text("Console (${logs.size})") })
                Spacer(Modifier.width(4.dp))
                FilterChip(selected = devTab == 1, onClick = { devTab = 1; refreshStorage() }, label = { Text("Storage") })
                Spacer(Modifier.width(4.dp))
                FilterChip(selected = devTab == 2, onClick = { devTab = 2; refreshInfo() }, label = { Text("Info") })
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) { Icon(Icons.Filled.Close, "Close DevTools", Modifier.size(16.dp)) }
            }
            HorizontalDivider()
            when (devTab) {
                0 -> Column(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                        if (logs.isEmpty()) {
                            item {
                                Text("No console output yet. Errors and console.log() appear here.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(6.dp))
                            }
                        } else {
                            items(logs) { l ->
                                Text(
                                    "[${l.level}] ${l.message} (${l.source})",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = if (l.level == "ERRO") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            jsCmd,
                            { jsCmd = it },
                            placeholder = { Text("Run JS: return document.title") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                val code = jsCmd.trim()
                                if (code.isNotEmpty()) {
                                    jsCmd = ""
                                    scope.launch {
                                        val res = b.runJs(code)
                                        b.consoleLogs.value = (b.consoleLogs.value + BrowserController.ConsoleEntry("EVAL", "$code => $res", "console")).takeLast(120)
                                    }
                                }
                            }),
                            modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                        )
                        IconButton(onClick = { b.clearConsole() }) { Icon(Icons.Outlined.DeleteSweep, "Clear console", Modifier.size(18.dp)) }
                    }
                }
                1 -> SelectionContainer {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { refreshStorage() }) { Text("Refresh") }
                            TextButton(onClick = onClearCache) { Text("Clear cache") }
                        }
                        Text(storageDump, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
                else -> SelectionContainer {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { refreshInfo() }) { Text("Refresh") }
                            TextButton(onClick = onToggleDesktop) { Text(if (desktop) "Switch to Mobile UA" else "Switch to Desktop UA") }
                        }
                        Text(pageInfo, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowserDownloadsSheet(
    downloads: List<BrowserDownload>,
    search: String,
    onSearch: (String) -> Unit,
    category: DownloadCategory,
    onCategory: (DownloadCategory) -> Unit,
    onOpen: (BrowserDownload) -> Unit,
    onShare: (BrowserDownload) -> Unit,
    onRetry: (BrowserDownload) -> Unit,
    onCancel: (BrowserDownload) -> Unit,
    onRemove: (BrowserDownload, Boolean) -> Unit,
    onClearAll: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val fmt = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT) }
    val q = search.trim()
    val filtered = remember(downloads, q, category) {
        downloads.filter { item ->
            val catMatch = category == DownloadCategory.All || item.category() == category
            val qMatch = q.isEmpty() || item.fileName.contains(q, true) || item.url.contains(q, true)
            catMatch && qMatch
        }
    }
    val counts = remember(downloads) {
        DownloadCategory.entries.associateWith { c ->
            if (c == DownloadCategory.All) downloads.size else downloads.count { it.category() == c }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Downloads (${downloads.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Saved in Downloads/AgentMT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(enabled = downloads.isNotEmpty(), onClick = onClearAll) {
                    Text("Clear list", color = MaterialTheme.colorScheme.error)
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = onSearch,
                placeholder = { Text("Search downloads") },
                leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { onSearch("") }) {
                            Icon(Icons.Filled.Close, "Clear", Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DownloadCategory.entries.forEach { cat ->
                    val count = counts[cat] ?: 0
                    FilterChip(
                        selected = category == cat,
                        onClick = { onCategory(cat) },
                        label = {
                            Text(if (count > 0 && cat != DownloadCategory.All) "${cat.label} ($count)" else cat.label)
                        },
                    )
                }
            }

            if (filtered.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Outlined.Download,
                        null,
                        Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (downloads.isEmpty()) "No downloads yet" else "No matching downloads",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        "Files, images, and videos you download appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 430.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(filtered, key = { idx, item -> "$idx:${item.id}:${item.createdAt}" }) { _, item ->
                        BrowserDownloadRow(
                            item = item,
                            dateLabel = fmt.format(java.util.Date(item.createdAt)),
                            onOpen = { onOpen(item) },
                            onShare = { onShare(item) },
                            onRetry = { onRetry(item) },
                            onCancel = { onCancel(item) },
                            onRemove = { deleteFile -> onRemove(item, deleteFile) },
                            onCopyUrl = { onCopyUrl(item.url) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun BrowserDownloadRow(
    item: BrowserDownload,
    dateLabel: String,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onRemove: (Boolean) -> Unit,
    onCopyUrl: () -> Unit,
) {
    val ctx = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val cat = item.category()
    val ext = item.extension().uppercase().take(5)
    val isApk = ext == "APK"
    val isZip = ext in setOf("ZIP", "RAR", "7Z", "TAR", "GZ", "BZ2")
    val isAud = BrowserDownloads.isAudio(item.fileName, item.mimeType)

    val (icon, tint) = when {
        cat == DownloadCategory.Images -> Icons.Outlined.Image to MaterialTheme.colorScheme.primary
        cat == DownloadCategory.Videos -> Icons.Outlined.VideoFile to MaterialTheme.colorScheme.tertiary
        isAud -> Icons.Outlined.AudioFile to MaterialTheme.colorScheme.secondary
        isApk -> Icons.Outlined.Android to MaterialTheme.colorScheme.primary
        isZip -> Icons.Outlined.FolderZip to MaterialTheme.colorScheme.secondary
        cat == DownloadCategory.Documents -> Icons.Outlined.Description to MaterialTheme.colorScheme.primary
        else -> Icons.Outlined.InsertDriveFile to MaterialTheme.colorScheme.onSurfaceVariant
    }

    var thumb by remember(item.id, item.localUri, item.localPath, item.status) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(item.id, item.localUri, item.localPath, item.status) {
        if (cat == DownloadCategory.Images && item.isComplete) {
            thumb = withContext(Dispatchers.IO) {
                runCatching {
                    val (uri, _) = BrowserDownloads.resolveOpenUri(ctx, item) ?: return@runCatching null
                    val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }
                    val maxDim = maxOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
                    val sample = (maxDim / 128).coerceAtLeast(1)
                    val decOpts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                    ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, decOpts) }
                }.getOrNull()
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = item.isComplete || item.isFailed) {
                if (item.isComplete) onOpen() else onRetry()
            },
    ) {
        Column(Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(tint.copy(alpha = 0.13f)),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = thumb
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = item.fileName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(icon, null, Modifier.size(22.dp), tint = tint)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val sub = when {
                        item.isActive -> {
                            val dl = BrowserDownloads.formatBytes(item.downloadedBytes)
                            val tot = if (item.totalBytes > 0) " / ${BrowserDownloads.formatBytes(item.totalBytes)}" else ""
                            "Downloading${if (dl.isNotEmpty()) " · $dl$tot" else "…"}"
                        }
                        item.isFailed -> item.reason ?: "Failed · tap to retry"
                        else -> listOfNotNull(
                            BrowserDownloads.formatBytes(item.totalBytes).takeIf { it.isNotEmpty() },
                            ext.takeIf { it.isNotEmpty() },
                            dateLabel,
                        ).joinToString(" · ")
                    }
                    Text(
                        sub,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.isActive) {
                    IconButton(onClick = onCancel, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Filled.Close, "Cancel download", Modifier.size(18.dp))
                    }
                } else {
                    if (item.isFailed && item.url.startsWith("http")) {
                        IconButton(onClick = onRetry, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Outlined.Refresh, "Retry", Modifier.size(18.dp))
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Filled.MoreVert, "More", Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (item.isComplete) {
                                DropdownMenuItem(
                                    text = { Text("Open") },
                                    leadingIcon = { Icon(Icons.Outlined.OpenInNew, null) },
                                    onClick = { menuOpen = false; onOpen() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Share") },
                                    leadingIcon = { Icon(Icons.Outlined.Share, null) },
                                    onClick = { menuOpen = false; onShare() },
                                )
                            }
                            if (item.url.startsWith("http")) {
                                DropdownMenuItem(
                                    text = { Text("Download again") },
                                    leadingIcon = { Icon(Icons.Outlined.Refresh, null) },
                                    onClick = { menuOpen = false; onRetry() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Copy link") },
                                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                                    onClick = { menuOpen = false; onCopyUrl() },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Remove from list") },
                                leadingIcon = { Icon(Icons.Filled.Close, null) },
                                onClick = { menuOpen = false; onRemove(false) },
                            )
                            DropdownMenuItem(
                                text = { Text("Delete file", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menuOpen = false; onRemove(true) },
                            )
                        }
                    }
                }
            }
            if (item.isActive) {
                Spacer(Modifier.height(6.dp))
                if (item.totalBytes > 0L) {
                    val frac = (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator({ frac }, Modifier.fillMaxWidth().height(3.dp))
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp))
                }
            }
        }
    }
}
