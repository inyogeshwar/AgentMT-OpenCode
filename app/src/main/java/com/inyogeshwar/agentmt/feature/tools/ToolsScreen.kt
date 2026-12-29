package com.inyogeshwar.agentmt.feature.tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.agent.Decision
import com.inyogeshwar.agentmt.agent.PermissionEngine
import com.inyogeshwar.agentmt.agent.plugins.MarketplaceItem
import com.inyogeshwar.agentmt.agent.plugins.PluginSummary
import com.inyogeshwar.agentmt.agent.tools.Tool
import com.inyogeshwar.agentmt.data.prefs.ApprovalMode
import com.inyogeshwar.agentmt.agent.skills.RepoRef
import com.inyogeshwar.agentmt.agent.skills.SkillStore
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.core.ui.EmptyState
import com.inyogeshwar.agentmt.core.ui.ListRow
import com.inyogeshwar.agentmt.core.ui.Pill
import com.inyogeshwar.agentmt.data.db.PluginEntity
import com.inyogeshwar.agentmt.feature.chat.toolIcon
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private data class SavedPluginRepo(
    val display: String,
    val title: String,
    val items: List<MarketplaceItem>,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("display", display)
        .put("title", title)
        .put("items", JSONArray().apply { items.forEach { put(it.toJson()) } })

    companion object {
        fun loadAll(raw: String): List<SavedPluginRepo> = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val d = o.optString("display").trim()
                if (d.isBlank()) return@mapNotNull null
                val itemsArr = o.optJSONArray("items") ?: JSONArray()
                val items = (0 until itemsArr.length()).mapNotNull { j ->
                    itemsArr.optJSONObject(j)?.let { MarketplaceItem.fromJson(it) }
                }
                SavedPluginRepo(d, o.optString("title").ifBlank { d }, items)
            }
        }.getOrDefault(emptyList())

        fun encodeAll(list: List<SavedPluginRepo>): String =
            JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ToolsScreen(
    c: AppContainer,
    onBack: (() -> Unit)?,
    onMcp: (String?) -> Unit,
    onSkill: (String?) -> Unit,
    onOpenDrawer: (() -> Unit)? = null,
    onTab: ((com.inyogeshwar.agentmt.feature.chat.NavTab) -> Unit)? = null,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var pluginSubTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Installed, 1 = Repositories
    val servers by remember { c.db.mcp().observeAll() }.collectAsState(initial = emptyList())
    val plugins by remember { c.db.plugins().observeAll() }.collectAsState(initial = emptyList())
    val projects by remember { c.db.projects().observeAll() }.collectAsState(initial = emptyList())
    val settings by c.settings.state.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    val skills = remember(tab, refresh, plugins) { c.skills.all() }
    val extra = LocalExtra.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var installSkills by remember { mutableStateOf(false) }
    var installPlugin by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf<PluginEntity?>(null) }
    var removing by remember { mutableStateOf<PluginEntity?>(null) }
    var updateTarget by remember { mutableStateOf<PluginEntity?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var repoInput by remember { mutableStateOf("") }
    var repoBusy by remember { mutableStateOf(false) }
    var installingKey by remember { mutableStateOf<String?>(null) }
    var collapsedCats by rememberSaveable { mutableStateOf("") }
    val builtin = remember(tab, refresh, settings, c.engine.extraTools) {
        (c.engine.builtinTools + c.engine.extraTools).distinctBy { it.name }.sortedBy { it.name }
    }

    val savedRepos = remember(settings.pluginRepos) { SavedPluginRepo.loadAll(settings.pluginRepos) }

    val importMd = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            val text = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            val base = (uri.lastPathSegment ?: "skill").substringAfterLast('/').substringBeforeLast('.')
            val parsed = SkillStore.parse(text, base, "Yours", "")!!
            c.skills.save(parsed.name, SkillStore.ensureFrontMatter(text, parsed.name, parsed.description))
            message = "Imported skill ${parsed.name}"; refresh++
        }.onFailure { message = it.message ?: "Couldn't import" }
    }

    val pickPluginZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val replacing = updateTarget
        updateTarget = null
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { c.plugins.installFromZip(uri, replacePlugin = replacing) }
                .onSuccess { p ->
                    c.refreshPluginDirs()
                    message = if (replacing != null) "Updated ${p.name} (v${p.version})" else "Installed ${p.name}"
                    if (replacing == null) reviewing = p
                }
                .onFailure { message = "ZIP install failed: ${it.message ?: "invalid archive"}" }
        }
    }

    fun addOrRefreshRepo(raw: String) {
        val ref = RepoRef.parse(raw) ?: run {
            message = "Enter owner/repo or a valid GitHub URL"
            return
        }
        repoBusy = true
        scope.launch {
            runCatching {
                val items = c.plugins.marketplace(ref) ?: emptyList()
                val baseRef = ref.catalogBase()
                if (items.isEmpty()) error("No plugins catalog (marketplace.json / plugins.json) found in ${baseRef.display}")
                val repoEntry = SavedPluginRepo(baseRef.display, baseRef.repo, items)
                val updated = savedRepos.filterNot {
                    it.display.equals(baseRef.display, true) || it.display.equals(ref.display, true)
                } + repoEntry
                c.settings.update { it.copy(pluginRepos = SavedPluginRepo.encodeAll(updated)) }
                repoInput = ""
                "Loaded ${items.size} plugin(s) from ${baseRef.display}"
            }.onSuccess { message = it }.onFailure { message = "Repo error: ${it.message}" }
            repoBusy = false
        }
    }

    val bottomBarSpace = if (onTab != null) 76.dp else 0.dp
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    AppScaffold("Tools & extensions", onBack, actions = {
        if (onBack == null && onOpenDrawer != null) {
            IconButton(onClick = onOpenDrawer) { Icon(Icons.Filled.Menu, "Menu") }
        }
    }, floating = {
        when (tab) {
            1 -> ExtendedFloatingActionButton(onClick = { onMcp(null) }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add MCP") },
                modifier = Modifier.padding(bottom = bottomBarSpace))
            2 -> ExtendedFloatingActionButton(onClick = { onSkill(null) }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New skill") },
                modifier = Modifier.padding(bottom = bottomBarSpace))
            3 -> if (pluginSubTab == 0) ExtendedFloatingActionButton(onClick = { installPlugin = true }, icon = { Icon(Icons.Outlined.CloudDownload, null) }, text = { Text("Install plugin") },
                modifier = Modifier.padding(bottom = bottomBarSpace))
        }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            ScrollableTabRow(tab, containerColor = MaterialTheme.colorScheme.background, edgePadding = 12.dp) {
                listOf("Built-in", "MCP", "Skills", "Plugins").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
            }
            message?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            when (tab) {
                0 -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp + bottomBarSpace)) {
                    fun collapsed(k: String) = collapsedCats.split('|').contains(k)
                    fun toggle(k: String) {
                        val s = collapsedCats.split('|').filter { it.isNotEmpty() }.toMutableSet()
                        if (!s.add(k)) s.remove(k)
                        collapsedCats = s.joinToString("|")
                    }
                    val grouped = builtin.groupBy { toolCategoryKey(it.name) }
                    TOOL_GROUPS.forEach { group ->
                        val list = grouped[group.key].orEmpty()
                        if (list.isNotEmpty()) {
                            item(key = "cat-${group.key}") {
                                ToolCategoryHeader(group.title, group.subtitle, list.size, collapsed(group.key)) { toggle(group.key) }
                            }
                            if (!collapsed(group.key)) {
                                items(list, key = { it.name }) { t -> ToolCompactRow(t, settings.approvalMode) }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
                1 -> LazyColumn(
                    contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp + bottomBarSpace),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "mcp-presets-hdr") {
                        Text(
                            "Quick presets",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
                        )
                    }
                    val presets = listOf(
                        Triple("Custom server", "HTTP, SSE or stdio", androidx.compose.ui.graphics.Color(0xFF8B7CFF)),
                        Triple("Filesystem", "Project files & edits", androidx.compose.ui.graphics.Color(0xFF2DD4BF)),
                        Triple("GitHub", "Repos, PRs & issues", androidx.compose.ui.graphics.Color(0xFF60A5FA)),
                        Triple("Web Fetch", "Read live web pages", androidx.compose.ui.graphics.Color(0xFFFBBF24)),
                    )
                    items(presets.chunked(2), key = { it.first().first }) { pair ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            pair.forEach { (title, sub, tint) ->
                                Surface(
                                    onClick = { onMcp(null) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = androidx.compose.foundation.BorderStroke(
                                        0.7.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            Modifier.size(32.dp).clip(RoundedCornerShape(9.dp))
                                                .background(tint.copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Outlined.Extension, null, Modifier.size(16.dp), tint = tint)
                                        }
                                        Spacer(Modifier.width(9.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item(key = "mcp-configured-hdr") {
                        Text(
                            "Configured servers (${servers.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 2.dp),
                        )
                    }
                    if (servers.isEmpty()) {
                        item(key = "mcp-empty") {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = androidx.compose.foundation.BorderStroke(
                                    0.7.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                ),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            ) {
                                Column(
                                    Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Outlined.Extension, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text("No MCP servers yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Tap a preset above or + to connect remote HTTP or local stdio servers.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    )
                                }
                            }
                        }
                    } else {
                        items(servers, key = { it.id }) { s ->
                            val n = s.toolsCache.lines().count { it.isNotBlank() }
                            val scopeName = s.projectId?.let { pid -> projects.firstOrNull { it.id == pid }?.name ?: "one project" } ?: "all projects"
                            ListRow(s.name, listOfNotNull(scopeName, if (n > 0) "$n tools" else null, if (s.pluginId != null) "from plugin" else null).joinToString(" · "),
                                Icons.Outlined.Extension, iconTint = MaterialTheme.colorScheme.primary,
                                trailing = {
                                    when {
                                        !s.enabled -> Pill("Off", extra.subtle)
                                        s.lastStatus == "ok" -> Pill("Connected", extra.success)
                                        s.lastStatus != null -> Pill("Error", extra.danger)
                                        else -> Pill("New", extra.subtle)
                                    }
                                }, onClick = { onMcp(s.id) })
                        }
                    }
                }
                2 -> LazyColumn {
                    item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { installSkills = true }, modifier = Modifier.weight(1f)) { Icon(Icons.Outlined.CloudDownload, null); Spacer(Modifier.padding(3.dp)); Text("Install") }
                            OutlinedButton(onClick = { importMd.launch(arrayOf("text/markdown", "text/plain", "text/*", "application/octet-stream")) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.AutoMirrored.Outlined.NoteAdd, null); Spacer(Modifier.padding(3.dp)); Text("Import .md")
                            }
                        }
                    }
                    items(skills, key = { it.name }) { s ->
                        val on = s.name !in settings.disabledSkills
                        ListRow(s.name, "${s.source} · ${s.description}", Icons.Outlined.AutoStories, trailing = {
                            Switch(on, { v -> c.settings.update { st -> st.copy(disabledSkills = if (v) st.disabledSkills - s.name else st.disabledSkills + s.name) } })
                        }, onClick = { onSkill(s.name) })
                    }
                    item { Text("Skills use SKILL.md markdown. The agent sees enabled skills' names and descriptions and loads the full instructions when needed.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp)) }
                    item { Spacer(Modifier.height(96.dp + bottomBarSpace)) }
                }
                3 -> LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 104.dp + bottomBarSpace),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            SegmentedButton(pluginSubTab == 0, { pluginSubTab = 0 }, SegmentedButtonDefaults.itemShape(0, 2)) {
                                Text("Installed (${plugins.size})")
                            }
                            SegmentedButton(pluginSubTab == 1, { pluginSubTab = 1 }, SegmentedButtonDefaults.itemShape(1, 2)) {
                                Text("Repositories (${savedRepos.size})")
                            }
                        }
                    }
                    if (pluginSubTab == 0) {
                        item {
                            androidx.compose.foundation.layout.FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(onClick = { updateTarget = null; pickPluginZip.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }) {
                                    Icon(Icons.Outlined.FolderZip, null, Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Install ZIP")
                                }
                                OutlinedButton(onClick = { installPlugin = true }) {
                                    Icon(Icons.Outlined.CloudDownload, null, Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("GitHub / JSON")
                                }
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        plugins.forEach { c.plugins.reload(it) }
                                        c.refreshPluginDirs()
                                        refresh++
                                        message = "Reloaded ${plugins.size} plugin(s)."
                                    }
                                }) {
                                    Icon(Icons.Outlined.Refresh, null, Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Refresh")
                                }
                            }
                        }
                        if (plugins.isEmpty()) {
                            item {
                                EmptyState(
                                    Icons.Outlined.Inventory2,
                                    "No plugins installed",
                                    "Install from a ZIP, GitHub repo or JSON URL to add MCP tools, skills and browser scripts.",
                                    Modifier.height(260.dp),
                                )
                            }
                        } else {
                            items(plugins, key = { it.id }) { p ->
                                val sum = PluginSummary.parse(p.summaryJson)
                                val toolCount = maxOf(sum.toolsCount, sum.mcp.size)
                                Card {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(Icons.Outlined.Extension, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    "v${p.version} · " + listOfNotNull(
                                                        "$toolCount MCP".takeIf { toolCount > 0 },
                                                        "${sum.skills.size} skill(s)".takeIf { sum.skills.isNotEmpty() },
                                                        "${sum.commands.size} cmd(s)".takeIf { sum.commands.isNotEmpty() },
                                                        "${sum.browserScripts} script(s)".takeIf { sum.browserScripts > 0 },
                                                    ).joinToString(" · ").ifBlank { "plugin" },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Switch(p.enabled, { v ->
                                                if (v) reviewing = p else scope.launch { c.plugins.setEnabled(p, false); c.refreshPluginDirs() }
                                            })
                                        }
                                        if (p.description.isNotBlank()) {
                                            Text(p.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                        Row(
                                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (p.source.startsWith("github:") || p.source.startsWith("repo:")) {
                                                TextButton(onClick = {
                                                    scope.launch {
                                                        message = "Updating ${p.name}…"
                                                        runCatching { c.plugins.update(p) }
                                                            .onSuccess { n -> c.refreshPluginDirs(); message = "Updated ${n.name} v${n.version}" }
                                                            .onFailure { message = "Update failed: ${it.message}" }
                                                    }
                                                }) { Text("Update") }
                                            }
                                            TextButton(onClick = {
                                                updateTarget = p
                                                pickPluginZip.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                            }) { Text("Update ZIP") }
                                            TextButton(onClick = {
                                                scope.launch {
                                                    c.plugins.reload(p)
                                                    c.refreshPluginDirs()
                                                    message = "Reloaded ${p.name}"
                                                }
                                            }) { Text("Reload") }
                                            TextButton(onClick = { removing = p }) {
                                                Text("Remove", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = repoInput,
                                    onValueChange = { repoInput = it },
                                    label = { Text("GitHub repository") },
                                    placeholder = { Text("owner/repo or https://github.com/...") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Button(
                                    enabled = repoInput.isNotBlank() && !repoBusy,
                                    onClick = { addOrRefreshRepo(repoInput) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (repoBusy) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text("Add repository")
                                }
                            }
                        }
                        if (savedRepos.isEmpty()) {
                            item {
                                EmptyState(
                                    Icons.Outlined.Inventory2,
                                    "No plugin repositories yet",
                                    "Add a GitHub repository that provides a plugins index (marketplace.json or plugins.json) to install and update plugins in one tap.",
                                    Modifier.height(220.dp),
                                )
                            }
                        } else {
                            items(savedRepos, key = { it.display }) { repo ->
                                val repoRef = RepoRef.parse(repo.display)?.catalogBase()
                                Card {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(repo.title, style = MaterialTheme.typography.titleMedium)
                                                Text(repoRef?.display ?: repo.display, fontFamily = Mono, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            IconButton(onClick = { addOrRefreshRepo(repo.display) }) {
                                                Icon(Icons.Outlined.Refresh, "Refresh repository")
                                            }
                                            IconButton(onClick = {
                                                val next = savedRepos.filterNot { it.display == repo.display }
                                                c.settings.update { it.copy(pluginRepos = SavedPluginRepo.encodeAll(next)) }
                                            }) {
                                                Icon(Icons.Outlined.Delete, "Remove repository", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                        repo.items.forEach { item ->
                                            val installed = plugins.firstOrNull { it.id == item.id || it.name.equals(item.name, true) }
                                            val busyKey = "${repo.display}:${item.name}"
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    item.name + if (item.version.isNotBlank()) " · v${item.version}" else "",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                if (item.description.isNotBlank()) {
                                                    Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                                }
                                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        if (installed != null) "Installed · v${installed.version}" else "Available",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (installed != null) extra.success else extra.subtle,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    if (installed != null) {
                                                        TextButton(onClick = { reviewing = installed }) { Text("View") }
                                                    }
                                                    TextButton(
                                                        enabled = installingKey == null && repoRef != null,
                                                        onClick = {
                                                            if (repoRef == null) return@TextButton
                                                            installingKey = busyKey
                                                            scope.launch {
                                                                runCatching { c.plugins.installMarketplaceItem(repoRef, item) }
                                                                    .onSuccess { p ->
                                                                        c.refreshPluginDirs()
                                                                        message = "Installed ${p.name} (v${p.version})"
                                                                        reviewing = p
                                                                    }
                                                                    .onFailure { message = "Install failed: ${it.message}" }
                                                                installingKey = null
                                                            }
                                                        },
                                                    ) {
                                                        if (installingKey == busyKey) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                                        else Text(if (installed != null) "Reinstall" else "Install")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
    }
    if (onTab != null) {
        com.inyogeshwar.agentmt.feature.chat.FloatingNavBar(
            selected = com.inyogeshwar.agentmt.feature.chat.NavTab.Tools,
            onSelect = onTab,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    }
    if (installSkills) InstallSkillsDialog(c, projects, hasInstalled = skills.isNotEmpty(), onDone = { message = it; refresh++ }) { installSkills = false }
    if (installPlugin) InstallPluginDialog(c, hasInstalled = plugins.isNotEmpty(), onDone = { reviewing = it }) { installPlugin = false }
    reviewing?.let { p ->
        PluginReviewDialog(p, onEnable = { scope.launch { c.plugins.setEnabled(p, true); c.refreshPluginDirs(); message = "${p.name} enabled" }; reviewing = null },
            onDisable = { scope.launch { c.plugins.setEnabled(p, false); c.refreshPluginDirs() }; reviewing = null },
            onUninstall = { reviewing = null; removing = p }, onDismiss = { reviewing = null },
            onUpdate = if (p.source.startsWith("github:") || p.source.startsWith("repo:")) ({
                reviewing = null
                message = "Updating ${p.name}…"
                scope.launch {
                    runCatching { c.plugins.update(p) }
                        .onSuccess { n -> c.refreshPluginDirs(); message = if (n.version == p.version) "${p.name} is up to date (v${n.version})" else "${p.name} updated: v${p.version} → v${n.version}" }
                        .onFailure { message = "Update failed: ${it.message ?: "unknown error"}. The installed version is unchanged." }
                }
            }) else null)
    }
    removing?.let { p ->
        ConfirmDialog("Uninstall ${p.name}?", "Its skills, commands, scripts and MCP servers will be removed.", "Uninstall", true,
            onConfirm = { scope.launch { c.plugins.uninstall(p); c.refreshPluginDirs() } }, onDismiss = { removing = null })
    }
}

private data class ToolGroup(val key: String, val title: String, val subtitle: String)

private val TOOL_GROUPS = listOf(
    ToolGroup("files", "Files & editing", "Read, search, write and patch project files"),
    ToolGroup("runtime", "Terminal & runtime", "Shell, Linux setup, packages and background jobs"),
    ToolGroup("web", "Web & browser", "Search, fetch pages, browser automation and extensions"),
    ToolGroup("agent", "Agent & task", "Checklist, questions, skills, subagents and images"),
    ToolGroup("remote", "Cloud & remote", "VPS, Instabox builds, REA / Craft and PC files"),
    ToolGroup("other", "Other tools", "Extension and connector tools"),
)

private fun toolCategoryKey(name: String): String = when (name) {
    "list_dir", "read_file", "glob", "grep", "write_file", "edit_file", "patch", "diagnostics" -> "files"
    "run_command", "setup_linux", "background_process", "installed_tools", "install_tool" -> "runtime"
    "web_search", "web_fetch", "browser_read", "browser", "install_browser_extension" -> "web"
    "update_todos", "ask_user", "load_skill", "spawn_subagent", "generate_image", "github_auth" -> "agent"
    "vps", "instabox_exec", "instabox_fetch", "instabox_send", "rea_exec", "rea_info", "craft_exec", "craft_info",
    "pc_read_file", "pc_write_file", "pc_list_dir" -> "remote"
    else -> "other"
}

@Composable
private fun ToolCategoryHeader(title: String, subtitle: String, count: Int, collapsed: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp).clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(6.dp))
                Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)).padding(horizontal = 7.dp, vertical = 1.dp))
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(if (collapsed) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp, if (collapsed) "Expand" else "Collapse",
            Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ToolCompactRow(t: Tool, approvalMode: ApprovalMode) {
    val extra = LocalExtra.current
    val decision = PermissionEngine.decide(t.name, t.kind, "*", approvalMode, emptyList()).first
    val line = t.description.lineSequence().firstOrNull().orEmpty().trim().trimEnd('.')
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(toolIcon(t.name), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Pill(if (decision == Decision.Allow) "Auto" else "Asks", if (decision == Decision.Allow) extra.success else extra.warning)
    }
}
