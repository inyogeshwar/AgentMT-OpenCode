package com.inyogeshwar.agentmt.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import com.inyogeshwar.agentmt.BuildConfig
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.Extra
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.core.linux.LinuxEnv
import com.inyogeshwar.agentmt.core.linux.ReverseEng
import com.inyogeshwar.agentmt.core.linux.SetupProgress
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.core.ui.Pill
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import com.inyogeshwar.agentmt.data.prefs.AppSettings
import com.inyogeshwar.agentmt.feature.linux.JobCard

/**
 * Settings → Reverse engineering: one-time install/update/remove of the optional REA and Craft Anything CLIs inside
 * Ubuntu Linux, engine choices, enable switches, progress, versions and doctor reports.
 */
@Composable
fun ReverseEngScreen(c: AppContainer, onBack: () -> Unit) {
    val s by c.settings.state.collectAsState()
    val snap by c.reverseEng.snapshot.collectAsState()
    val jobs by c.linuxJobs.jobs.collectAsState()
    val extra = LocalExtra.current
    var confirmRemoveRea by remember { mutableStateOf(false) }
    var confirmRemoveCraft by remember { mutableStateOf(false) }
    val supported = BuildConfig.FULL && runCatching { LinuxEnv.supported }.getOrDefault(false)
    LaunchedEffect(Unit) { c.reverseEng.refresh() }

    AppScaffold("Reverse engineering", onBack) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
        ) {
            snap.notice?.let { msg ->
                item {
                    Card {
                        Column(Modifier.padding(14.dp)) {
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { c.reverseEng.dismissNotice() }) { Text("Dismiss") }
                        }
                    }
                }
            }
            if (!supported) {
                item {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Not available in this build", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "REA and Craft Anything install inside AgentMT's Ubuntu Linux subsystem, which needs the full build " +
                                    "on a 64-bit ARM phone. They are optional and never installed automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                item {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Optional analysis CLIs inside Ubuntu Linux", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "One-time setup downloads from the internet. Progress keeps running if you leave this screen. " +
                                    "Setups and apt installs share one lock, so only one job runs at a time." +
                                    (snap.busy?.let { " Busy right now: $it." } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item { SectionLabel("REA · reverse engineering") }
                item { ReaCard(c, s, snap, extra, removing = { confirmRemoveRea = true }) }
                item { SectionLabel("Craft Anything · early alpha") }
                item { CraftCard(c, s, snap, extra, removing = { confirmRemoveCraft = true }) }
                val setupJobs = jobs.filter { it.title.startsWith("REA ") || it.title.startsWith("Craft ") }
                if (setupJobs.isNotEmpty()) {
                    item { SectionLabel("Setup logs") }
                    items(setupJobs.reversed(), key = { "rev-job-${it.id}" }) { j ->
                        JobCard(j, onDismiss = { c.linuxJobs.dismiss(j.id) })
                    }
                }
            }
            item { SectionLabel("Instabox cloud machines") }
            item { InstaboxCard(c, s, extra) }
        }
    }

    if (confirmRemoveRea) {
        ConfirmDialog(
            title = "Remove REA?",
            body = "Deletes the REA CLI, its JADX and Ghidra engines (including decompiler build output), extra tools it installed " +
                "and saved reports from Ubuntu. Other packages and your projects stay.",
            confirm = "Remove",
            destructive = true,
            onConfirm = { c.reverseEng.removeRea() },
            onDismiss = { confirmRemoveRea = false },
        )
    }
    if (confirmRemoveCraft) {
        ConfirmDialog(
            title = "Remove Craft Anything?",
            body = "Deletes the Craft Anything release and command from Ubuntu. REA and its shared engines stay installed. " +
                "Your own projects stay.",
            confirm = "Remove",
            destructive = true,
            onConfirm = { c.reverseEng.removeCraft() },
            onDismiss = { confirmRemoveCraft = false },
        )
    }
}

