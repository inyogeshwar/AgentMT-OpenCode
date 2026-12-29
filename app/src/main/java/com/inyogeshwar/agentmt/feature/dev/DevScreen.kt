package com.inyogeshwar.agentmt.feature.dev

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.BuildConfig
import com.inyogeshwar.agentmt.agent.tools.BackgroundProcs
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.core.linux.ApkBuildKit
import com.inyogeshwar.agentmt.core.linux.LinuxEnv
import com.inyogeshwar.agentmt.core.linux.NativeEnv
import com.inyogeshwar.agentmt.core.linux.ToolSpecs
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.core.ui.Pill
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import com.inyogeshwar.agentmt.dev.DevProjects
import com.inyogeshwar.agentmt.feature.linux.JobCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Clean categorized Dev tools screen:
 * 1. Project selector
 * 2. Build, Run & Test actions (per detected stack)
 * 3. Toolchains status & one-tap install
 * 4. Build logs
 *
 * Plugins, skills, and analysis extensions (REA / Craft) do NOT live here — they live in Tools & Extensions.
 */
@Composable
fun DevScreen(
    c: AppContainer,
    projectId: String?,
    onBack: () -> Unit,
    onTerminal: () -> Unit,
    onLinux: () -> Unit,
    onOpenBrowser: (String) -> Unit = {},
) {
    val projects by remember { c.db.projects().observeAll() }.collectAsState(emptyList())
    var pid by rememberSaveable { mutableStateOf(projectId) }
    LaunchedEffect(projects) { if (pid == null || projects.none { it.id == pid }) pid = projects.firstOrNull()?.id }
    val project = projects.firstOrNull { it.id == pid }
    val dir = project?.let { File(it.path) }
    var refresh by remember { mutableIntStateOf(0) }
    var stacks by remember { mutableStateOf<List<DevProjects.Stack>>(emptyList()) }
    var present by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var runtimes by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var showCmds by remember { mutableStateOf(setOf<String>()) }
    var confirmDeleteRuntime by remember { mutableStateOf<String?>(null) }
    var confirmWipeAll by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    val linuxState by LinuxEnv.state.collectAsState()
    val jobs by c.linuxJobs.jobs.collectAsState()
    val termTabs by c.terminals.tabs.collectAsState()
    var bgRows by remember { mutableStateOf<List<RunningServerRow>>(emptyList()) }
    val extra = LocalExtra.current
    val native = NativeEnv.ready
    val linuxReady = native || linuxState is LinuxEnv.State.Ready
    val full = BuildConfig.FULL

    LaunchedEffect(Unit) {
        while (true) {
            bgRows = withContext(Dispatchers.IO) {
                BackgroundProcs.snapshot().map { b ->
                    val tail = BackgroundProcs.tail(b.id, 1200)
                    RunningServerRow(
                        id = b.id,
                        command = b.command,
                        cwd = b.cwd,
                        projectName = b.projectName,
                        alive = b.proc.isAlive,
                        port = BackgroundProcs.detectPort(b.command, tail),
                        tail = tail.trimEnd().lines().takeLast(2).joinToString("\n"),
                    )
                }
            }
            delay(1500)
        }
    }

    LaunchedEffect(dir?.path, refresh, linuxReady, jobs.count { !it.running }) {
        stacks = withContext(Dispatchers.IO) { dir?.let { runCatching { DevProjects.detect(it) }.getOrDefault(emptyList()) } ?: emptyList() }
        val allChecks = (stacks + listOfNotNull(
            if (stacks.none { it.id == "android" }) DevProjects.Stack("android", "Android", "SDK", null, null, null, DevProjects.ANDROID) else null,
            if (stacks.none { it.id == "flutter" }) DevProjects.Stack("flutter", "Flutter", "SDK", null, null, null, DevProjects.FLUTTER) else null,
            if (stacks.none { it.id == "node" }) DevProjects.Stack("node", "Node.js", "node", null, null, null, DevProjects.NODE) else null,
            if (stacks.none { it.id == "python" }) DevProjects.Stack("python", "Python", "python3", null, null, null, DevProjects.PYTHON) else null,
            if (stacks.none { it.id == "go" }) DevProjects.Stack("go", "Go", "go", null, null, null, DevProjects.GO) else null,
            if (stacks.none { it.id == "rust" }) DevProjects.Stack("rust", "Rust", "rustc", null, null, null, DevProjects.RUST) else null,
            if (stacks.none { it.id == "cmake" }) DevProjects.Stack("cmake", "C/C++", "gcc", null, null, null, DevProjects.CPP) else null,
            if (stacks.none { it.id == "godot" }) DevProjects.Stack("godot", "Godot", "godot", null, null, null, DevProjects.GODOT) else null,
        ))
        present = if (!linuxReady) emptyMap() else withContext(Dispatchers.IO) {
            runCatching {
                val workDir = dir ?: ctx.filesDir
                val proc = if (native) NativeEnv.process(workDir, DevProjects.checkScript(allChecks))
                else LinuxEnv.process(workDir, DevProjects.checkScript(allChecks))
                val out = proc.redirectErrorStream(true).start().let { pr ->
                    val s = pr.inputStream.bufferedReader().readText()
                    pr.waitFor()
                    s
                }
                DevProjects.parseCheck(out)
            }.getOrDefault(emptyMap())
        }
        runtimes = if (!linuxReady) emptyList() else withContext(Dispatchers.IO) {
            runCatching {
                val probe = """
                    check() {
                      if command -v "${'$'}2" >/dev/null 2>&1; then
                        v="${'$'}("${'$'}2" ${'$'}3 2>&1 | head -n 1 | cut -c1-48)"
                        echo "${'$'}1|${'$'}v"
                      fi
                    }
                    check "Python" python3 "--version"
                    check "pip" pip3 "--version"
                    check "Node.js" node "--version"
                    check "npm" npm "--version"
                    check "Git" git "--version"
                    check "FFmpeg" ffmpeg "-version"
                    check "Java" java "-version"
                    check "Rust" rustc "--version"
                    check "Go" go "version"
                    check "GCC" gcc "--version"
                """.trimIndent()
                val workDir = dir ?: ctx.filesDir
                val proc = if (native) NativeEnv.process(workDir, probe)
                else LinuxEnv.process(workDir, probe)
                val out = proc.redirectErrorStream(true).start().let { pr ->
                    val s = pr.inputStream.bufferedReader().readText()
                    pr.waitFor()
                    s
                }
                out.lineSequence().mapNotNull { line ->
                    val idx = line.indexOf('|')
                    if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
                }.toList()
            }.getOrDefault(emptyList())
        }
    }

    fun runInTerminal(cmd: String) {
        val d = dir ?: return
        val tab = c.terminals.open(d, linux = linuxReady)
        val b = (cmd + "\n").toByteArray()
        tab.session.write(b, 0, b.size)
        onTerminal()
    }

    fun installToolchainSpec(t: DevProjects.Toolchain) {
        if (native) {
            val script = buildString {
                append(NativeEnv.pkgInstallScript(t.pkgs))
                if (t.script.isNotBlank()) append(t.script).append('\n')
                append("echo 'Toolchain ready: ${t.label}'\n")
            }
            c.linuxJobs.run("Toolchain: ${t.label}", script, native = true) { refresh++ }
        } else if (LinuxEnv.ready) {
            val distro = LinuxEnv.distro
            val pkgs = t.pkgs.trim()
            val pkgCmd = if (distro == com.inyogeshwar.agentmt.core.linux.Distro.Alpine) {
                "apk add --no-cache $pkgs"
            } else {
                "export DEBIAN_FRONTEND=noninteractive\napt-get update -y\napt-get install -y --no-install-recommends $pkgs"
            }
            val script = buildString {
                if (pkgs.isNotEmpty()) append(pkgCmd).append('\n')
                if (t.script.isNotBlank()) append(t.script).append('\n')
                append("echo 'Toolchain ready: ${t.label}'\n")
            }
            c.linuxJobs.run("Toolchain: ${t.label}", script, native = false) { refresh++ }
        } else {
            onLinux()
        }
    }

    fun installToolchain(s: DevProjects.Stack) = installToolchainSpec(s.toolchain)

    fun installKit(k: ToolSpecs.Kit) {
        val d = LinuxEnv.distro ?: return
        c.linuxJobs.run("Kit: ${k.title}", ToolSpecs.kitScript(k, d)) { refresh++ }
    }

    fun pkgForRuntime(tool: String): String = when (tool.lowercase()) {
        "python", "pip" -> "python"
        "node.js", "npm" -> "nodejs"
        "git" -> "git"
        "ffmpeg" -> "ffmpeg"
        "java" -> "openjdk-21"
        "rust" -> "rust"
        "go" -> "golang"
        "gcc" -> "clang"
        else -> tool.lowercase()
    }

    fun removeRuntime(tool: String) {
        val pkg = pkgForRuntime(tool)
        if (native) {
            val script = "apt-get remove -y $pkg || pkg uninstall -y $pkg || true\necho 'Removed $tool'\n"
            c.linuxJobs.run("Remove: $tool", script, native = true) { refresh++ }
        } else if (LinuxEnv.ready) {
            val script = "apt-get remove -y $pkg || apk del $pkg || true\necho 'Removed $tool'\n"
            c.linuxJobs.run("Remove: $tool", script) { refresh++ }
        }
    }

    AppScaffold("Dev tools", onBack, actions = {
        IconButton(onClick = { refresh++ }) { Icon(Icons.Outlined.Refresh, "Detect again") }
    }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item { SectionLabel("Project") }
            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    projects.forEach { p -> FilterChip(p.id == pid, { pid = p.id }, label = { Text(p.name) }) }
                }
            }
            if (project != null) {
                item {
                    Card {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Folder path", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    project.path.replace("/storage/emulated/0", "Internal storage"),
                                    fontFamily = Mono,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                )
                            }
                            TextButton(onClick = {
                                clip.setText(androidx.compose.ui.text.AnnotatedString(project.path))
                                android.widget.Toast.makeText(ctx, "Path copied", android.widget.Toast.LENGTH_SHORT).show()
                            }) { Text("Copy") }
                        }
                    }
                }
            }
            val runningBg = bgRows.filter { it.alive }
            val runningTerms = termTabs.count { it.session.isRunning }
            if (bgRows.isNotEmpty() || runningTerms > 0) {
                item { SectionLabel("Running servers & shells (${runningBg.size} server${if (runningBg.size == 1) "" else "s"} · $runningTerms shell${if (runningTerms == 1) "" else "s"})") }
                item {
                    Card {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (runningBg.size > 1) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${runningBg.size} background servers running", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { scope.launch(Dispatchers.IO) { BackgroundProcs.stopAll() } }) {
                                        Text("Stop all", color = extra.danger)
                                    }
                                }
                            }
                            bgRows.forEachIndexed { i, s ->
                                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(s.command, fontFamily = Mono, fontSize = 12.sp, maxLines = 1)
                                            val meta = listOfNotNull(
                                                s.projectName.takeIf { it.isNotBlank() },
                                                s.port?.let { "localhost:$it" },
                                                if (s.alive) "Running" else "Exited",
                                            ).joinToString(" · ")
                                            Text(meta, style = MaterialTheme.typography.labelSmall, color = if (s.alive) extra.success else extra.subtle)
                                            if (s.cwd.isNotBlank()) {
                                                Text(s.cwd.replace("/storage/emulated/0", "Internal storage"), fontFamily = Mono, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                            }
                                        }
                                        if (s.alive && s.port != null) {
                                            TextButton(onClick = { onOpenBrowser("http://localhost:${s.port}") }) { Text("Open") }
                                        }
                                        if (s.alive) {
                                            TextButton(onClick = { scope.launch(Dispatchers.IO) { BackgroundProcs.stop(s.id) } }) {
                                                Text("Stop", color = extra.danger)
                                            }
                                        }
                                    }
                                    if (s.tail.isNotBlank()) {
                                        Text(s.tail, fontFamily = Mono, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                    }
                                }
                            }
                            if (bgRows.isNotEmpty() && runningBg.isEmpty()) {
                                TextButton(onClick = { scope.launch(Dispatchers.IO) { BackgroundProcs.clearExited() } }) {
                                    Text("Clear exited tasks")
                                }
                            }
                            if (runningTerms > 0) {
                                if (bgRows.isNotEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("$runningTerms active terminal session${if (runningTerms == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    TextButton(onClick = onTerminal) { Text("View") }
                                }
                            }
                        }
                    }
                }
            }
            if (runtimes.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                            SectionLabel("Installed runtimes (${runtimes.size})")
                        }
                        TextButton(onClick = { confirmWipeAll = true }) {
                            Icon(Icons.Outlined.Delete, null, Modifier.size(15.dp), tint = extra.danger)
                            Spacer(Modifier.width(4.dp))
                            Text("Delete all", color = extra.danger)
                        }
                    }
                }
                item {
                    Card {
                        runtimes.forEachIndexed { i, (tool, ver) ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            Row(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(tool, style = MaterialTheme.typography.bodyLarge)
                                    Text(ver, fontFamily = Mono, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                Pill("Active", extra.success)
                                IconButton(onClick = { confirmDeleteRuntime = tool }) {
                                    Icon(Icons.Outlined.Delete, "Remove $tool", Modifier.size(18.dp), tint = extra.danger)
                                }
                            }
                        }
                    }
                }
            }

            if (!full) {
                item {
                    Card {
                        Text(
                            "On-device builds require AgentMT Linux (available in the full release build). You can still edit files or build on a paired PC or VPS.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else if (!linuxReady) {
                item {
                    Card(onClick = onLinux) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Linux runtime required", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Install AgentMT Linux to enable local toolchains, builds and tests. Tap to open Linux & terminal.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (project != null && stacks.isEmpty()) {
                item { SectionLabel("Detected stack") }
                item {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("No build files found", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Looked for Gradle, Flutter, package.json, Python, CMake/Make, Cargo, go.mod and Godot in ${project.name}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(onClick = { runInTerminal("ls -la") }, enabled = full) {
                                Icon(Icons.Outlined.Terminal, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open terminal here")
                            }
                        }
                    }
                }
            }

            if (stacks.isNotEmpty()) {
                item { SectionLabel("Build, run & test") }
                items(stacks, key = { "act-${it.id}" }) { s ->
                    val expanded = s.id in showCmds
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.label, style = MaterialTheme.typography.titleMedium)
                                    Text("Detected via ${s.evidence}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = {
                                    showCmds = if (expanded) showCmds - s.id else showCmds + s.id
                                }) { Text(if (expanded) "Hide cmds" else "Commands") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                s.build?.let { cmd ->
                                    Button(onClick = { runInTerminal(cmd) }, enabled = full && linuxReady) {
                                        Icon(Icons.Outlined.Build, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Build")
                                    }
                                }
                                s.run?.let { cmd ->
                                    FilledTonalButton(onClick = { runInTerminal(cmd) }, enabled = full && linuxReady) {
                                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Run")
                                    }
                                }
                                s.test?.let { cmd ->
                                    OutlinedButton(onClick = { runInTerminal(cmd) }, enabled = full && linuxReady) {
                                        Icon(Icons.Outlined.BugReport, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Test")
                                    }
                                }
                            }
                            if (expanded) {
                                Text(
                                    listOfNotNull(
                                        s.build?.let { "build: $it" },
                                        s.run?.let { "run:   $it" },
                                        s.test?.let { "test:  $it" },
                                    ).joinToString("\n"),
                                    fontFamily = Mono,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                item { SectionLabel("Detected toolchains") }
                item {
                    Card {
                        stacks.forEachIndexed { i, s ->
                            val have = present[s.id]
                            val installing = jobs.any { it.running && it.title == "Toolchain: ${s.toolchain.label}" }
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.toolchain.label, style = MaterialTheme.typography.bodyLarge)
                                    if (s.toolchain.note.isNotBlank() && have != true) {
                                        Text(s.toolchain.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                when {
                                    installing -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    have == true -> Pill("Active", extra.success)
                                    linuxReady -> FilledTonalButton(onClick = { installToolchain(s) }) {
                                        Icon(Icons.Outlined.Download, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Install")
                                    }
                                    else -> Pill("Missing", extra.subtle)
                                }
                            }
                        }
                    }
                }
            }

            if (full) {
                val detectedIds = stacks.map { it.id }.toSet()
                val runtimeNames = runtimes.map { it.first.lowercase() }.toSet()
                val quickToolchains = listOf(
                    "android" to DevProjects.ANDROID,
                    "flutter" to DevProjects.FLUTTER,
                    "node" to DevProjects.NODE,
                    "python" to DevProjects.PYTHON,
                    "go" to DevProjects.GO,
                    "rust" to DevProjects.RUST,
                    "cmake" to DevProjects.CPP,
                    "godot" to DevProjects.GODOT,
                ).filterNot { (id, _) -> id in detectedIds }
                if (quickToolchains.isNotEmpty()) {
                    item { SectionLabel("Stack toolchains") }
                    item {
                        Card {
                            quickToolchains.forEachIndexed { i, (id, t) ->
                                val have = present[id] == true ||
                                    (id == "android" && ApkBuildKit.ready()) ||
                                    (id == "python" && "python" in runtimeNames) ||
                                    (id == "node" && "node.js" in runtimeNames) ||
                                    (id == "go" && "go" in runtimeNames) ||
                                    (id == "rust" && "rust" in runtimeNames) ||
                                    (id == "cmake" && "gcc" in runtimeNames)
                                val installing = jobs.any { it.running && it.title == "Toolchain: ${t.label}" }
                                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    StackBadge(id)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(t.label, style = MaterialTheme.typography.bodyLarge)
                                        if (t.note.isNotBlank() && !have) {
                                            Text(t.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    when {
                                        installing -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                        have -> Pill("Active", extra.success)
                                        linuxReady -> FilledTonalButton(onClick = { installToolchainSpec(t) }) {
                                            Icon(Icons.Outlined.Download, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Install")
                                        }
                                        else -> OutlinedButton(onClick = onLinux) { Text("Setup") }
                                    }
                                }
                            }
                        }
                    }
                }

                // Group all 15 full-stack kits cleanly inside compact category cards instead of 15 separate loose cards.
                if (LinuxEnv.ready) {
                    val groupedKits = listOf(
                        "Languages & Build Kits" to ToolSpecs.KITS.filter {
                            it.title.startsWith("Full-Stack") || it.title.startsWith("Python") ||
                                it.title.startsWith("Android") || it.title.startsWith("Go") ||
                                it.title.startsWith("Rust") || it.title.startsWith("C / C++") ||
                                it.title.startsWith("Godot") || it.title.startsWith("Web dev")
                        },
                        "Cloud & Dev CLIs" to ToolSpecs.KITS.filter {
                            it.title.startsWith("GitHub") || it.title.startsWith("Firebase") ||
                                it.title.startsWith("Supabase") || it.title.startsWith("Vercel")
                        },
                        "Media, Motion & Tools" to ToolSpecs.KITS.filter {
                            it.title.startsWith("Media") || it.title.startsWith("Motion") ||
                                it.title.startsWith("Reverse")
                        },
                    ).filter { it.second.isNotEmpty() }

                    groupedKits.forEach { (sectionTitle, sectionKits) ->
                        item(key = "sec-$sectionTitle") { SectionLabel(sectionTitle) }
                        item(key = "card-$sectionTitle") {
                            Card {
                                sectionKits.forEachIndexed { idx, k ->
                                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    val installing = jobs.any { it.running && it.title == "Kit: ${k.title}" }
                                    val readyKit = k.title == "Android APK Build Kit" && ApkBuildKit.ready()
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        StackBadge(k.title)
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(k.title, style = MaterialTheme.typography.titleSmall)
                                            Text(k.about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        when {
                                            installing -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                            readyKit -> Pill("Active", extra.success)
                                            else -> FilledTonalButton(onClick = { installKit(k) }) {
                                                Icon(Icons.Outlined.Download, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Install")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item { SectionLabel("Full-stack kits (Ubuntu / Alpine Linux)") }
                    item {
                        Card(onClick = onLinux) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Install Ubuntu or Alpine for one-tap full-stack kits", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Unlocks all ${ToolSpecs.KITS.size} kits: Full-Stack Web (Node 22 + pnpm), Android APK Build Kit, Python/FastAPI (uv), Go, Rust, C/C++, Godot 4, Firebase, Supabase, Vercel & GitHub CLIs. Tap to open Linux & terminal.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            val devJobs = jobs.filter { it.title.startsWith("Toolchain: ") || it.title.startsWith("Kit: ") || it.title.startsWith("Remove: ") }
            if (devJobs.isNotEmpty()) {
                item { SectionLabel("Build logs") }
                items(devJobs.reversed(), key = { "job-${it.id}" }) { j ->
                    JobCard(j, onDismiss = { c.linuxJobs.dismiss(j.id) })
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    confirmDeleteRuntime?.let { tool ->
        ConfirmDialog(
            title = "Remove $tool?",
            body = "Uninstalls $tool (${pkgForRuntime(tool)}) from your Linux runtime. Your project files stay safe.",
            confirm = "Remove",
            destructive = true,
            onConfirm = { confirmDeleteRuntime = null; removeRuntime(tool) },
            onDismiss = { confirmDeleteRuntime = null },
        )
    }
    if (confirmWipeAll) {
        ConfirmDialog(
            title = "Delete all installed runtimes & packages?",
            body = "Removes the entire AgentMT Linux runtime prefix and all downloaded packages in one click. Your project files and home folder stay safe.",
            confirm = "Delete all",
            destructive = true,
            onConfirm = {
                confirmWipeAll = false
                scope.launch(Dispatchers.IO) {
                    if (native) NativeEnv.remove()
                    withContext(Dispatchers.Main) { refresh++ }
                }
            },
            onDismiss = { confirmWipeAll = false },
        )
    }
}

private data class RunningServerRow(
    val id: Int,
    val command: String,
    val cwd: String,
    val projectName: String,
    val alive: Boolean,
    val port: Int?,
    val tail: String,
)

@Composable
private fun StackBadge(key: String) {
    val k = key.lowercase()
    val (label, tint) = when {
        "android" in k -> "AK" to androidx.compose.ui.graphics.Color(0xFF3DDC84)
        "flutter" in k -> "FL" to androidx.compose.ui.graphics.Color(0xFF42A5F5)
        "node" in k || "full-stack" in k || "web dev" in k -> "JS" to androidx.compose.ui.graphics.Color(0xFF68A063)
        "python" in k -> "PY" to androidx.compose.ui.graphics.Color(0xFF3776AB)
        "go" in k && "godot" !in k -> "GO" to androidx.compose.ui.graphics.Color(0xFF00ADD8)
        "rust" in k -> "RS" to androidx.compose.ui.graphics.Color(0xFFDEA584)
        "cmake" in k || "c / c++" in k || "c++" in k -> "C+" to androidx.compose.ui.graphics.Color(0xFF659AD2)
        "godot" in k -> "GD" to androidx.compose.ui.graphics.Color(0xFF478CBF)
        "github" in k -> "GH" to androidx.compose.ui.graphics.Color(0xFF94A3B8)
        "firebase" in k -> "FB" to androidx.compose.ui.graphics.Color(0xFFFFCA28)
        "supabase" in k -> "SB" to androidx.compose.ui.graphics.Color(0xFF3ECF8E)
        "vercel" in k -> "VC" to androidx.compose.ui.graphics.Color(0xFFA1A1AA)
        "motion" in k -> "MG" to androidx.compose.ui.graphics.Color(0xFFF472B6)
        "media" in k -> "FF" to androidx.compose.ui.graphics.Color(0xFF34D399)
        "reverse" in k -> "RE" to androidx.compose.ui.graphics.Color(0xFFFB7185)
        else -> key.take(2).uppercase() to MaterialTheme.colorScheme.primary
    }
    androidx.compose.foundation.layout.Box(
        Modifier
            .size(34.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(0.7.dp, tint.copy(alpha = 0.30f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontFamily = Mono,
            fontSize = 11.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = tint,
        )
    }
}
