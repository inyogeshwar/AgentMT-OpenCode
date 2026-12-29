package com.inyogeshwar.agentmt.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.agent.secrets.SecretGuard
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import com.inyogeshwar.agentmt.desktop.DesktopContainer
import com.inyogeshwar.agentmt.desktop.Platform
import com.inyogeshwar.agentmt.dev.DevProjects
import com.inyogeshwar.agentmt.diag.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The desktop terminal panel's state: one command at a time, output masked as it streams in. */
private class TerminalRun {
    val lines = mutableStateListOf<String>()
    var command by mutableStateOf<String?>(null)
    var running by mutableStateOf(false)
    var exit by mutableStateOf<Int?>(null)
    var proc: Process? = null
    var job: Job? = null

    fun stop() {
        proc?.let { p -> runCatching { p.descendants().forEach { it.destroyForcibly() }; p.destroyForcibly() } }
        job?.cancel()
        running = false
    }
}

/**
 * Dev: what kind of project the open folder is (shared detection from :core) and one-click Build / Run / Test that run
 * in the user's own shell, with the output in a terminal panel below. Nothing runs until a button is pressed.
 */
@Composable
fun DevScreen(c: DesktopContainer, project: ProjectEntity?) {
    val x = LocalExtra.current
    val scope = rememberCoroutineScope()
    val dir = project?.path?.let { File(it) }
    var stacks by remember { mutableStateOf<List<DevProjects.Stack>>(emptyList()) }
    var tools by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var scanned by remember { mutableStateOf(false) }
    val term = remember(project?.id) { TerminalRun() }
    DisposableEffect(project?.id) { onDispose { term.stop() } }

    fun scan() {
        scope.launch {
            scanned = false
            stacks = withContext(Dispatchers.IO) { dir?.let { runCatching { DevProjects.detect(it) }.getOrDefault(emptyList()) } ?: emptyList() }
            // The toolchain checks are POSIX shell tests; Windows shows the buttons without a check.
            tools = if (stacks.isEmpty() || Platform.isWindows || dir == null) emptyMap() else withContext(Dispatchers.IO) {
                runCatching {
                    val p = Platform.shell(dir, DevProjects.checkScript(stacks)).redirectErrorStream(true).start()
                    val out = p.inputStream.bufferedReader().readText()
                    p.waitFor()
                    DevProjects.parseCheck(out)
                }.getOrDefault(emptyMap())
            }
            scanned = true
        }
    }
    LaunchedEffect(project?.id) { scan() }

    fun run(label: String, command: String) {
        val d = dir ?: return
        term.stop()
        term.lines.clear(); term.exit = null
        val cmd = desktopCommand(command)
        term.command = cmd; term.running = true
        AppLog.info("dev", "$label: $cmd")
        term.job = scope.launch {
            val code = withContext(Dispatchers.IO) {
                runCatching {
                    val p = Platform.shell(d, cmd).redirectErrorStream(true).start()
                    term.proc = p
                    p.inputStream.bufferedReader().useLines { seq ->
                        seq.forEach { line ->
                            val safe = SecretGuard.mask(line, c.vault).orEmpty()
                            withContext(Dispatchers.Main) {
                                term.lines.add(safe)
                                if (term.lines.size > MAX_LINES) term.lines.removeRange(0, term.lines.size - MAX_LINES)
                            }
                        }
                    }
                    p.waitFor()
                }.getOrElse { e -> withContext(Dispatchers.Main) { term.lines.add("Could not start ${Platform.shellName}: ${e.message ?: e.javaClass.simpleName}") }; -1 }
            }
            term.exit = code; term.running = false; term.proc = null
            AppLog.add(if (code == 0) AppLog.Level.Info else AppLog.Level.Warn, "dev", "$label finished with exit $code")
        }
    }

    Page("Dev", if (dir == null) "Open a project folder to build, run and test it." else "Build, run and test ${project.name} in your own shell (${Platform.shellName}).",
        actions = { OutlinedButton(onClick = ::scan) { Icon(Icons.Outlined.Refresh, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Detect again") } }) {
        if (dir == null) return@Page
        if (scanned && stacks.isEmpty()) Card {
            Text("No known project type here", fontWeight = FontWeight.SemiBold)
            Text("Looked for Gradle/Android, Node (package.json), Python, CMake/Make, Rust, Go, Flutter and Godot files in ${dir.path}.", color = x.subtle,
                style = MaterialTheme.typography.bodySmall)
        }
        stacks.forEach { s ->
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.label, fontWeight = FontWeight.SemiBold)
                        Text("Found ${s.evidence}" + when (tools[s.id]) { true -> " · ${s.toolchain.label} ready"; false -> " · ${s.toolchain.label} not found on PATH"; null -> "" },
                            color = if (tools[s.id] == false) MaterialTheme.colorScheme.error else x.subtle, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row {
                    s.build?.let { cmd -> Button(onClick = { run("Build ${s.label}", cmd) }, enabled = !term.running) { Icon(Icons.Outlined.Build, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Build") }; Spacer(Modifier.width(8.dp)) }
                    s.run?.let { cmd -> OutlinedButton(onClick = { run("Run ${s.label}", cmd) }, enabled = !term.running) { Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Run") }; Spacer(Modifier.width(8.dp)) }
                    s.test?.let { cmd -> OutlinedButton(onClick = { run("Test ${s.label}", cmd) }, enabled = !term.running) { Icon(Icons.Outlined.Science, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Test") } }
                }
            }
        }
        if (term.command != null) Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Terminal", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(when { term.running -> "running"; term.exit == 0 -> "exit 0"; term.exit != null -> "exit ${term.exit}"; else -> "" },
                    color = if (term.exit != null && term.exit != 0) MaterialTheme.colorScheme.error else x.subtle, style = MaterialTheme.typography.labelSmall)
                if (term.running) TextButton(onClick = { term.stop(); term.lines.add("^C stopped") }) { Icon(Icons.Outlined.Stop, null, Modifier.size(16.dp)); Text("Stop") }
            }
            Text((if (Platform.isWindows) "PS> " else "$ ") + term.command, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = x.subtle)
            val vs = rememberScrollState()
            LaunchedEffect(term.lines.size) { vs.scrollTo(vs.maxValue) }
            Box(Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 420.dp).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(10.dp)) {
                SelectionContainer {
                    Column(Modifier.verticalScroll(vs).horizontalScroll(rememberScrollState())) {
                        Text(term.lines.joinToString("\n").ifEmpty { if (term.running) "…" else "(no output)" }, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}

private const val MAX_LINES = 4000

/**
 * DevProjects writes POSIX commands; on Windows the Gradle wrapper is gradlew.bat and `sh` is not there. `&&` needs
 * PowerShell 7 (pwsh), which Platform prefers when installed.
 */
internal fun desktopCommand(cmd: String): String =
    if (!Platform.isWindows) cmd else cmd.replace("sh ./gradlew", ".\\gradlew.bat")