@Composable
private fun ReaCard(c: AppContainer, s: AppSettings, snap: ReverseEng.Snapshot, extra: Extra, removing: () -> Unit) {
    val p = snap.reaProgress
    val ready = snap.reaReady.isNotEmpty()
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Code, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("REA", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Reverse-engineering agent for APKs, native binaries, JavaScript/.NET apps, firmware and network captures — " +
                            "offline, with evidence and limits.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(p.running, ready, s.reaEnabled, p.failure != null, extra)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Enable REA for the agent", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "When off, rea_exec refuses to run even if REA is installed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.reaEnabled, onCheckedChange = { v -> c.settings.update { it.copy(reaEnabled = v) } })
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Engines to install", style = MaterialTheme.typography.titleSmall)
            EngineRow(
                "Android / APK engine (JADX headless)",
                "Decompiles APKs and DEX. Installed from a pinned, checksum-verified release.",
                s.reaJadx, enabled = !p.running,
            ) { v -> c.settings.update { it.copy(reaJadx = v) } }
            EngineRow(
                "Native binary engine (Ghidra)",
                "Disassembly and decompiler; building its native decompiler on a phone can take 10–30 minutes.",
                s.reaGhidra, enabled = !p.running,
            ) { v -> c.settings.update { it.copy(reaGhidra = v) } }
            EngineRow(
                "Extra analysis tools",
                "rizin, gdb, wabt, tshark, binwalk, apktool, adb, pwntools, mitmproxy, unblob (larger download).",
                s.reaExtras, enabled = !p.running,
            ) { v -> c.settings.update { it.copy(reaExtras = v) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!ready) {
                    Button(onClick = { c.reverseEng.installRea() }, enabled = !p.running && snap.busy == null) {
                        Text(if (p.failure != null) "Retry install" else "Install REA")
                    }
                } else {
                    OutlinedButton(onClick = { c.reverseEng.updateRea() }, enabled = !p.running && snap.busy == null) { Text("Update") }
                    TextButton(onClick = removing, enabled = !p.running && snap.busy == null) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            SetupState(p, snap.reaReady, snap.reaDoctor, extra)
        }
    }
}

@Composable
private fun CraftCard(c: AppContainer, s: AppSettings, snap: ReverseEng.Snapshot, extra: Extra, removing: () -> Unit) {
    val p = snap.craftProgress
    val ready = snap.craftReady.isNotEmpty()
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Extension, null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Craft Anything", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Studies how websites, apps, games, binaries, Android/APK, Electron/JavaScript and firmware work, " +
                            "and checks your own rebuild against the original. Early alpha.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                StatusPill(p.running, ready, s.craftEnabled, p.failure != null, extra)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Enable Craft Anything for the agent", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Clean-room mode is the default. `--deep` is only for software the user owns or may examine; " +
                            "mutating commands are blocked for the agent.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.craftEnabled, onCheckedChange = { v -> c.settings.update { it.copy(craftEnabled = v) } })
            }
            Text(
                "Installs the newest prebuilt Linux release for this phone's CPU. Deep studies reuse the Ghidra engine and Java " +
                    "from the REA install when present; other study modes work without them.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!ready) {
                    Button(onClick = { c.reverseEng.installCraft() }, enabled = !p.running && snap.busy == null) {
                        Text(if (p.failure != null) "Retry install" else "Install Craft Anything")
                    }
                } else {
                    OutlinedButton(onClick = { c.reverseEng.updateCraft() }, enabled = !p.running && snap.busy == null) { Text("Update") }
                    TextButton(onClick = removing, enabled = !p.running && snap.busy == null) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            SetupState(p, snap.craftReady, snap.craftDoctor, extra)
        }
    }
}

@Composable
private fun StatusPill(running: Boolean, ready: Boolean, enabled: Boolean, failed: Boolean, extra: Extra) {
    val (label, color) = when {
        running -> "Setting up" to extra.warning
        ready && enabled -> "Ready" to extra.success
        ready -> "Off" to extra.subtle
        failed -> "Failed" to extra.danger
        else -> "Not installed" to extra.subtle
    }
    Pill(label, color)
}

