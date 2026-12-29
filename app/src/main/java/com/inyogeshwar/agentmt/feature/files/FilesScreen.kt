package com.inyogeshwar.agentmt.feature.files

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.agent.tools.Workspace
import com.inyogeshwar.agentmt.agent.tools.humanSize
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.core.ui.EmptyState
import com.inyogeshwar.agentmt.core.ui.relativeTime
import com.inyogeshwar.agentmt.core.ui.TagChip
import com.inyogeshwar.agentmt.core.ui.TagEditor
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import com.inyogeshwar.agentmt.feature.projects.allFilesAccessIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val CODE_EXT = setOf("kt", "kts", "java", "js", "ts", "tsx", "jsx", "py", "html", "css", "json", "xml", "gradle", "md", "yml", "yaml", "sh", "c", "cpp", "h", "rs", "go", "dart", "swift", "toml", "sql")
private val IMG_EXT = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic")
private val VIDEO_EXT = setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v")
private val AUDIO_EXT = setOf("mp3", "wav", "m4a", "ogg", "flac", "aac", "opus")
private val ARCHIVE_EXT = setOf("zip", "jar", "apk", "aab", "tar", "gz", "tgz", "7z", "rar")
private val RICH_PREVIEW_EXT = IMG_EXT + VIDEO_EXT + AUDIO_EXT + ARCHIVE_EXT + setOf("pdf")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(c: AppContainer, projectId: String, onBack: () -> Unit, onOpenFile: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var project by remember { mutableStateOf<ProjectEntity?>(null) }
    var rel by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<File>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var create by remember { mutableStateOf<Boolean?>(null) } // true = folder
    var newName by remember { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<File?>(null) }
    var deleting by remember { mutableStateOf<File?>(null) }
    var selectMode by remember { mutableStateOf(false) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmMultiDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tagging by remember { mutableStateOf<File?>(null) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var previewFile by remember { mutableStateOf<File?>(null) }
    val links by remember { c.db.tags().observeLinks() }.collectAsState(initial = emptyList())
    val known by remember { c.db.tags().observeCounts() }.collectAsState(initial = emptyList())
    val fileTags = remember(links) { links.filter { it.kind == "file" && it.ref.startsWith("$projectId:") }.groupBy({ it.ref.removePrefix("$projectId:") }, { it.tag }) }

    LaunchedEffect(projectId) { project = c.db.projects().get(projectId) }
    val ws = project?.let { Workspace(File(it.path)) }
    LaunchedEffect(ws?.root, rel, refresh) {
        if (ws == null) return@LaunchedEffect
        entries = withContext(Dispatchers.IO) {
            runCatching { ws.resolve(rel).listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })) }.getOrNull()
        }
    }

    val currentEntries = entries.orEmpty()
    val allSelected = currentEntries.isNotEmpty() && selectedPaths.size == currentEntries.size

    AppScaffold(
        title = if (selectMode) "${selectedPaths.size} selected" else (project?.name ?: "Files"),
        onBack = {
            when {
                selectMode -> { selectMode = false; selectedPaths = emptySet() }
                rel.isNotEmpty() -> rel = rel.substringBeforeLast('/', "")
                else -> onBack()
            }
        },
        actions = {
            if (selectMode) {
                IconButton(onClick = {
                    selectedPaths = if (allSelected) emptySet() else currentEntries.map { it.path }.toSet()
                }) {
                    Icon(if (allSelected) Icons.Filled.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, if (allSelected) "Deselect all" else "Select all")
                }
                IconButton(
                    enabled = selectedPaths.isNotEmpty(),
                    onClick = { confirmMultiDelete = true },
                ) {
                    Icon(
                        Icons.Outlined.Delete,
                        "Delete selected",
                        tint = if (selectedPaths.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { selectMode = false; selectedPaths = emptySet() }) {
                    Icon(Icons.Filled.Close, "Cancel selection")
                }
            } else {
                if (currentEntries.isNotEmpty()) {
                    IconButton(onClick = { selectMode = true; selectedPaths = emptySet() }) {
                        Icon(Icons.Outlined.Checklist, "Select multiple")
                    }
                }
                IconButton(onClick = { refresh++ }) { Icon(Icons.Outlined.Refresh, "Refresh") }
            }
        },
        floating = {
            if (entries != null && !selectMode) ExtendedFloatingActionButton(onClick = { create = false; newName = "" }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New") })
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            // Breadcrumb
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val parts = listOf("" to (project?.name ?: "root")) + rel.split('/').filter { it.isNotEmpty() }.runningReduce { a, b -> "$a/$b" }.map { it to it.substringAfterLast('/') }
                parts.forEachIndexed { i, (path, label) ->
                    Text(label, style = MaterialTheme.typography.labelLarge, color = if (i == parts.size - 1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).combinedClickable(onClick = { rel = path }).padding(6.dp))
                    if (i < parts.size - 1) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when {
                project == null -> Unit
                entries == null -> EmptyState(Icons.Outlined.FolderOff, "Can't open this folder",
                    "AgentMT doesn't have permission to read ${project?.path}. Turn on All files access, or use an AgentMT project.") {
                    Button(onClick = { ctx.startActivity(allFilesAccessIntent(ctx.packageName)) }) { Text("Open settings") }
                }
                tagFilter != null -> LazyColumn(Modifier.fillMaxSize()) {
                    val hits = fileTags.filterValues { tagFilter in it }.keys.sorted()
                    item { Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        TagChip(tagFilter!!); Spacer(Modifier.width(8.dp)); Text("${hits.size} files", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.weight(1f)); TextButton(onClick = { tagFilter = null }) { Text("Clear") } } }
                    items(hits) { path -> Row(Modifier.fillMaxWidth().combinedClickable(onClick = { onOpenFile(path) }).padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(16.dp))
                        Text(path, style = MaterialTheme.typography.bodyLarge) } }
                }
                entries!!.isEmpty() -> EmptyState(Icons.Outlined.Folder, "Empty folder", "Ask the agent to create files here, or tap New.")
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(entries!!, key = { it.path }) { f ->
                        val isSelected = f.path in selectedPaths
                        Box {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else androidx.compose.ui.graphics.Color.Transparent)
                                    .combinedClickable(
                                        onClick = {
                                            if (selectMode) {
                                                selectedPaths = if (isSelected) selectedPaths - f.path else selectedPaths + f.path
                                            } else if (f.isDirectory) {
                                                rel = (if (rel.isEmpty()) f.name else "$rel/${f.name}")
                                            } else if (f.extension.lowercase() in RICH_PREVIEW_EXT) {
                                                previewFile = f
                                            } else {
                                                onOpenFile(ws!!.rel(f))
                                            }
                                        },
                                        onLongClick = {
                                            if (!selectMode) {
                                                selectMode = true
                                                selectedPaths = setOf(f.path)
                                            }
                                        },
                                    )
                                    .padding(start = 16.dp, end = if (selectMode) 16.dp else 4.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (selectMode) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { checked ->
                                            selectedPaths = if (checked) selectedPaths + f.path else selectedPaths - f.path
                                        },
                                        modifier = Modifier.size(28.dp).padding(end = 4.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                FileBadge(f)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(f.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                        fileTags[ws!!.rel(f)].orEmpty().take(3).forEach { t -> TagChip(t, Modifier.padding(start = 6.dp)) { tagFilter = t } }
                                    }
                                    Text(
                                        if (f.isDirectory) "${f.list()?.size ?: 0} items" else "${humanSize(f.length())} · ${relativeTime(f.lastModified())}",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (!selectMode) {
                                    IconButton(onClick = { menuFor = f }) {
                                        Icon(Icons.Filled.MoreVert, "Options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            DropdownMenu(menuFor == f, { menuFor = null }) {
                                DropdownMenuItem({ Text("Rename") }, onClick = { menuFor = null; renaming = f; newName = f.name })
                                DropdownMenuItem({ Text("Tags…") }, onClick = { menuFor = null; tagging = f })
                                DropdownMenuItem({ Text("Select multiple") }, onClick = { menuFor = null; selectMode = true; selectedPaths = setOf(f.path) })
                                DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, onClick = { menuFor = null; deleting = f })
                            }
                        }
                    }
                }
            }
        }
    }

    create?.let { folder ->
        AlertDialog(
            onDismissRequest = { create = null },
            title = { Text("New ${if (folder) "folder" else "file"}") },
            text = {
                Column {
                    Row { TextButton(onClick = { create = false }) { Text("File") }; TextButton(onClick = { create = true }) { Text("Folder") } }
                    OutlinedTextField(newName, { newName = it }, singleLine = true, label = { Text(if (folder) "Folder name" else "File name, e.g. index.html") })
                }
            },
            confirmButton = {
                TextButton(enabled = newName.isNotBlank() && !newName.contains(".."), onClick = {
                    val w = ws ?: return@TextButton
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            val f = w.resolve(if (rel.isEmpty()) newName.trim() else "$rel/${newName.trim()}")
                            if (f.exists()) error("Already exists")
                            if (folder) f.mkdirs() else { f.parentFile?.mkdirs(); f.createNewFile() }
                        }.onFailure { error = it.message }
                        refresh++
                    }
                    create = null
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { create = null }) { Text("Cancel") } },
        )
    }
    renaming?.let { f ->
        AlertDialog(onDismissRequest = { renaming = null }, title = { Text("Rename") },
            text = { OutlinedTextField(newName, { newName = it }, singleLine = true) },
            confirmButton = { TextButton(enabled = newName.isNotBlank() && !newName.contains('/'), onClick = {
                val oldRel = ws?.rel(f)
                val dest = File(f.parentFile, newName.trim())
                if (!f.renameTo(dest)) error = "Couldn't rename ${f.name}"
                else if (oldRel != null) scope.launch { c.db.tags().moveRef("file", "$projectId:$oldRel", "$projectId:${ws!!.rel(dest)}") }
                renaming = null; refresh++
            }) { Text("Rename") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } })
    }
    deleting?.let { f ->
        ConfirmDialog("Delete ${f.name}?", if (f.isDirectory) "The folder and everything inside it will be permanently deleted." else "This file will be permanently deleted.",
            "Delete", true, onConfirm = {
                scope.launch(Dispatchers.IO) {
                    f.deleteRecursively()
                    refresh++
                }
            }, onDismiss = { deleting = null })
    }
    if (confirmMultiDelete && selectedPaths.isNotEmpty()) {
        val count = selectedPaths.size
        val targets = selectedPaths.map { File(it) }
        ConfirmDialog(
            title = "Delete $count item${if (count > 1) "s" else ""}?",
            body = "Selected files and folders (including everything inside them) will be permanently deleted.",
            confirm = "Delete $count",
            destructive = true,
            onConfirm = {
                scope.launch(Dispatchers.IO) {
                    targets.forEach { runCatching { it.deleteRecursively() } }
                    withContext(Dispatchers.Main) {
                        selectedPaths = emptySet()
                        selectMode = false
                    }
                    refresh++
                }
            },
            onDismiss = { confirmMultiDelete = false },
        )
    }
    tagging?.let { f ->
        val rel = ws?.rel(f) ?: return@let
        TagEditor(fileTags[rel].orEmpty(), known.map { it.name },
            onAdd = { t -> scope.launch { c.addTag(t, "file", "$projectId:$rel") } },
            onRemove = { t -> scope.launch { c.removeTag(t, "file", "$projectId:$rel") } }) { tagging = null }
    }
    error?.let { AlertDialog(onDismissRequest = { error = null }, title = { Text("Something went wrong") }, text = { Text(it) },
        confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } }) }
    previewFile?.let { f -> com.inyogeshwar.agentmt.feature.chat.FileViewer(f) { previewFile = null } }
}

