package com.inyogeshwar.agentmt.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.agent.mcp.McpClient
import com.inyogeshwar.agentmt.agent.modelList
import com.inyogeshwar.agentmt.agent.routing.ProfileCandidate
import com.inyogeshwar.agentmt.agent.routing.encodeCandidates
import com.inyogeshwar.agentmt.agent.routing.parseCandidates
import com.inyogeshwar.agentmt.agent.skills.Skill
import com.inyogeshwar.agentmt.agent.skills.SkillStore
import com.inyogeshwar.agentmt.data.db.McpServerEntity
import com.inyogeshwar.agentmt.data.db.RoutingProfileEntity
import com.inyogeshwar.agentmt.data.db.RuleEntity
import com.inyogeshwar.agentmt.data.prefs.ApprovalMode
import com.inyogeshwar.agentmt.data.prefs.ThemeMode
import com.inyogeshwar.agentmt.desktop.DESKTOP_VERSION
import com.inyogeshwar.agentmt.desktop.DesktopContainer
import com.inyogeshwar.agentmt.desktop.Platform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

// ---------------- Routing & fallback ----------------

@Composable
fun RoutingScreen(c: DesktopContainer) {
    val x = LocalExtra.current
    val scope = rememberCoroutineScope()
    val profiles by remember { c.db.routing().observeAll() }.collectAsState(emptyList())
    val providers by remember { c.db.providers().observeAll() }.collectAsState(emptyList())
    val s by c.settings.state.collectAsState()
    Page("Routing & fallback", "A profile is an ordered list of models. In fallback mode the next one answers when a model fails, is rate limited or out of credit.",
        actions = { Button(onClick = { scope.launch {
            c.db.routing().upsert(RoutingProfileEntity(UUID.randomUUID().toString(), "Profile ${profiles.size + 1}", "fallback", "[]", System.currentTimeMillis()))
        } }) { Text("New profile") } }) {
        Card {
            SwitchRow("Rotate keys", "On a rate limit, try the provider's other keys before moving on.", s.rotateKeys) { v -> c.settings.update { it.copy(rotateKeys = v) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Attempts per step", Modifier.weight(1f))
                listOf(1, 2, 4, 6, 8).forEach { n -> RadioButton(s.maxAttempts == n, { c.settings.update { it.copy(maxAttempts = n) } }); Text("$n"); Spacer(Modifier.width(6.dp)) }
            }
            ProfileChooser("Default for new chats", profiles, s.defaultProfileId) { id -> c.settings.update { it.copy(defaultProfileId = id) } }
            ProfileChooser("Fallback after a pinned model", profiles, s.fallbackProfileId) { id -> c.settings.update { it.copy(fallbackProfileId = id) } }
        }
        profiles.forEach { pr ->
            val cands = parseCandidates(pr.candidatesJson)
            var name by remember(pr.id) { mutableStateOf(pr.name) }
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(name, { name = it }, Modifier.weight(1f), singleLine = true, label = { Text("Name") })
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { scope.launch { c.db.routing().upsert(pr.copy(name = name.trim().ifEmpty { pr.name })) } }) { Text("Rename") }
                    TextButton(onClick = { scope.launch {
                        c.db.routing().delete(pr.id)
                        c.settings.update { it.copy(defaultProfileId = it.defaultProfileId.takeIf { d -> d != pr.id },
                            fallbackProfileId = it.fallbackProfileId.takeIf { f -> f != pr.id }) }
                    } }) { Text("Delete", color = x.danger) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(pr.mode == "fallback", { scope.launch { c.db.routing().upsert(pr.copy(mode = "fallback")) } }); Text("Fallback (try in order)")
                    Spacer(Modifier.width(12.dp))
                    RadioButton(pr.mode == "pinned", { scope.launch { c.db.routing().upsert(pr.copy(mode = "pinned")) } }); Text("Pinned (first only)")
                }
                cands.forEachIndexed { i, cand ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}.", Modifier.width(28.dp), color = x.subtle)
                        Text("${providers.firstOrNull { it.id == cand.providerId }?.name ?: cand.providerId} · ${cand.model}", Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                        TextButton(enabled = i > 0, onClick = { scope.launch {
                            val l = cands.toMutableList(); l.add(i - 1, l.removeAt(i)); c.db.routing().upsert(pr.copy(candidatesJson = encodeCandidates(l)))
                        } }) { Text("Up") }
                        TextButton(onClick = { scope.launch {
                            c.db.routing().upsert(pr.copy(candidatesJson = encodeCandidates(cands.filterIndexed { j, _ -> j != i })))
                        } }) { Text("Remove", color = x.danger) }
                    }
                }
                var open by remember(pr.id) { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { open = true }) { Text("Add model") }
                    DropdownMenu(open, { open = false }, modifier = Modifier.heightIn(max = 460.dp)) {
                        providers.forEach { p -> p.modelList().take(60).forEach { m ->
                            DropdownMenuItem(text = { Text("${p.name} · $m") }, onClick = {
                                open = false
                                scope.launch { c.db.routing().upsert(pr.copy(candidatesJson = encodeCandidates(cands + ProfileCandidate(p.id, m, null)))) }
                            })
                        } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileChooser(label: String, profiles: List<RoutingProfileEntity>, selected: String?, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { open = true }) { Text(profiles.firstOrNull { it.id == selected }?.name ?: "None") }
            DropdownMenu(open, { open = false }) {
                DropdownMenuItem(text = { Text("None") }, onClick = { open = false; onPick(null) })
                profiles.forEach { p -> DropdownMenuItem(text = { Text(p.name) }, onClick = { open = false; onPick(p.id) }) }
            }
        }
    }
}

// ---------------- Approvals & rules ----------------

@Composable
fun ApprovalsScreen(c: DesktopContainer) {
    val x = LocalExtra.current
    val scope = rememberCoroutineScope()
    val s by c.settings.state.collectAsState()
    val rules by remember { c.db.rules().observeAll() }.collectAsState(emptyList())
    var tool by remember { mutableStateOf("run_command") }
    var pattern by remember { mutableStateOf("") }
    var action by remember { mutableStateOf("allow") }
    var toolMenu by remember { mutableStateOf(false) }
    Page("Approvals & rules", "What the agent may do without asking. Rules are checked top to bottom before the default; deny rules always win.") {
        Card {
            SectionLabel("Default")
            ApprovalMode.entries.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(s.approvalMode == m, { c.settings.update { it.copy(approvalMode = m) } })
                    Column { Text(m.label); Text(m.desc, style = MaterialTheme.typography.bodySmall, color = x.subtle) }
                }
            }
        }
        Card {
            SectionLabel("Rules")
            if (rules.isEmpty()) Text("No rules yet. \"Always allow\" on an approval adds one here.", color = x.subtle)
            rules.forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.action.uppercase(), Modifier.width(64.dp), color = when (r.action) { "allow" -> x.success; "deny" -> x.danger; else -> x.warning },
                        style = MaterialTheme.typography.labelMedium)
                    Text(r.tool, Modifier.width(160.dp), fontFamily = FontFamily.Monospace)
                    Text(r.pattern.ifBlank { "*" }, Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                    TextButton(onClick = { scope.launch { c.db.rules().delete(r) } }) { Text("Remove", color = x.danger) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { toolMenu = true }) { Text(tool) }
                    DropdownMenu(toolMenu, { toolMenu = false }, modifier = Modifier.heightIn(max = 420.dp)) {
                        (listOf("*") + c.engine.builtinTools.map { it.name } + c.engine.extraTools.map { it.name }).forEach { t ->
                            DropdownMenuItem(text = { Text(if (t == "*") "Any tool" else t) }, onClick = { tool = t; toolMenu = false })
                        }
                    }
                }
                OutlinedTextField(pattern, { pattern = it }, Modifier.weight(1f), singleLine = true, label = { Text("Pattern (glob, e.g. git *)") })
                listOf("allow", "ask", "deny").forEach { a -> RadioButton(action == a, { action = a }); Text(a) }
                Button(onClick = { scope.launch {
                    c.db.rules().insert(RuleEntity(tool = tool, pattern = pattern.trim(), action = action, sortOrder = c.db.rules().maxOrder() + 1,
                        createdAt = System.currentTimeMillis()))
                    pattern = ""
                } }) { Text("Add") }
            }
        }
        Card {
            SectionLabel("Tool selection")
            Text("ToolGate sends the model only the tools a message needs (file tools, run_command, web, MCP), so small talk stays fast and cheap. " +
                "Plan mode allows read-only tools only.", color = x.subtle, style = MaterialTheme.typography.bodySmall)
            Text("Built-in tools: " + c.engine.builtinTools.joinToString { it.name }, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ---------------- MCP ----------------

@Composable
fun McpScreen(c: DesktopContainer) {
    val x = LocalExtra.current
    val scope = rememberCoroutineScope()
    val servers by remember { c.db.mcp().observeAll() }.collectAsState(emptyList())
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    val results = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    Page("MCP servers", "Remote servers (https URL) or local ones started with your shell: write `stdio: npx -y @modelcontextprotocol/server-filesystem ~/code`.") {
        servers.forEach { srv ->
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(srv.name, fontWeight = FontWeight.SemiBold)
                        Text(srv.url, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = x.subtle)
                        (results[srv.id] ?: srv.lastStatus)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (it == "ok" || it.startsWith("OK")) x.success else x.warning) }
                    }
                    TextButton(onClick = {
                        results[srv.id] = "Testing…"
                        scope.launch {
                            results[srv.id] = withContext(Dispatchers.IO) {
                                runCatching { McpClient(srv.url, c.vault.get("mcp:${srv.id}"), emptyMap()).listTools().let { "OK · ${it.size} tools: " + it.take(8).joinToString { t -> t.name } } }
                                    .getOrElse { "Failed: ${it.message}" }
                            }
                        }
                    }) { Text("Test") }
                    Switch(srv.enabled, { v -> scope.launch { c.db.mcp().upsert(srv.copy(enabled = v)) } })
                    TextButton(onClick = { scope.launch { c.db.mcp().delete(srv.id); c.vault.remove("mcp:${srv.id}") } }) { Text("Remove", color = x.danger) }
                }
            }
        }
        Card {
            SectionLabel("Add a server")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.width(180.dp), singleLine = true, label = { Text("Name") })
                OutlinedTextField(url, { url = it }, Modifier.weight(1f), singleLine = true, label = { Text("URL or stdio: command") })
            }
            OutlinedTextField(token, { token = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Bearer token (optional)") },
                visualTransformation = PasswordVisualTransformation())
            Button(enabled = name.isNotBlank() && url.isNotBlank(), onClick = {
                val id = UUID.randomUUID().toString()
                val t = token.trim()
                scope.launch {
                    if (t.isNotEmpty()) c.vault.put("mcp:$id", t)
                    c.db.mcp().upsert(McpServerEntity(id, name.trim(), url.trim(), createdAt = System.currentTimeMillis()))
                    name = ""; url = ""; token = ""
                }
            }) { Text("Add server") }
        }
    }
}

