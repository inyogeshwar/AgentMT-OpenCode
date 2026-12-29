package com.inyogeshwar.agentmt.feature.git

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import kotlinx.coroutines.launch
import java.io.File

internal data class GitChange(
    val status: String,
    val path: String,
    val untracked: Boolean,
    val staged: Boolean,
)

/** Parses `git status --porcelain` lines into structured file entries. */
internal fun parseGitStatusPorcelain(output: String): List<GitChange> =
    output.lineSequence()
        .filter { it.length >= 4 }
        .mapNotNull { line ->
            val xy = line.substring(0, 2)
            val rawPath = line.substring(3).trim()
            val path = rawPath.substringAfter(" -> ", rawPath).removeSurrounding("\"")
            if (path.isBlank()) null
            else GitChange(
                status = xy.trim().ifEmpty { "?" },
                path = path,
                untracked = xy == "??",
                staged = xy[0] != ' ' && xy[0] != '?',
            )
        }
        .toList()

/** Per-file diff review screen: Accept stages the file, Reject discards after explicit confirmation. */
@Composable
fun DiffReviewScreen(c: AppContainer, projectId: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val extra = LocalExtra.current
    var project by remember { mutableStateOf<ProjectEntity?>(null) }
    var changes by remember { mutableStateOf<List<GitChange>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var diffText by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var confirmReject by remember { mutableStateOf<GitChange?>(null) }

    suspend fun refresh() {
        val p = project ?: return
        val res = runGitCommand(p.path, "git status --porcelain")
        if (res.exitCode != 0) {
            error = res.output.ifBlank { "Not a git repository (or git is not installed)." }
            changes = emptyList()
        } else {
            error = null
            changes = parseGitStatusPorcelain(res.output)
        }
    }

    LaunchedEffect(projectId) {
        project = c.db.projects().get(projectId) ?: c.defaultProject()
        refresh()
    }

    AppScaffold("Diff review", onBack, actions = {
        TextButton(onClick = { scope.launch { refresh() } }) { Text("Refresh") }
    }) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(project?.name ?: "Project", style = MaterialTheme.typography.titleMedium)
                    statusMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = extra.success) }
                    error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = extra.danger) }
                }
            }
            if (error == null && changes.isEmpty()) {
                item {
                    Text(
                        "Working tree is clean. No pending changes to review.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(changes, key = { it.path }) { ch ->
                val isOpen = expanded == ch.path
                Card {
                    Column(Modifier.padding(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                expanded = if (isOpen) null else ch.path
                                if (!isOpen && ch.path !in diffText) {
                                    val p = project ?: return@clickable
                                    scope.launch {
                                        val q = shellQuote(ch.path)
                                        val d = if (ch.untracked) {
                                            runCatching { File(p.path, ch.path).readText().take(20_000) }.getOrDefault("(binary or unreadable file)")
                                        } else {
                                            runGitCommand(p.path, "git diff HEAD -- $q").output.ifBlank {
                                                runGitCommand(p.path, "git diff -- $q").output
                                            }.ifBlank { "(no textual diff)" }
                                        }
                                        diffText = diffText + (ch.path to d)
                                    }
                                }
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                ch.status,
                                fontFamily = Mono,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (ch.staged) extra.success else extra.warning,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(ch.path, fontFamily = Mono, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        }
                        if (isOpen) {
                            Spacer(Modifier.height(8.dp))
                            val text = diffText[ch.path] ?: "Loading diff…"
                            Column(
                                Modifier.fillMaxWidth().heightIn(max = 260.dp)
                                    .clip(RoundedCornerShape(8.dp)).background(extra.code)
                                    .horizontalScroll(rememberScrollState()).padding(10.dp),
                            ) {
                                text.lineSequence().take(250).forEach { line ->
                                    val col = when {
                                        line.startsWith("+") && !line.startsWith("+++") -> extra.toolSuccess
                                        line.startsWith("-") && !line.startsWith("---") -> extra.toolError
                                        line.startsWith("@@") -> MaterialTheme.colorScheme.primary
                                        else -> extra.codeText
                                    }
                                    Text(line, fontFamily = Mono, fontSize = 11.sp, lineHeight = 15.sp, color = col, softWrap = false)
                                }
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !ch.staged,
                                onClick = {
                                    val p = project ?: return@Button
                                    scope.launch {
                                        val res = runGitCommand(p.path, "git add -- ${shellQuote(ch.path)}")
                                        statusMsg = if (res.exitCode == 0) "Accepted (staged): ${ch.path}" else "Accept failed: ${res.output.take(120)}"
                                        refresh()
                                    }
                                },
                            ) { Text(if (ch.staged) "Staged" else "Accept") }
                            OutlinedButton(onClick = { confirmReject = ch }) {
                                Text("Reject", color = extra.danger)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    confirmReject?.let { ch ->
        ConfirmDialog(
            title = "Discard changes?",
            body = if (ch.untracked) "Delete untracked file “${ch.path}”? This cannot be undone."
            else "Restore “${ch.path}” to HEAD and discard uncommitted changes?",
            confirm = "Discard",
            destructive = true,
            onConfirm = {
                val p = project
                confirmReject = null
                if (p != null) scope.launch {
                    val res = if (ch.untracked) {
                        val deleted = runCatching { File(p.path, ch.path).delete() }.getOrDefault(false)
                        GitResult(if (deleted) 0 else 1, if (deleted) "Deleted" else "Could not delete file")
                    } else {
                        runGitCommand(p.path, "git reset HEAD -- ${shellQuote(ch.path)} >/dev/null 2>&1; git checkout -- ${shellQuote(ch.path)}")
                    }
                    statusMsg = if (res.exitCode == 0) "Discarded: ${ch.path}" else "Discard failed: ${res.output.take(120)}"
                    diffText = diffText - ch.path
                    refresh()
                }
            },
            onDismiss = { confirmReject = null },
        )
    }
}