/** VS Code Material-style colored file badge, with live thumbnail preview for image files. */
@Composable
private fun FileBadge(f: File) {
    if (f.isDirectory) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Outlined.Folder,
                null,
                tint = androidx.compose.ui.graphics.Color(0xFFF5B041),
                modifier = Modifier.size(28.dp),
            )
        }
        return
    }
    val ext = f.extension.lowercase()
    if (ext in IMG_EXT) {
        val thumb by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, f.path, f.lastModified()) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(f.path, o)
                    var s = 1
                    while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 120) s *= 2
                    android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = s })
                        ?.asImageBitmap()
                }.getOrNull()
            }
        }
        val b = thumb
        if (b != null) {
            androidx.compose.foundation.Image(
                bitmap = b,
                contentDescription = f.name,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)),
            )
            return
        }
    }
    val (label, bg) = when (ext) {
        "kt", "kts" -> "KT" to androidx.compose.ui.graphics.Color(0xFF7F52FF)
        "java" -> "JV" to androidx.compose.ui.graphics.Color(0xFFE76F00)
        "py" -> "PY" to androidx.compose.ui.graphics.Color(0xFF3776AB)
        "js", "mjs", "cjs", "jsx" -> "JS" to androidx.compose.ui.graphics.Color(0xFFD4A017)
        "ts", "tsx" -> "TS" to androidx.compose.ui.graphics.Color(0xFF3178C6)
        "html", "htm" -> "HTML" to androidx.compose.ui.graphics.Color(0xFFE34F26)
        "css", "scss" -> "CSS" to androidx.compose.ui.graphics.Color(0xFF1572B6)
        "json" -> "{}" to androidx.compose.ui.graphics.Color(0xFFF59E0B)
        "xml" -> "XML" to androidx.compose.ui.graphics.Color(0xFFE67E22)
        "md", "markdown" -> "MD" to androidx.compose.ui.graphics.Color(0xFF475569)
        "sh" -> "SH" to androidx.compose.ui.graphics.Color(0xFF2E7D32)
        "rs" -> "RS" to androidx.compose.ui.graphics.Color(0xFFCE422B)
        "go" -> "GO" to androidx.compose.ui.graphics.Color(0xFF00ADD8)
        "pdf" -> "PDF" to androidx.compose.ui.graphics.Color(0xFFD32F2F)
        in VIDEO_EXT -> "VID" to androidx.compose.ui.graphics.Color(0xFF8E24AA)
        in AUDIO_EXT -> "AUD" to androidx.compose.ui.graphics.Color(0xFF00897B)
        in ARCHIVE_EXT -> "ZIP" to androidx.compose.ui.graphics.Color(0xFF6D4C41)
        "svg" -> "SVG" to androidx.compose.ui.graphics.Color(0xFFFFB300)
        in IMG_EXT -> "IMG" to androidx.compose.ui.graphics.Color(0xFF26A69A)
        else -> (ext.take(3).uppercase().ifBlank { "FILE" }) to androidx.compose.ui.graphics.Color(0xFF607D8B)
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bg.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = bg,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            maxLines = 1,
        )
    }
}