// ---------------- Skills ----------------

@Composable
fun SkillsScreen(c: DesktopContainer) {
    val x = LocalExtra.current
    val s by c.settings.state.collectAsState()
    var list by remember { mutableStateOf<List<Skill>>(emptyList()) }
    var refresh by remember { mutableStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Skill?>(null) }
    LaunchedEffect(refresh) { list = withContext(Dispatchers.IO) { c.skills.all() } }
    Page("Skills", "Folders with a SKILL.md, the format of Claude Code and anthropics/skills. Yours live in ${c.skills.userDir.path}; " +
        "projects can add .agentmt/skills or .claude/skills.",
        actions = {
            OutlinedButton(onClick = { runCatching { java.awt.Desktop.getDesktop().open(c.skills.userDir) } }) { Text("Open folder") }
            OutlinedButton(onClick = { refresh++ }) { Text("Reload") }
            Button(onClick = { creating = true }) { Text("New skill") }
        }) {
        list.forEach { sk ->
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(sk.name, fontWeight = FontWeight.SemiBold)
                        Text(sk.description, style = MaterialTheme.typography.bodySmall, color = x.subtle)
                        Text(sk.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    TextButton(onClick = { viewing = sk }) { Text("View") }
                    if (sk.source == "Yours" || sk.source == "Project")
                        TextButton(onClick = { c.skills.delete(sk); refresh++ }) { Text("Delete", color = x.danger) }
                    Switch(sk.name !in s.disabledSkills, { on ->
                        c.settings.update { it.copy(disabledSkills = if (on) it.disabledSkills - sk.name else it.disabledSkills + sk.name) }
                    })
                }
            }
        }
    }
    viewing?.let { sk ->
        AlertDialog(onDismissRequest = { viewing = null }, title = { Text(sk.name) }, text = {
            Box(Modifier.widthIn(min = 560.dp, max = 760.dp)) { CodeBlock(runCatching { c.skills.content(sk) }.getOrDefault("(unreadable)").take(30_000), maxHeight = 480) }
        }, confirmButton = { TextButton(onClick = { viewing = null }) { Text("Close") } })
    }
    if (creating) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { creating = false }, title = { Text("New skill") }, text = {
            Column(Modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Name") })
                OutlinedTextField(desc, { desc = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("When to use it (description)") })
                OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 360.dp), label = { Text("Instructions (Markdown)") })
            }
        }, confirmButton = {
            Button(enabled = name.isNotBlank() && body.isNotBlank(), onClick = {
                c.skills.save(name.trim(), SkillStore.ensureFrontMatter(body, name.trim(), desc.trim().ifEmpty { name.trim() }))
                creating = false; refresh++
            }) { Text("Save") }
        }, dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } })
    }
}

