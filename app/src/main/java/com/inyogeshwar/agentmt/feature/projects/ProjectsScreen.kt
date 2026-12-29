package com.inyogeshwar.agentmt.feature.projects

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.BuildConfig
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.treeUriToPath
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.core.ui.relativeTime
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import com.inyogeshwar.agentmt.feature.chat.FloatingNavBar
import com.inyogeshwar.agentmt.feature.chat.NavTab
import kotlinx.coroutines.launch
import java.io.File

private const val PIN_PREF_KEY = "pinned_project_ids"

private fun loadPinned(ctx: Context): Set<String> =
    ctx.getSharedPreferences("ui_state", Context.MODE_PRIVATE)
        .getStringSet(PIN_PREF_KEY, emptySet())
        .orEmpty()
        .toSet()

private fun savePinned(ctx: Context, ids: Set<String>) {
    ctx.getSharedPreferences("ui_state", Context.MODE_PRIVATE)
        .edit()
        .putStringSet(PIN_PREF_KEY, ids)
        .apply()
}

/**
 * Clean Claude-style Projects hub: Pinned card, All projects list, and "+ New project" modal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
    c: AppContainer,
    onOpenDrawer: () -> Unit,
    onOpenProject: (ProjectEntity) -> Unit,
    onOpenFiles: (String) -> Unit,
    onTab: ((NavTab) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val projects by remember { c.db.projects().observeAll() }.collectAsState(initial = emptyList())
    var pinnedIds by remember { mutableStateOf(loadPinned(ctx)) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showCreate by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ProjectEntity?>(null) }
    var removing by remember { mutableStateOf<ProjectEntity?>(null) }
    var cloneUrl by remember { mutableStateOf<String?>(null) }
    var cloneStatus by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val path = treeUriToPath(uri)
        if (path == null || !File(path).isDirectory) {
            error = "Pick a folder from internal storage."
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val p = c.openProject(path)
            showCreate = false
            onOpenProject(p)
        }
    }

    val filtered = projects.filter {
        query.isBlank() || it.name.contains(query.trim(), ignoreCase = true)
    }
    val pinned = filtered.filter { it.id in pinnedIds }.sortedByDescending { it.lastOpenedAt }
    val unpinned = filtered.filterNot { it.id in pinnedIds }.sortedByDescending { it.lastOpenedAt }

    fun togglePin(id: String) {
        val next = if (id in pinnedIds) pinnedIds - id else pinnedIds + id
        pinnedIds = next
        savePinned(ctx, next)
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            // Top bar
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = onOpenDrawer,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                ) {
                    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Menu, "Menu", Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                Surface(
                    onClick = { searching = !searching; if (!searching) query = "" },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                ) {
                    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                        Icon(if (searching) Icons.Filled.Close else Icons.Outlined.Search, "Search projects", Modifier.size(20.dp))
                    }
                }
            }
            Text(
                "Projects",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            if (searching) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search projects") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 148.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text(
                        "Pinned",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
                    )
                }
                if (pinned.isEmpty()) {
                    item {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(vertical = 26.dp, horizontal = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "Pin projects you use often.\nThey'll show here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    items(pinned, key = { "pin-${it.id}" }) { p ->
                        ProjectRow(
                            p = p,
                            pinned = true,
                            onOpen = { onOpenProject(p) },
                            onTogglePin = { togglePin(p.id) },
                            onFiles = { onOpenFiles(p.id) },
                            onRename = { renaming = p },
                            onRemove = { removing = p },
                        )
                    }
                }
                item {
                    Text(
                        "All",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 2.dp),
                    )
                }
                if (unpinned.isEmpty() && pinned.isEmpty()) {
                    item {
                        Text(
                            "No projects yet. Tap \"New project\" below to create one.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                        )
                    }
                } else {
                    items(unpinned, key = { it.id }) { p ->
                        ProjectRow(
                            p = p,
                            pinned = false,
                            onOpen = { onOpenProject(p) },
                            onTogglePin = { togglePin(p.id) },
                            onFiles = { onOpenFiles(p.id) },
                            onRename = { renaming = p },
                            onRemove = { removing = p },
                        )
                    }
                }
            }
        }

        // "+ New project" pill above bottom nav
        ExtendedFloatingActionButton(
            onClick = { error = null; showCreate = true },
            shape = RoundedCornerShape(50),
            containerColor = MaterialTheme.colorScheme.onBackground,
            contentColor = MaterialTheme.colorScheme.background,
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("New project", fontWeight = FontWeight.Medium) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 20.dp, bottom = 78.dp),
        )

        if (onTab != null) {
            FloatingNavBar(
                selected = NavTab.Projects,
                onSelect = onTab,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { showCreate = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Create a project", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name your project") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        val trimmed = name.trim()
                        scope.launch {
                            val p = c.createPrivateProject(trimmed)
                            showCreate = false
                            onOpenProject(p)
                        }
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text("Create project") }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = { showCreate = false; cloneUrl = ""; cloneStatus = null },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.CloudDownload, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Clone repo", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (BuildConfig.FULL) {
                        Surface(
                            onClick = {
                                if (c.hasAllFilesAccess()) folderPicker.launch(null)
                                else ctx.startActivity(allFilesAccessIntent(ctx.packageName))
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.FolderOpen, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("Open folder", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    cloneUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { cloneUrl = null },
            title = { Text("Clone from GitHub") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { cloneUrl = it; cloneStatus = null },
                        label = { Text("owner/repo or https://github.com/...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                    "Saves to: ${c.privateProjectsDir.path.replace("/storage/emulated/0", "Internal storage")}/<repo>",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                cloneStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = com.inyogeshwar.agentmt.data.projects.ProjectClone.parse(url) != null,
                    onClick = {
                        val raw = url.trim()
                        cloneStatus = "Cloning…"
                        scope.launch {
                            runCatching { c.cloneRepo(raw) { line -> cloneStatus = line } }
                                .onSuccess { p ->
                                    cloneUrl = null
                                    cloneStatus = null
                                    android.widget.Toast.makeText(
                                        ctx,
                                        "Cloned to ${p.path.replace("/storage/emulated/0", "Internal storage")}",
                                        android.widget.Toast.LENGTH_LONG,
                                    ).show()
                                    onOpenProject(p)
                                }.onFailure { err ->
                                    cloneStatus = err.message ?: "Clone failed"
                                }
                        }
                    },
                ) { Text("Clone") }
            },
            dismissButton = { TextButton(onClick = { cloneUrl = null }) { Text("Cancel") } },
        )
    }

    renaming?.let { p ->
        var text by remember(p.id) { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename project") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = text.trim()
                    if (trimmed.isNotEmpty()) scope.launch { c.db.projects().rename(p.id, trimmed) }
                    renaming = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }

    removing?.let { p ->
        ConfirmDialog(
            title = "Remove \"${p.name}\"?",
            body = "The project leaves this list and its chats move to General. Folder files are not deleted.",
            confirm = "Remove",
            destructive = true,
            onConfirm = {
                scope.launch {
                    val general = c.defaultProject()
                    if (p.id != general.id) {
                        c.db.sessions().moveAll(p.id, general.id)
                        c.db.projects().delete(p.id)
                        pinnedIds = pinnedIds - p.id
                        savePinned(ctx, pinnedIds)
                    }
                }
            },
            onDismiss = { removing = null },
        )
    }
}

@Composable
private fun ProjectRow(
    p: ProjectEntity,
    pinned: Boolean,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit,
    onFiles: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Inventory2, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    p.path.replace("/storage/emulated/0", "Internal storage"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                relativeTime(p.lastOpenedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 4.dp),
            )
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.MoreVert, "Project options", Modifier.size(18.dp))
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (pinned) "Unpin" else "Pin") },
                        leadingIcon = { Icon(if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, null) },
                        onClick = { menu = false; onTogglePin() },
                    )
                    DropdownMenuItem(
                        text = { Text("Files") },
                        leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) },
                        onClick = { menu = false; onFiles() },
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                        onClick = { menu = false; onRename() },
                    )
                    DropdownMenuItem(
                        text = { Text("Remove", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; onRemove() },
                    )
                }
            }
        }
    }
}
