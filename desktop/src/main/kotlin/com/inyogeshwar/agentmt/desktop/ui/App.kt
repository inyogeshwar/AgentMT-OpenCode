package com.inyogeshwar.agentmt.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import com.inyogeshwar.agentmt.desktop.DesktopContainer
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.io.File

enum class Section(val label: String, val icon: ImageVector) {
    Chat("Chats", Icons.Outlined.ChatBubbleOutline),
    Providers("Providers & keys", Icons.Outlined.Key),
    Routing("Routing & fallback", Icons.Outlined.AltRoute),
    Approvals("Approvals & rules", Icons.Outlined.Shield),
    Mcp("MCP servers", Icons.Outlined.Extension),
    Skills("Skills", Icons.Outlined.AutoAwesome),
    Dev("Dev", Icons.Outlined.Code),
    Troubleshoot("Troubleshoot & logs", Icons.Outlined.BugReport),
    Settings("Settings", Icons.Outlined.Settings),
}

@Composable
fun App(c: DesktopContainer) {
    val settings by c.settings.state.collectAsState()
    NovaTheme(settings.theme) {
        val scope = rememberCoroutineScope()
        var section by remember { mutableStateOf(Section.Chat) }
        var project by remember { mutableStateOf<ProjectEntity?>(null) }
        var sessionId by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) {
            val p = c.db.projects().all().maxByOrNull { it.lastOpenedAt } ?: c.defaultProject()
            project = p
            sessionId = c.db.sessions().all().filter { it.projectId == p.id }.maxByOrNull { it.updatedAt }?.id
            if (c.db.providers().list().isEmpty()) section = Section.Providers
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Row(Modifier.fillMaxSize()) {
                Sidebar(c, section, project, sessionId,
                    onSection = { section = it },
                    onSession = { sessionId = it; section = Section.Chat },
                    onNewChat = { scope.launch { val p = project ?: c.defaultProject(); sessionId = c.newSession(p.id); section = Section.Chat } },
                    onOpenFolder = {
                        pickFolder()?.let { dir -> scope.launch { val p = c.openProject(dir.path); project = p
                            sessionId = c.db.sessions().all().filter { it.projectId == p.id }.maxByOrNull { it.updatedAt }?.id; section = Section.Chat } }
                    },
                    onProject = { p -> scope.launch { project = c.openProject(p.path, p.name)
                        sessionId = c.db.sessions().all().filter { it.projectId == p.id }.maxByOrNull { it.updatedAt }?.id; section = Section.Chat } },
                )
                Box(Modifier.width(1.dp).fillMaxHeight().background(LocalExtra.current.border))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (section) {
                        Section.Chat -> ChatScreen(c, project, sessionId, onSession = { sessionId = it },
                            onOpenProviders = { section = Section.Providers })
                        Section.Providers -> ProvidersScreen(c)
                        Section.Routing -> RoutingScreen(c)
                        Section.Approvals -> ApprovalsScreen(c)
                        Section.Mcp -> McpScreen(c)
                        Section.Skills -> SkillsScreen(c)
                        Section.Dev -> DevScreen(c, project)
                        Section.Troubleshoot -> TroubleshootScreen(c)
                        Section.Settings -> SettingsScreen(c)
                    }
                }
            }
        }
    }
}

@Composable
private fun Sidebar(
    c: DesktopContainer, section: Section, project: ProjectEntity?, sessionId: String?,
    onSection: (Section) -> Unit, onSession: (String) -> Unit, onNewChat: () -> Unit, onOpenFolder: () -> Unit,
    onProject: (ProjectEntity) -> Unit,
) {
    val x = LocalExtra.current
    val scope = rememberCoroutineScope()
    val sessions by remember(project?.id) { project?.let { c.db.sessions().observeByProject(it.id) } ?: flowOf(emptyList()) }.collectAsState(emptyList())
    val projects by remember { c.db.projects().observeAll() }.collectAsState(emptyList())
    val live by c.engine.live.collectAsState()
    var projectMenu by remember { mutableStateOf(false) }
    Column(Modifier.width(272.dp).fillMaxHeight().background(x.sidebar).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                Text("A", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Spacer(Modifier.width(10.dp))
            Text("AgentMT", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            Text("desktop", style = MaterialTheme.typography.labelSmall, color = x.subtle)
        }
        Spacer(Modifier.height(12.dp))
        // Project picker
        Box {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(x.surfaceRaised).clickable { projectMenu = true }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.FolderOpen, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(project?.name ?: "…", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(project?.path.orEmpty(), style = MaterialTheme.typography.labelSmall, color = x.subtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            androidx.compose.material3.DropdownMenu(projectMenu, { projectMenu = false }) {
                projects.take(12).forEach { p ->
                    androidx.compose.material3.DropdownMenuItem(text = { Column { Text(p.name); Text(p.path, style = MaterialTheme.typography.labelSmall, color = x.subtle) } },
                        onClick = { projectMenu = false; onProject(p) })
                }
                HorizontalDivider()
                androidx.compose.material3.DropdownMenuItem(text = { Text("Open folder…") }, leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) },
                    onClick = { projectMenu = false; onOpenFolder() })
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onNewChat, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("New chat")
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.weight(1f)) {
            items(sessions, key = { it.id }) { s ->
                val selected = section == Section.Chat && s.id == sessionId
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSession(s.id) }.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (live[s.id]?.running == true) {
                        Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(x.action)); Spacer(Modifier.width(8.dp))
                    }
                    Text(s.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    if (selected) IconButton(onClick = { scope.launch { c.engine.stop(s.id); c.db.messages().clear(s.id); c.db.sessions().delete(s.id) } },
                        modifier = Modifier.size(22.dp)) { Icon(Icons.Outlined.Delete, "Delete chat", Modifier.size(16.dp), tint = x.subtle) }
                }
            }
            if (sessions.isEmpty()) item { Text("No chats in this project yet.", Modifier.padding(10.dp), color = x.subtle, style = MaterialTheme.typography.bodySmall) }
        }
        HorizontalDivider(color = x.border)
        Spacer(Modifier.height(6.dp))
        Section.entries.filter { it != Section.Chat }.forEach { s ->
            val selected = s == section
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
                .clickable { onSection(s) }.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(s.icon, null, Modifier.size(18.dp), tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Text(s.label, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Native folder chooser (macOS uses the system sheet; elsewhere Swing's chooser). */
fun pickFolder(): File? {
    if (com.inyogeshwar.agentmt.desktop.Platform.isMac) {
        System.setProperty("apple.awt.fileDialogForDirectories", "true")
        try {
            val d = java.awt.FileDialog(null as java.awt.Frame?, "Open project folder", java.awt.FileDialog.LOAD)
            d.isVisible = true
            return d.file?.let { File(d.directory, it) }
        } finally { System.setProperty("apple.awt.fileDialogForDirectories", "false") }
    }
    val ch = javax.swing.JFileChooser().apply { fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY; dialogTitle = "Open project folder" }
    return if (ch.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) ch.selectedFile else null
}

/** Native file chooser for attachments. */
fun pickFiles(): List<File> {
    val d = java.awt.FileDialog(null as java.awt.Frame?, "Attach files", java.awt.FileDialog.LOAD)
    d.isMultipleMode = true
    d.isVisible = true
    return d.files?.toList().orEmpty()
}