// ---------------- Settings ----------------

@Composable
fun SettingsScreen(c: DesktopContainer) {
    val x = LocalExtra.current
    val s by c.settings.state.collectAsState()
    var instructions by remember { mutableStateOf(s.customInstructions) }
    var userName by remember { mutableStateOf(s.userName) }
    var searchKey by remember(s.webSearchProvider) { mutableStateOf("") }
    Page("Settings", "AgentMT $DESKTOP_VERSION for ${Platform.label}") {
        Card {
            SectionLabel("Appearance")
            Row(verticalAlignment = Alignment.CenterVertically) {
                ThemeMode.entries.forEach { m -> RadioButton(s.theme == m, { c.settings.update { it.copy(theme = m) } }); Text(m.name); Spacer(Modifier.width(12.dp)) }
            }
            SwitchRow("Show thinking", "Show the model's reasoning while it works.", s.showThinking) { v -> c.settings.update { it.copy(showThinking = v) } }
        }
        Card {
            SectionLabel("Agent")
            OutlinedTextField(userName, { userName = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Your name (optional)") })
            OutlinedTextField(instructions, { instructions = it }, Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 240.dp), label = { Text("Custom instructions") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { c.settings.update { it.copy(customInstructions = instructions, userName = userName.trim()) } }) { Text("Save") }
                Switch(s.customInstructionsOn, { v -> c.settings.update { it.copy(customInstructionsOn = v) } }); Text("Use custom instructions")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Step limit per turn", Modifier.weight(1f))
                listOf(50, 100, 200, 0).forEach { n -> RadioButton(s.maxSteps == n, { c.settings.update { it.copy(maxSteps = n) } }); Text(if (n == 0) "No limit" else "$n"); Spacer(Modifier.width(6.dp)) }
            }
            SwitchRow("Auto-continue", "Continue automatically (up to 3 times) when the step limit is hit.", s.autoContinue) { v -> c.settings.update { it.copy(autoContinue = v) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Summarize history after", Modifier.weight(1f))
                listOf(20_000, 40_000, 60_000, 120_000).forEach { n -> RadioButton(s.compactAtTokens == n, { c.settings.update { it.copy(compactAtTokens = n) } }); Text("${n / 1000}k"); Spacer(Modifier.width(6.dp)) }
            }
        }
        Card {
            SectionLabel("Web search")
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOf("Auto", "Tavily", "Exa", "Firecrawl", "Parallel", "TinyFish").forEach { p ->
                    RadioButton(s.webSearchProvider == p, { c.settings.update { it.copy(webSearchProvider = p) } }); Text(p); Spacer(Modifier.width(6.dp))
                }
            }
            if (s.webSearchProvider != "Auto") Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val vaultName = "search:${s.webSearchProvider}"
                OutlinedTextField(searchKey, { searchKey = it }, Modifier.weight(1f), singleLine = true,
                    label = { Text("${s.webSearchProvider} key (${mask(c.vault.get(vaultName))})") }, visualTransformation = PasswordVisualTransformation())
                Button(enabled = searchKey.isNotBlank(), onClick = { c.vault.put(vaultName, searchKey.trim()); searchKey = "" }) { Text("Save key") }
            } else Text("Auto uses free built-in search (no key needed).", style = MaterialTheme.typography.bodySmall, color = x.subtle)
        }
        Card {
            SectionLabel("Data")
            Text("Chats, settings and encrypted keys are stored in:", style = MaterialTheme.typography.bodySmall, color = x.subtle)
            Text(c.dataDir.path, fontFamily = FontFamily.Monospace)
            OutlinedButton(onClick = { runCatching { java.awt.Desktop.getDesktop().open(c.dataDir) } }) { Text("Open data folder") }
            Text("Phone-only features (AgentMT Linux, the built-in browser, Termux, Connect to PC, VPS and Instabox tools) are not part of the desktop app: " +
                "run_command already uses this computer's own shell.", style = MaterialTheme.typography.bodySmall, color = x.subtle)
        }
    }
}
