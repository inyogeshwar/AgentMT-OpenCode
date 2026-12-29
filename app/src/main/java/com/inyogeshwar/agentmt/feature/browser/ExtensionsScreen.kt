package com.inyogeshwar.agentmt.feature.browser

import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.inyogeshwar.agentmt.agent.llm.Http
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.EmptyState
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

/** Fetches a userscript over HTTPS. */
suspend fun fetchUserScript(url: String): String = withContext(Dispatchers.IO) {
    require(url.startsWith("https://") || url.startsWith("http://")) { "Use an http(s) link to a .user.js file" }
    Http.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
        if (!r.isSuccessful) error("Download failed (HTTP ${r.code})")
        val body = r.body!!.string()
        require(body.length < 2_000_000) { "Script is too large" }
        body
    }
}

@Composable
fun ExtensionsScreen(c: AppContainer, onBack: () -> Unit, onBrowse: (String) -> Unit) {
    val store = c.browser.scripts
    val scripts by store.scripts.collectAsState()
    val extensions by c.extensions.extensions.collectAsState()
    val settings by c.settings.state.collectAsState()
    val dnrRulesCount by c.browser.adBlockRulesCount.collectAsState()
    val blockedCount by c.browser.blockedAdsCount.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var installUrl by remember { mutableStateOf<String?>(null) }
    var popupExt by remember { mutableStateOf<BrowserExtension?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            message = runCatching {
                val report = ctx.contentResolver.openInputStream(uri)?.use { stream ->
                    ChromeExtInstaller.installFromStream(stream, origin = uri.lastPathSegment ?: "file", store = store)
                } ?: error("Could not read file")
                report.note.ifBlank { "Installed ${report.extensionName} (${report.installedScripts.size} script(s))" }
            }.getOrElse { it.message ?: "Couldn't install" }
        }
    }

    val standaloneScripts = remember(scripts, extensions) {
        scripts.filter { s ->
            val orig = store.originOf(s.id)
            extensions.none { ext -> extensionOwnsScript(ext, orig) }
        }
    }

    AppScaffold("Browser extensions", onBack, floating = {
        ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Outlined.Extension, null) }, text = { Text("Add extension") })
    }) { pad ->
        LazyColumn(contentPadding = pad) {
            item {
                Card(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Ad & tracker blocker", style = MaterialTheme.typography.titleSmall)
                            Text(
                                buildString {
                                    append(if (settings.browserAdBlock) "Built-in protection ON" else "Built-in protection OFF")
                                    if (dnrRulesCount > 0) append(" · $dnrRulesCount MV3 extension rules active")
                                    if (blockedCount > 0) append(" · $blockedCount blocked on tab")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.browserAdBlock,
                            onCheckedChange = { v -> c.settings.update { it.copy(browserAdBlock = v) } },
                        )
                    }
                }
                Text(
                    "Install Chrome Web Store extensions (.crx / .zip / Web Store URL — including MV3 ad blockers like uBlock Origin Lite and popup tools), or Tampermonkey .user.js scripts from Greasy Fork.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AssistChip(onClick = { onBrowse("https://chromewebstore.google.com") }, label = { Text("Chrome Web Store") })
                    AssistChip(onClick = { onBrowse("https://greasyfork.org") }, label = { Text("Greasy Fork") })
                    AssistChip(onClick = { pickFile.launch(arrayOf("*/*")) }, label = { Text("Import") })
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(20.dp, 8.dp)) }
            }
            if (extensions.isEmpty() && standaloneScripts.isEmpty()) {
                item { EmptyState(Icons.Outlined.Extension, "No extensions yet", "Install from Chrome Web Store, Greasy Fork, or a .crx / .zip / .user.js file.", Modifier.height(320.dp)) }
            }
            if (extensions.isNotEmpty()) {
                item { SectionLabel("Chrome & agent extensions (${extensions.size})") }
                items(extensions, key = { "ext:" + it.id }) { e ->
                    var showTools by remember(e.id) { mutableStateOf(false) }
                    val lastErr = remember(e.id, e.enabled) { c.extensionRuntime.lastErrorOf(e.id) }
                    val ownedScripts = remember(scripts, e.id, e.origin) {
                        scripts.filter { s -> extensionOwnsScript(e, store.originOf(s.id)) }
                    }
                    val scriptCount = maxOf(e.contentScripts, ownedScripts.size)
                    Card(Modifier.padding(bottom = 8.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(e.name + if (e.version.isNotBlank()) "  v${e.version}" else "", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        buildString {
                                            val tags = buildList {
                                                if (e.dnrRulesCount > 0) add("${e.dnrRulesCount} block rules")
                                                if (e.defaultPopup.isNotBlank()) add("popup UI")
                                                if (e.tools.isNotEmpty()) add("${e.tools.size} agent tool(s)")
                                                if (e.hasBackground) add("worker")
                                                if (scriptCount > 0) add("$scriptCount script(s)")
                                            }
                                            append(if (tags.isEmpty()) "extension" else tags.joinToString(" · "))
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (e.defaultPopup.isNotBlank()) {
                                    TextButton(onClick = { popupExt = e }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                        Text("Open UI")
                                    }
                                }
                                Switch(e.enabled, { on ->
                                    c.extensions.setEnabled(e.id, on)
                                    ownedScripts.forEach { s -> store.setEnabled(s.id, on) }
                                })
                                IconButton(onClick = {
                                    c.extensions.delete(e.id)
                                    ownedScripts.forEach { s -> store.delete(s.id) }
                                }) { Icon(Icons.Outlined.Delete, "Remove", tint = MaterialTheme.colorScheme.error) }
                            }
                            if (!lastErr.isNullOrBlank()) {
                                Text("Worker error: $lastErr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                            if (e.tools.isNotEmpty() || e.permissions.isNotEmpty() || ownedScripts.isNotEmpty()) {
                                TextButton(
                                    onClick = { showTools = !showTools },
                                    contentPadding = PaddingValues(0.dp),
                                ) {
                                    Text(if (showTools) "Hide details" else "Show details", style = MaterialTheme.typography.labelSmall)
                                }
                                if (showTools) {
                                    Text(
                                        buildString {
                                            if (e.tools.isNotEmpty()) append("Agent tools: " + e.tools.joinToString { it.name })
                                            if (ownedScripts.isNotEmpty()) {
                                                val sites = ownedScripts.flatMap { it.matches + it.includes }.distinct().take(5)
                                                if (isNotEmpty()) append("\n")
                                                append("Scripts match: " + sites.joinToString().ifBlank { "<all_urls>" })
                                            }
                                            if (e.permissions.isNotEmpty()) {
                                                if (isNotEmpty()) append("\n")
                                                append("Permissions: " + e.permissions.joinToString())
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (standaloneScripts.isNotEmpty()) {
                item { SectionLabel("Userscripts (${standaloneScripts.size})") }
                items(standaloneScripts, key = { it.id }) { s ->
                    Card(Modifier.padding(bottom = 8.dp)) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.name + if (s.version.isNotBlank()) "  v${s.version}" else "", style = MaterialTheme.typography.titleSmall)
                                if (s.description.isNotBlank()) Text(s.description, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                Text(
                                    "Runs on: " + (s.matches + s.includes).take(3).joinToString().ifEmpty { "no sites" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            Switch(s.enabled, { store.setEnabled(s.id, it) })
                            IconButton(onClick = { store.delete(s.id) }) { Icon(Icons.Outlined.Delete, "Remove", tint = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(96.dp)) }
        }
    }

    if (adding) {
        var link by remember { mutableStateOf("") }
        var code by remember { mutableStateOf("") }
        var tab by remember { mutableIntStateOf(0) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Add extension") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TabRow(tab) {
                        Tab(tab == 0, { tab = 0 }, text = { Text("Web Store / URL") })
                        Tab(tab == 1, { tab = 1 }, text = { Text("Paste code") })
                    }
                    if (tab == 0) {
                        OutlinedTextField(
                            link,
                            { link = it },
                            label = { Text("Chrome Web Store URL, ID, or .user.js link") },
                            placeholder = { Text("https://chromewebstore.google.com/detail/...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        OutlinedTextField(
                            code,
                            { code = it },
                            label = { Text("// ==UserScript== …") },
                            minLines = 6,
                            maxLines = 12,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        adding = false
                        if (tab == 0) installUrl = link.trim()
                        else message = runCatching { "Installed " + store.install(code, "pasted").name }.getOrElse { it.message ?: "Couldn't install" }
                    },
                    enabled = if (tab == 0) link.isNotBlank() else code.isNotBlank(),
                ) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
    installUrl?.let { InstallScriptDialog(c, it, onDone = { r -> installUrl = null; if (r != null) message = r }) }
    popupExt?.let { ext -> ExtensionPopupDialog(c = c, ext = ext, onDismiss = { popupExt = null }) }
}

private fun extensionOwnsScript(e: BrowserExtension, origin: String): Boolean {
    if (origin.isBlank()) return false
    if (e.id.startsWith("plugin:") && origin.startsWith("${e.id}:")) return true
    if (e.origin.isNotBlank() && origin == e.origin) return true
    if (e.id.startsWith("cws:") && origin == e.id) return true
    return false
}

/** Hosts a Chrome extension's popup.html / options.html inside an interactive in-app dialog with the chrome.* bridge. */
@Composable
fun ExtensionPopupDialog(c: AppContainer, ext: BrowserExtension, onDismiss: () -> Unit) {
    val popWeb = remember(ext.id) { c.extensionRuntime.createPopupWebView(ext) }
    DisposableEffect(ext.id) {
        onDispose {
            runCatching {
                (popWeb.parent as? ViewGroup)?.removeView(popWeb)
                popWeb.stopLoading()
                popWeb.destroy()
            }
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.75f)
                .imePadding(),
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Extension, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(ext.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Close, "Close popup", Modifier.size(18.dp))
                    }
                }
                HorizontalDivider()
                AndroidView(
                    factory = { _ ->
                        popWeb.also { w ->
                            (w.parent as? ViewGroup)?.removeView(w)
                            w.layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            w.onResume()
                            w.resumeTimers()
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }
}

/** Downloads a Chrome Web Store extension (.crx) or userscript (.user.js), previews it, and installs on confirmation. */
@Composable
fun InstallScriptDialog(c: AppContainer, url: String, onDone: (String?) -> Unit) {
    val isCws = remember(url) { ChromeExtInstaller.extractExtensionId(url) != null }
    var code by remember { mutableStateOf<String?>(null) }
    var cwsReport by remember { mutableStateOf<ChromeExtInstallReport?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(url) {
        if (isCws) {
            runCatching { ChromeExtInstaller.installFromWebStore(url, c.browser.scripts) }
                .onSuccess { cwsReport = it }
                .onFailure { error = it.message ?: "Download failed" }
        } else {
            runCatching { fetchUserScript(url) }
                .onSuccess { code = it }
                .onFailure { error = it.message ?: "Download failed" }
        }
    }

    val meta = code?.let { UserScriptMeta.parse(it) }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text(cwsReport?.extensionName ?: meta?.name ?: "Install extension") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    error != null -> Text(error!!, color = MaterialTheme.colorScheme.error)
                    isCws && cwsReport == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Downloading & unpacking Chrome extension…")
                    }
                    isCws && cwsReport != null -> {
                        Text(cwsReport!!.note.ifBlank { "Installed ${cwsReport!!.extensionName}." }, style = MaterialTheme.typography.bodyMedium)
                        val sites = cwsReport!!.installedScripts.flatMap { it.matches }.distinct().take(5)
                        if (sites.isNotEmpty()) {
                            Text("Runs on: ${sites.joinToString()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    code == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Downloading…")
                    }
                    meta == null -> Text("That file isn't a userscript or Chrome extension.", color = MaterialTheme.colorScheme.error)
                    else -> {
                        if (meta.description.isNotBlank()) Text(meta.description, style = MaterialTheme.typography.bodyMedium)
                        Text("Runs on: " + (meta.matches + meta.includes).take(6).joinToString().ifEmpty { "no sites" }, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Only install scripts you trust: they can read and change the pages they run on, including sites you're signed in to.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (isCws) {
                TextButton(
                    enabled = cwsReport != null || error != null,
                    onClick = { onDone(cwsReport?.let { "Installed ${it.extensionName} (${it.installedScripts.size} script(s))" }) },
                ) { Text("Done") }
            } else {
                TextButton(
                    enabled = meta != null,
                    onClick = { onDone(runCatching { "Installed " + c.browser.scripts.install(code!!, url).name }.getOrElse { it.message }) },
                ) { Text("Install") }
            }
        },
        dismissButton = { if (!isCws || cwsReport == null) TextButton(onClick = { onDone(null) }) { Text("Cancel") } },
    )
}
