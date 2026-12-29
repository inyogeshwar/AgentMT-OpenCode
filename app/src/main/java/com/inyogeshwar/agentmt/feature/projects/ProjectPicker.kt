package com.inyogeshwar.agentmt.feature.projects

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.treeUriToPath
import com.inyogeshwar.agentmt.core.ui.ListRow
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import kotlinx.coroutines.launch
import java.io.File

private fun prettyProjectPath(path: String): String = path
    .replace(Regex("^/storage/emulated/0/Android/data/[^/]+/files/projects/"), "App storage/")
    .replace(Regex("^/storage/emulated/0/Android/data/[^/]+/files/"), "App storage/")
    .replace("/storage/emulated/0/", "~/")

fun allFilesAccessIntent(pkg: String): Intent =
    if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$pkg"))
    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectPickerSheet(
    container: AppContainer,
    projects: List<ProjectEntity>,
    selectedId: String?,
    onPick: (ProjectEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var newName by remember { mutableStateOf<String?>(null) }
    var needAccess by remember { mutableStateOf(false) }
    var pathInput by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var cloneUrl by remember { mutableStateOf<String?>(null) }
    var cloneStatus by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val path = treeUriToPath(uri)
        if (path == null || !File(path).isDirectory) { error = "That folder can't be opened as a project. Pick a folder on internal storage."; return@rememberLauncherForActivityResult }
        scope.launch { onPick(container.openProject(path)); onDismiss() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding()) {
            Text(
                "Open a project",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
            Text(
                "Chats live inside their project folder.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(12.dp))

            // Compact 2x2 Quick Actions grid
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                ProjectActionTile(
                    title = "New project",
                    subtitle = "Inside AgentMT",
                    icon = Icons.Outlined.CreateNewFolder,
                    tint = androidx.compose.ui.graphics.Color(0xFF8B7CFF),
                    modifier = Modifier.weight(1f),
                    onClick = { newName = "" },
                )
                ProjectActionTile(
                    title = "Clone repo",
                    subtitle = "From GitHub",
                    icon = Icons.Outlined.CloudDownload,
                    tint = androidx.compose.ui.graphics.Color(0xFF2DD4BF),
                    modifier = Modifier.weight(1f),
                    onClick = { cloneUrl = "" },
                )
            }
            if (com.inyogeshwar.agentmt.BuildConfig.FULL) {
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                ) {
                    ProjectActionTile(
                        title = "Open folder",
                        subtitle = if (container.hasAllFilesAccess()) "Internal storage" else "Needs access",
                        icon = Icons.Outlined.FolderOpen,
                        tint = androidx.compose.ui.graphics.Color(0xFF60A5FA),
                        modifier = Modifier.weight(1f),
                        onClick = { if (container.hasAllFilesAccess()) picker.launch(null) else needAccess = true },
                    )
                    ProjectActionTile(
                        title = "Paste path",
                        subtitle = "MT2 / custom path",
                        icon = Icons.Outlined.Edit,
                        tint = androidx.compose.ui.graphics.Color(0xFFFBBF24),
                        modifier = Modifier.weight(1f),
                        onClick = { if (container.hasAllFilesAccess()) pathInput = "" else needAccess = true },
                    )
                }
            }

            if (projects.isNotEmpty()) {
                Text(
                    "Your projects (${projects.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
                )
                LazyColumn(Modifier.fillMaxWidth().height((projects.size.coerceIn(1, 6) * 68).dp)) {
                    items(projects, key = { it.id }) { p ->
                        ListRow(
                            p.name,
                            prettyProjectPath(p.path),
                            Icons.Outlined.Folder,
                            iconTint = if (p.id == selectedId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            trailing = {
                                if (p.id == selectedId) {
                                    Icon(Icons.Filled.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            onClick = { onPick(p); onDismiss() },
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }

    newName?.let { name ->
        AlertDialog(
            onDismissRequest = { newName = null },
            title = { Text("New project") },
            text = { OutlinedTextField(name, { newName = it }, label = { Text("Name") }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    scope.launch { onPick(container.createPrivateProject(name)); newName = null; onDismiss() }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { newName = null }) { Text("Cancel") } },
        )
    }
    cloneUrl?.let { raw ->
        val busy = cloneStatus != null
        AlertDialog(
            onDismissRequest = { if (!busy) cloneUrl = null },
            title = { Text("Clone from GitHub") },
            text = {
                Column {
                    OutlinedTextField(raw, { cloneUrl = it }, label = { Text("Repository") }, singleLine = true, enabled = !busy,
                        placeholder = { Text("https://github.com/owner/repo") },
                        supportingText = { Text(cloneStatus ?: "Private repos use the GitHub token saved in Extensions.") })
                    if (busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && com.inyogeshwar.agentmt.data.projects.ProjectClone.parse(raw) != null, onClick = {
                    cloneStatus = "Starting…"
                    scope.launch {
                        runCatching { container.cloneRepo(raw) { line -> cloneStatus = line } }
                            .onSuccess { p -> cloneStatus = null; cloneUrl = null; onPick(p); onDismiss() }
                            .onFailure { e -> cloneStatus = null; error = e.message ?: "Clone failed" }
                    }
                }) { Text("Clone") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { cloneUrl = null }) { Text("Cancel") } },
        )
    }
    pathInput?.let { raw ->
        AlertDialog(
            onDismissRequest = { pathInput = null },
            title = { Text("Open folder by path") },
            text = { OutlinedTextField(raw, { pathInput = it }, label = { Text("Folder path") }, singleLine = true,
                placeholder = { Text("/storage/emulated/0/MyProject") }, supportingText = { Text("A missing folder is created.") }) },
            confirmButton = {
                TextButton(enabled = raw.trim().startsWith("/"), onClick = {
                    val path = raw.trim().replace(Regex("^/sdcard(?=/|$)"), "/storage/emulated/0").trimEnd('/')
                    val dir = File(path)
                    if (!dir.isDirectory) dir.mkdirs()
                    if (!dir.isDirectory || !dir.canRead()) { error = "Can't open $path. Check the path and All files access." }
                    else scope.launch { onPick(container.openProject(path)); pathInput = null; onDismiss() }
                }) { Text("Open") }
            },
            dismissButton = { TextButton(onClick = { pathInput = null }) { Text("Cancel") } },
        )
    }
    if (needAccess) AlertDialog(
        onDismissRequest = { needAccess = false },
        title = { Text("Allow All files access") },
        text = { Text("To work on folders anywhere on your phone (like Download/MyApp), Android needs you to turn on All files access for AgentMT. You can still use AgentMT projects without it.") },
        confirmButton = { TextButton(onClick = { needAccess = false; ctx.startActivity(allFilesAccessIntent(ctx.packageName)) }) { Text("Open settings") } },
        dismissButton = { TextButton(onClick = { needAccess = false }) { Text("Not now") } },
    )
    error?.let { AlertDialog(onDismissRequest = { error = null }, title = { Text("Couldn't open the project") }, text = { Text(it) },
        confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } }) }
}

@Composable
private fun ProjectActionTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    androidx.compose.material3.Surface(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(
            0.7.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
        modifier = modifier,
    ) {
        androidx.compose.foundation.layout.Row(
            Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(34.dp)
                    .background(tint.copy(alpha = 0.14f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp)),
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                Icon(icon, null, Modifier.size(18.dp), tint = tint)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
