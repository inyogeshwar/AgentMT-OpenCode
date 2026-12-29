package com.inyogeshwar.agentmt.feature.git

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal data class GitResult(val exitCode: Int, val output: String)

internal fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

internal suspend fun runGitCommand(projectPath: String, cmd: String): GitResult = withContext(Dispatchers.IO) {
    val dir = File(projectPath)
    val pb = when {
        com.inyogeshwar.agentmt.core.linux.NativeEnv.ready ->
            com.inyogeshwar.agentmt.core.linux.NativeEnv.process(dir, cmd)
        com.inyogeshwar.agentmt.core.linux.LinuxEnv.ready ->
            com.inyogeshwar.agentmt.core.linux.LinuxEnv.process(dir, cmd)
        else -> ProcessBuilder("/system/bin/sh", "-c", cmd).directory(dir)
    }
    try {
        val proc = pb.redirectErrorStream(true).start()
        val text = proc.inputStream.bufferedReader().use { it.readText() }
        val done = proc.waitFor()
        GitResult(done, text.take(30_000))
    } catch (e: Exception) {
        GitResult(-1, "Could not run git: ${e.message}\nInstall Linux & git first (Settings → Connections → Linux & terminal).")
    }
}

/** Source control view: status, diff, branch, commit, pull, push (with confirm), discard (with confirm). */
@Composable
fun GitScreen(c: AppContainer, projectId: String, onBack: () -> Unit, onReviewDiff: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var project by remember { mutableStateOf<ProjectEntity?>(null) }
    var out by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var remote by remember { mutableStateOf("") }
    var confirmPush by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var branchDialog by remember { mutableStateOf(false) }
    var branchName by remember { mutableStateOf("") }

    suspend fun run(cmd: String) {
        val p = project ?: return
        val r = runGitCommand(p.path, cmd)
        out = "$ $cmd\n${r.output}\n[exit ${r.exitCode}]"
    }

    LaunchedEffect(projectId) {
        project = c.db.projects().get(projectId) ?: c.defaultProject()
        run("git status --short --branch")
    }

    AppScaffold("Source control", onBack, actions = {
        TextButton(onClick = onReviewDiff) { Text("Review diffs") }
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            Text(project?.name ?: "Project", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                TextButton(onClick = { scope.launch { run("git status --short --branch") } }) { Text("Status") }
                TextButton(onClick = { scope.launch { run("git diff --stat && git diff -- . ':(exclude)*.lock' | head -200") } }) { Text("Diff") }
                TextButton(onClick = { scope.launch { run("git branch -a"); branchDialog = true } }) { Text("Branch") }
                TextButton(onClick = { scope.launch { run("git log --oneline -15") } }) { Text("Log") }
                TextButton(onClick = { scope.launch { run("git pull") } }) { Text("Pull") }
                TextButton(onClick = { confirmPush = true }) { Text("Push") }
                TextButton(onClick = { confirmDiscard = true }) { Text("Discard all", color = LocalExtra.current.danger) }
            }
            OutlinedTextField(message, { message = it }, label = { Text("Commit message") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            Row(Modifier.padding(horizontal = 12.dp)) {
                TextButton(
                    enabled = message.isNotBlank(),
                    onClick = {
                        val m = shellQuote(message.trim())
                        scope.launch { run("git add -A && git commit -m $m"); message = "" }
                    },
                ) { Text("Commit all") }
            }
            OutlinedTextField(remote, { remote = it }, label = { Text("Clone URL") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            Row(Modifier.padding(horizontal = 12.dp)) {
                TextButton(
                    enabled = remote.isNotBlank(),
                    onClick = {
                        val raw = remote.trim()
                        val name = raw.substringAfterLast('/').removeSuffix(".git").ifBlank { "repo" }
                        scope.launch { run("git clone ${shellQuote(raw)} ${shellQuote(name)}") }
                    },
                ) { Text("Clone here") }
            }
            Spacer(Modifier.height(8.dp))
            Text(out, fontFamily = Mono, fontSize = 12.sp, color = LocalExtra.current.codeText,
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp).horizontalScroll(rememberScrollState()).padding(16.dp))
        }
    }

    if (confirmPush) {
        ConfirmDialog(
            title = "Push to remote?",
            body = "Push committed changes from “${project?.name ?: "project"}” to the remote repository?",
            confirm = "Push",
            onConfirm = {
                confirmPush = false
                scope.launch { run("git push") }
            },
            onDismiss = { confirmPush = false },
        )
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = "Discard all uncommitted changes?",
            body = "This runs `git checkout -- .` and reverts tracked files in “${project?.name ?: "project"}”. This cannot be undone.",
            confirm = "Discard",
            destructive = true,
            onConfirm = {
                confirmDiscard = false
                scope.launch { run("git checkout -- .") }
            },
            onDismiss = { confirmDiscard = false },
        )
    }

    if (branchDialog) {
        AlertDialog(
            onDismissRequest = { branchDialog = false },
            title = { Text("Switch or create branch") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(branchName, { branchName = it }, label = { Text("Branch name") }, singleLine = true)
                    Text("Switches to an existing branch or creates a new one if needed.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = branchName.isNotBlank(),
                    onClick = {
                        val b = shellQuote(branchName.trim())
                        branchDialog = false
                        scope.launch { run("git checkout $b || git checkout -b $b"); branchName = "" }
                    },
                ) { Text("Switch / Create") }
            },
            dismissButton = { TextButton(onClick = { branchDialog = false }) { Text("Cancel") } },
        )
    }
}
