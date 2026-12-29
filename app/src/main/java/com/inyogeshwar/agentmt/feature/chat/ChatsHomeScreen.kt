package com.inyogeshwar.agentmt.feature.chat

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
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
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.inyogeshwar.agentmt.agent.opencode.OpenCodeStatus
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.app.treeUriToPath
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.core.ui.relativeTime
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import com.inyogeshwar.agentmt.data.db.SessionRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Clozed-style Chats Home screen with icon-matched coral-terracotta header gradient,
 * live engine pill (`live · on-device` / `live · OpenCode CLI`), session cards, and `+ New session` dialog.
 */
@Composable
fun ChatsHomeScreen(
    c: AppContainer,
    onOpenDrawer: () -> Unit,
    onOpenSession: (String) -> Unit,
    onNewSessionInProject: (String) -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenOpenCode: () -> Unit,
    onOpenProviders: () -> Unit,
    onOpenBackup: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val extra = LocalExtra.current
    val settings by c.settings.state.collectAsState()
    val openCodeStatus by c.openCode.status.collectAsState()
    val sessions by remember { c.db.sessions().observeAll() }.collectAsState(initial = emptyList())
    val projects by remember { c.db.projects().observeAll() }.collectAsState(initial = emptyList())
    val providers by remember { c.db.providers().observeAll() }.collectAsState(initial = emptyList())
    val runningSids by remember {
        c.engine.live.map { m -> m.filterValues { it.running }.keys }.distinctUntilChanged()
    }.collectAsState(initial = emptySet())

    var query by remember { mutableStateOf("") }
    var showNewSession by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Pair<SessionRow, String>?>(null) }
    var deleting by remember { mutableStateOf<SessionRow?>(null) }

    val activeSessions = remember(sessions, query) {
        val q = query.trim()
        sessions.filter { !it.archived }.filter {
            q.isEmpty() || it.title.contains(q, true) || it.projectName.contains(q, true)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNewSession = true },
                shape = RoundedCornerShape(18.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.navigationBarsPadding(),
            ) {
                Icon(Icons.Filled.Add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("New session", fontWeight = FontWeight.SemiBold)
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize()) {
            // Soft coral-terracotta top gradient matched to the app icon
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                extra.headerWash.copy(alpha = 0.22f),
                                extra.headerWash.copy(alpha = 0.06f),
                                Color.Transparent,
                            )
                        )
                    )
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(bottom = pad.calculateBottomPadding()),
            ) {
                // Top action bar: Menu on left · Backup / Refresh / Browser / Settings on right
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Filled.Menu, "Menu")
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onOpenBackup) {
                        Icon(Icons.Outlined.FileUpload, "Backup & restore", Modifier.size(21.dp))
                    }
                    IconButton(onClick = { c.openCode.refreshStatus() }) {
                        Icon(Icons.Outlined.Refresh, "Refresh", Modifier.size(21.dp))
                    }
                    IconButton(onClick = onOpenBrowser) {
                        Icon(Icons.Outlined.Language, "Browser", Modifier.size(21.dp))
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, "Settings", Modifier.size(21.dp))
                    }
                }

                // Editorial Serif "Chats" title
                Text(
                    "Chats",
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 34.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                )

                // Search pill
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.78f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    "Search chats",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (query.isNotEmpty()) {
                            Icon(
                                Icons.Filled.Close,
                                "Clear",
                                Modifier.size(18.dp).clickable { query = "" },
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Live engine status pill: live · on-device OR live · OpenCode CLI
                val isOc = settings.agentEngineMode == "opencode"
                val dotColor = when {
                    !isOc -> extra.success
                    openCodeStatus is OpenCodeStatus.Running -> extra.success
                    openCodeStatus is OpenCodeStatus.Error -> extra.danger
                    else -> extra.warning
                }
                val statusLabel = when {
                    !isOc -> "live · on-device"
                    openCodeStatus is OpenCodeStatus.Running -> "live · OpenCode CLI"
                    openCodeStatus is OpenCodeStatus.Starting -> "starting · OpenCode CLI"
                    openCodeStatus is OpenCodeStatus.NotInstalled -> "setup · OpenCode CLI"
                    else -> "stopped · OpenCode CLI"
                }
                Surface(
                    onClick = onOpenOpenCode,
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                        Spacer(Modifier.width(7.dp))
                        Text(
                            statusLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (providers.isEmpty() && !isOc) {
                        item(key = "add-key-banner") {
                            Surface(
                                onClick = onOpenProviders,
                                shape = RoundedCornerShape(20.dp),
                                color = extra.warning.copy(alpha = 0.16f),
                                border = BorderStroke(0.9.dp, extra.warning.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Lock, null, Modifier.size(22.dp), tint = extra.warning)
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "First add a provider API key",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            "Tap here: OpenCode Zen, Anthropic, OpenAI, OpenRouter, Gemini, DeepSeek…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (activeSessions.isEmpty()) {
                        item(key = "empty") {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            ) {
                                Column(
                                    Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        if (query.isBlank()) "No sessions yet" else "No matching chats",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        if (query.isBlank()) "Tap \"+ New session\" to pick a project folder and start coding."
                                        else "Try a different search term.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    items(activeSessions, key = { it.id }) { s ->
                        SessionCard(
                            s = s,
                            running = s.id in runningSids,
                            onClick = { onOpenSession(s.id) },
                            onRename = { renaming = s to s.title },
                            onShare = {
                                scope.launch {
                                    val msgs = withContext(Dispatchers.IO) { c.db.messages().list(s.id) }
                                    val text = msgs.joinToString("\n\n") { "${it.role.uppercase()}:\n${it.text}" }
                                    shareText(ctx, s.title, text)
                                }
                            },
                            onExport = {
                                scope.launch {
                                    val msgs = withContext(Dispatchers.IO) { c.db.messages().list(s.id) }
                                    val md = buildString {
                                        append("# ").append(s.title).append("\n\n")
                                        msgs.forEach { m ->
                                            append("## ").append(m.role.replaceFirstChar { it.uppercase() }).append("\n\n")
                                            append(m.text).append("\n\n")
                                        }
                                    }
                                    val f = withContext(Dispatchers.IO) {
                                        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
                                        File(dir, "chat-${s.id.take(8)}.md").apply { writeText(md) }
                                    }
                                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                                    val intent = Intent(Intent.ACTION_SEND)
                                        .setType("text/markdown")
                                        .putExtra(Intent.EXTRA_STREAM, uri)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { ctx.startActivity(Intent.createChooser(intent, "Export chat")) }
                                }
                            },
                            onDelete = { deleting = s },
                        )
                    }
                }
            }
        }
    }

    if (showNewSession) {
        NewSessionDialog(
            c = c,
            projects = projects,
            onDismiss = { showNewSession = false },
            onStart = { projectId ->
                showNewSession = false
                onNewSessionInProject(projectId)
            },
        )
    }

    renaming?.let { (s, t) ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename chat") },
            text = { OutlinedTextField(t, { renaming = s to it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { c.db.sessions().rename(s.id, t.trim().ifEmpty { "Chat" }, System.currentTimeMillis()) }
                    renaming = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }

    deleting?.let { s ->
        ConfirmDialog(
            title = "Delete chat?",
            body = "“${s.title}” will be removed. Project files are untouched.",
            confirm = "Delete",
            destructive = true,
            onConfirm = {
                scope.launch {
                    runCatching { c.engine.stop(s.id) }
                    c.db.sessions().delete(s.id)
                    c.db.messages().clear(s.id)
                }
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun SessionCard(
    s: SessionRow,
    running: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val extra = LocalExtra.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                if (s.kind == "task") {
                    Icon(Icons.Filled.Bolt, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                } else {
                    Text(
                        s.title.trim().firstOrNull()?.uppercase() ?: "C",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    s.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = buildList {
                    add(s.projectName)
                    s.modelId?.takeIf { it.isNotBlank() }?.let { add(it.substringAfterLast('/')) }
                }.joinToString(" · ")
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (running) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(extra.success),
                )
                Spacer(Modifier.width(6.dp))
            } else {
                Text(
                    relativeTime(s.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Filled.MoreVert, "Chat options", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null, Modifier.size(18.dp)) },
                        onClick = { menu = false; onRename() },
                    )
                    DropdownMenuItem(
                        text = { Text("Share chat") },
                        leadingIcon = { Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)) },
                        onClick = { menu = false; onShare() },
                    )
                    DropdownMenuItem(
                        text = { Text("Export to file") },
                        leadingIcon = { Icon(Icons.Outlined.FileUpload, null, Modifier.size(18.dp)) },
                        onClick = { menu = false; onExport() },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewSessionDialog(
    c: AppContainer,
    projects: List<ProjectEntity>,
    onDismiss: () -> Unit,
    onStart: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var folderPath by remember { mutableStateOf("") }
    var projectName by remember { mutableStateOf("") }
    var copyMenu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val p = treeUriToPath(uri)
        if (p != null) {
            folderPath = p
            if (projectName.isBlank()) projectName = File(p).name
        } else {
            error = "Pick a folder from internal storage."
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "New session",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Choose project folder",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = folderPath,
                onValueChange = { folderPath = it },
                label = { Text("Project folder (optional)") },
                placeholder = { Text("/storage/emulated/0/Documents/app") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = { folderPicker.launch(null) }) {
                        Icon(Icons.Outlined.FolderOpen, "Pick folder")
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = projectName,
                onValueChange = { projectName = it },
                label = { Text("Project name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            if (projects.isNotEmpty()) {
                Box {
                    Text(
                        "Copy from another project (optional)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { copyMenu = true }
                            .padding(vertical = 4.dp),
                    )
                    DropdownMenu(expanded = copyMenu, onDismissRequest = { copyMenu = false }) {
                        projects.take(10).forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.name) },
                                leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, null, Modifier.size(18.dp)) },
                                onClick = {
                                    copyMenu = false
                                    folderPath = p.path
                                    projectName = p.name
                                },
                            )
                        }
                    }
                }
            }
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        scope.launch {
                            val rawPath = folderPath.trim()
                            val proj = when {
                                rawPath.isNotEmpty() && File(rawPath).isDirectory -> c.openProject(rawPath)
                                projectName.isNotBlank() -> c.createPrivateProject(projectName.trim())
                                else -> projects.firstOrNull() ?: c.defaultProject()
                            }
                            onStart(proj.id)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Start") }
            }
        }
    }
}