@Composable
private fun EngineRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SetupState(p: SetupProgress, ready: List<String>, doctor: String, extra: Extra) {
    var openDoc by remember { mutableStateOf(false) }
    if (p.running) {
        val label = if (p.total > 0 && p.step > 0) {
            "Step ${p.step}/${p.total}" + if (p.label.isNotBlank()) " · ${p.label}" else ""
        } else p.label.ifBlank { "Starting…" }
        Text(label, style = MaterialTheme.typography.bodySmall, color = extra.warning, fontWeight = FontWeight.Medium)
        if (p.total > 0 && p.step > 0) {
            LinearProgressIndicator({ (p.step.toFloat() / p.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Text(
            "Setup can take a while on a phone (downloads, Node, Ghidra). The full log stays in Setup logs below.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    p.warnings.forEach { w ->
        Text("Warning: $w", style = MaterialTheme.typography.bodySmall, color = extra.warning)
    }
    if (!p.running && p.failure != null) {
        Text("Last setup problem: ${p.failure}", style = MaterialTheme.typography.bodySmall, color = extra.danger)
    }
    if (ready.isNotEmpty()) {
        Column(
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ready.forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
    if (doctor.isNotBlank()) {
        TextButton(onClick = { openDoc = !openDoc }) {
            Text(if (openDoc) "Hide doctor report" else "Show doctor report")
        }
        if (openDoc) {
            Text(
                doctor.take(4000),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(12.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
            )
        }
    }
}

@Composable
private fun InstaboxCard(c: AppContainer, settings: AppSettings, extra: Extra) {
    val scope = rememberCoroutineScope()
    var ibList by remember(settings.instaboxConnections) { mutableStateOf(JSONArray(settings.instaboxConnections)) }
    var ibDefault by remember(settings.instaboxDefaultId) { mutableStateOf(settings.instaboxDefaultId) }
    var ibName by remember { mutableStateOf("") }
    var ibMachine by remember { mutableStateOf("") }
    var ibKey by remember { mutableStateOf("") }
    var ibBase by remember { mutableStateOf("https://api.instabox.sh/v1") }
    var ibTest by remember { mutableStateOf<String?>(null) }

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Remote build machines", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (ibList.length() > 0) Pill("${ibList.length()} Active", extra.success)
            }
            for (i in 0 until ibList.length()) {
                val o = ibList.getJSONObject(i)
                val id = o.optString("id")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(o.optString("name"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(o.optString("machine"), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (id == ibDefault) Pill("Default", MaterialTheme.colorScheme.primary)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (id != ibDefault) {
                            TextButton(onClick = {
                                c.settings.update { it.copy(instaboxDefaultId = id) }
                                ibDefault = id
                            }) { Text("Set default") }
                        }
                        TextButton(onClick = {
                            scope.launch {
                                ibTest = withContext(Dispatchers.IO) {
                                    val cfg = com.inyogeshwar.agentmt.agent.tools.Instabox.resolve(c.settings.state.value, c.vault, id)
                                    if (cfg == null) "Key missing." else com.inyogeshwar.agentmt.agent.tools.Instabox.ping(cfg)
                                }
                            }
                        }) { Text("Test") }
                        TextButton(onClick = {
                            c.vault.remove("instabox:$id")
                            val arr = JSONArray()
                            for (j in 0 until ibList.length()) if (j != i) arr.put(ibList.getJSONObject(j))
                            ibList = arr
                            c.settings.update { st -> st.copy(instaboxConnections = arr.toString(), instaboxDefaultId = if (ibDefault == id) "" else st.instaboxDefaultId) }
                            if (ibDefault == id) ibDefault = ""
                        }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            ibTest?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            OutlinedTextField(ibName, { ibName = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(ibMachine, { ibMachine = it }, label = { Text("Machine ID (m_...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(ibKey, { ibKey = it }, label = { Text("API key (ibk_...)") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(ibBase, { ibBase = it }, label = { Text("API base") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val name = ibName.trim().ifBlank { "Instabox ${ibList.length() + 1}" }
                val machine = ibMachine.trim()
                val key = ibKey.trim()
                if (machine.isBlank() || !key.startsWith("ibk_")) ibTest = "Enter a machine ID and ibk_ key."
                else {
                    val id = java.util.UUID.randomUUID().toString().take(8)
                    val o = JSONObject().put("id", id).put("name", name).put("machine", machine).put("base", ibBase.trim())
                    val arr = JSONArray(ibList.toString()).put(o)
                    c.vault.put("instabox:$id", key)
                    c.settings.update { st -> st.copy(instaboxConnections = arr.toString(), instaboxDefaultId = st.instaboxDefaultId.ifBlank { id }) }
                    ibList = arr
                    if (ibDefault.isBlank()) ibDefault = id
                    ibName = ""; ibMachine = ""; ibKey = ""; ibTest = "Added $name."
                }
            }) { Text("Save machine") }
        }
    }
}
