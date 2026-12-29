package com.inyogeshwar.agentmt.feature.vps

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Surface
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.agent.tools.SshLink
import com.inyogeshwar.agentmt.agent.tools.VpsHostConfig
import com.inyogeshwar.agentmt.agent.tools.VpsHosts
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.core.ui.EmptyState
import com.inyogeshwar.agentmt.core.ui.Pill
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpsScreen(c: AppContainer, onBack: () -> Unit) {
    val s by c.settings.state.collectAsState()
    val extra = LocalExtra.current
    val scope = rememberCoroutineScope()
    val hosts = remember(s.vpsHosts, s.vpsHost, s.vpsPort, s.vpsUser, s.vpsKeyAuth) {
        VpsHosts.all(s, c.vault)
    }
    var groupFilter by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var sortAlpha by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<VpsHostConfig?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<VpsHostConfig?>(null) }
    var terminalHost by remember { mutableStateOf<VpsHostConfig?>(null) }
    var testStatus by remember { mutableStateOf<Map<String, Pair<Boolean, String>>>(emptyMap()) }
    var testingId by remember { mutableStateOf<String?>(null) }

    fun saveHosts(list: List<VpsHostConfig>, defaultId: String = s.vpsDefaultId) {
        val arr = JSONArray().apply { list.forEach { put(it.toJson()) } }
        val resolvedDefault = list.firstOrNull { it.id == defaultId }?.id
            ?: list.firstOrNull()?.id.orEmpty()
        val defHost = list.firstOrNull { it.id == resolvedDefault }
        c.settings.update {
            it.copy(
                vpsHosts = arr.toString(),
                vpsDefaultId = resolvedDefault,
                vpsHost = defHost?.host.orEmpty(),
                vpsPort = defHost?.port ?: 22,
                vpsUser = defHost?.user ?: "root",
                vpsKeyAuth = defHost?.keyAuth ?: true,
            )
        }
    }

    val groups = remember(hosts) { hosts.map { it.group }.distinct().sorted() }
    val filtered = remember(hosts, groupFilter, searchQuery, sortAlpha) {
        val q = searchQuery.trim()
        hosts.filter { h ->
            (groupFilter == null || h.group == groupFilter) &&
                (q.isEmpty() || h.name.contains(q, true) || h.host.contains(q, true) || h.user.contains(q, true))
        }.let { list ->
            if (sortAlpha) list.sortedBy { it.name.lowercase() } else list
        }
    }

    AppScaffold(
        title = "Remote servers (SSH)",
        onBack = onBack,
        floating = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add server") },
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
                        placeholder = { Text("Search hosts") },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        onClick = { sortAlpha = !sortAlpha },
                        shape = RoundedCornerShape(50),
                        color = if (sortAlpha) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = androidx.compose.foundation.BorderStroke(
                            0.9.dp,
                            if (sortAlpha) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f),
                        ),
                    ) {
                        Text(
                            "A-Z",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sortAlpha) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                }
            }
            item {
                Surface(
                    onClick = { adding = true },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Add",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Dns, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Direct VPS over SSH", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            "Save your server once, then open a shell or let the AI work on it directly. Keys and passwords stay in the encrypted vault on this phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        VpsStep("1", "Add server", "Paste a command like ssh root@YOUR_IP -p 22 — host, user and port fill in automatically.")
                        VpsStep("2", "Pick auth", "Use a password or import a private key (.pem / id_rsa), then tap Test.")
                        VpsStep("3", "Use it directly", "Open SSH Shell, or ask in chat to run something on the VPS — the AI uses the vps tool.")
                    }
                }
            }
            if (groups.size > 1) {
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(selected = groupFilter == null, onClick = { groupFilter = null }, label = { Text("All (${hosts.size})") })
                        groups.forEach { g ->
                            FilterChip(selected = groupFilter == g, onClick = { groupFilter = g }, label = { Text(g) })
                        }
                    }
                }
            }
            if (filtered.isEmpty()) {
                item {
                    EmptyState(
                        Icons.Outlined.Dns,
                        "No VPS servers yet",
                        "Tap \"Add server\" and paste something like ssh root@YOUR_IP — then save a password or private key.",
                        Modifier.height(260.dp),
                    )
                }
            } else {
                filtered.groupBy { it.group }.forEach { (grp, list) ->
                    item(key = "grp-$grp") { SectionLabel(grp) }
                    items(list, key = { it.id }) { h ->
                        val isDef = h.id == s.vpsDefaultId || (s.vpsDefaultId.isBlank() && h == hosts.firstOrNull())
                        val status = testStatus[h.id]
                        Card {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Dns, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                h.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            if (isDef) Pill("Default", MaterialTheme.colorScheme.primary)
                                        }
                                        Text(
                                            "${h.user}@${h.host}:${h.port} · ${if (h.keyAuth) "SSH key" else "Password"}",
                                            fontFamily = Mono,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(onClick = { editing = h }) { Icon(Icons.Outlined.Edit, "Edit") }
                                    IconButton(onClick = {
                                        val copyId = UUID.randomUUID().toString()
                                        val copy = h.copy(id = copyId, name = "${h.name} (copy)")
                                        val existingSecret = VpsHosts.secretFor(h, c.vault)
                                        if (existingSecret.isNotBlank()) {
                                            c.vault.put("vps:${copy.id}", existingSecret)
                                        }
                                        saveHosts(hosts + copy)
                                    }) { Icon(Icons.Outlined.ContentCopy, "Duplicate") }
                                    IconButton(onClick = { deleting = h }) { Icon(Icons.Outlined.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
                                }
                                status?.let { (ok, msg) ->
                                    Text(
                                        msg,
                                        fontFamily = Mono,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (ok) extra.success else extra.danger,
                                    )
                                }
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { terminalHost = h },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Icon(Icons.Outlined.Terminal, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("SSH Shell")
                                    }
                                    OutlinedButton(
                                        enabled = testingId != h.id,
                                        onClick = {
                                            testingId = h.id
                                            scope.launch {
                                                val res = withContext(Dispatchers.IO) {
                                                    val sec = VpsHosts.secretFor(h, c.vault)
                                                    if (sec.isBlank()) false to "Missing SSH key/password."
                                                    else runCatching {
                                                        val t0 = System.currentTimeMillis()
                                                        val (code, out, err) = VpsHosts.execBlocking(h, sec, "uname -srm && uptime -p 2>/dev/null || uptime", 15L)
                                                        val ms = System.currentTimeMillis() - t0
                                                        if (code == 0) true to "Connected (${ms}ms): ${out.trim().replace("\n", " · ")}"
                                                        else false to "Exit $code: ${(err.ifBlank { out }).trim().take(120)}"
                                                    }.getOrElse { false to "Connection failed: ${it.message ?: it.javaClass.simpleName}" }
                                                }
                                                testStatus = testStatus + (h.id to res)
                                                testingId = null
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        if (testingId == h.id) {
                                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp))
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text("Test")
                                    }
                                    if (!isDef) {
                                        TextButton(onClick = { saveHosts(hosts, h.id) }) {
                                            Text("Set default")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(84.dp)) }
        }
    }

    if (adding || editing != null) {
        VpsHostDialog(
            initial = editing,
            initialSecret = editing?.let { VpsHosts.secretFor(it, c.vault) }.orEmpty(),
            onDismiss = { adding = false; editing = null },
            onSave = { cfg, secret ->
                val clean = cfg.copy(id = cfg.id.ifBlank { UUID.randomUUID().toString().take(8) })
                c.vault.put("vps:${clean.id}", secret)
                val updated = hosts.filterNot { it.id == clean.id || it.id == "legacy" } + clean
                saveHosts(updated, if (editing == null && s.vpsDefaultId.isBlank()) clean.id else s.vpsDefaultId)
                adding = false
                editing = null
            },
        )
    }

    deleting?.let { target ->
        ConfirmDialog(
            title = "Remove ${target.name}?",
            body = "Removes this SSH server and its encrypted key/password from your device.",
            confirm = "Remove",
            destructive = true,
            onConfirm = {
                c.vault.remove("vps:${target.id}")
                if (target.id == "legacy") c.vault.remove("vps")
                saveHosts(hosts.filterNot { it.id == target.id })
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }

    terminalHost?.let { host ->
        VpsShellSheet(c, host, onDismiss = { terminalHost = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VpsHostDialog(
    initial: VpsHostConfig?,
    initialSecret: String,
    onDismiss: () -> Unit,
    onSave: (VpsHostConfig, String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var group by remember { mutableStateOf(initial?.group ?: "Production") }
    var host by remember { mutableStateOf(initial?.host.orEmpty()) }
    var port by remember { mutableStateOf((initial?.port ?: 22).toString()) }
    var user by remember { mutableStateOf(initial?.user ?: "root") }
    var keyAuth by remember { mutableStateOf(initial?.keyAuth ?: true) }
    var secret by remember { mutableStateOf(initialSecret) }
    var link by remember { mutableStateOf("") }
    val pemPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val txt = withContext(Dispatchers.IO) {
                ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }
            if (!txt.isNullOrBlank()) {
                secret = txt.trim()
                keyAuth = true
            }
        }
    }

    val hostIsPublicKey = SshLink.looksLikePublicKey(host) || SshLink.looksLikePublicKey(link)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add VPS server" else "Edit ${initial.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    link,
                    { v ->
                        link = v
                        val tr = v.trim()
                        if (!SshLink.looksLikePublicKey(tr)) {
                            val looksLikeSsh = tr.startsWith("ssh ", true) || tr.contains('@') || tr.contains(':') ||
                                (tr.contains('.') && !tr.contains(' '))
                            if (looksLikeSsh) SshLink.parse(tr)?.let { p ->
                                if (p.host.isNotBlank()) host = p.host
                                p.user?.let { user = it }
                                p.port?.let { port = it.toString() }
                                if (name.isBlank()) name = p.host
                            }
                        }
                    },
                    label = { Text("Quick fill from ssh command") },
                    placeholder = { Text("ssh root@203.0.113.10 -p 22") },
                    supportingText = {
                        if (SshLink.looksLikePublicKey(link)) {
                            Text("That is an SSH public key, not an ssh command. Paste ssh root@YOUR_IP or enter Host/IP below.", color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("Host, user and port fill in automatically")
                        }
                    },
                    isError = SshLink.looksLikePublicKey(link),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, placeholder = { Text("e.g. Prod API") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(group, { group = it }, label = { Text("Group") }, placeholder = { Text("Production / Staging / Home") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    host,
                    { host = it },
                    label = { Text("Host or IP") },
                    placeholder = { Text("203.0.113.10 or vps.example.com") },
                    isError = SshLink.looksLikePublicKey(host),
                    supportingText = if (SshLink.looksLikePublicKey(host)) {
                        { Text("Enter your server IP or domain — not an ssh-ed25519/ssh-rsa public key.", color = MaterialTheme.colorScheme.error) }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(user, { user = it }, label = { Text("User") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(port, { port = it }, label = { Text("Port") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(96.dp))
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(keyAuth, { keyAuth = true }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Private key") }
                    SegmentedButton(!keyAuth, { keyAuth = false }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Password") }
                }
                OutlinedTextField(
                    secret,
                    { secret = it },
                    label = { Text(if (keyAuth) "SSH private key (PEM / OpenSSH)" else "Password") },
                    minLines = if (keyAuth) 3 else 1,
                    maxLines = if (keyAuth) 6 else 1,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (keyAuth) {
                    TextButton(onClick = { pemPicker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Outlined.Key, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import key file (.pem / id_rsa)")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = host.isNotBlank() && secret.isNotBlank() && !hostIsPublicKey,
                onClick = {
                    onSave(
                        VpsHostConfig(
                            id = initial?.id?.takeIf { it != "legacy" }.orEmpty(),
                            name = name.trim().ifBlank { host.trim() },
                            group = group.trim().ifBlank { "General" },
                            host = host.trim(),
                            port = port.toIntOrNull()?.coerceIn(1, 65535) ?: 22,
                            user = user.trim().ifBlank { "root" },
                            keyAuth = keyAuth,
                        ),
                        secret.trim(),
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VpsShellSheet(c: AppContainer, host: VpsHostConfig, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val extra = LocalExtra.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var cmd by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var log by remember { mutableStateOf("Ready: run a command below on ${host.name} over SSH.") }
    val logScroll = rememberScrollState()
    LaunchedEffect(log) { runCatching { logScroll.scrollTo(logScroll.maxValue) } }

    fun runCmd(input: String) {
        val t = input.trim()
        if (t.isEmpty() || busy) return
        busy = true
        cmd = ""
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val sec = VpsHosts.secretFor(host, c.vault)
                if (sec.isBlank()) "Error: missing SSH key/password."
                else runCatching {
                    val (code, out, err) = VpsHosts.execBlocking(host, sec, t, 60L)
                    buildString {
                        if (out.isNotBlank()) append(out.trimEnd()).append('\n')
                        if (err.isNotBlank()) append("[stderr] ").append(err.trimEnd()).append('\n')
                        append("[exit ").append(code).append(']')
                    }
                }.getOrElse { "Error: ${it.message ?: it.javaClass.simpleName}" }
            }
            log = (log + "\n\n$ $t\n$res").takeLast(16_000)
            busy = false
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Terminal, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("${host.name} — SSH Shell", style = MaterialTheme.typography.titleMedium)
                    Text("${host.user}@${host.host}:${host.port}", fontFamily = Mono, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Close") }
            }
            SelectionContainer {
                Text(
                    log,
                    fontFamily = Mono,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = extra.codeText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 340.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(extra.code)
                        .verticalScroll(logScroll)
                        .padding(12.dp),
                )
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("uname -a", "df -h", "free -h", "docker ps", "ls -la").forEach { quick ->
                    FilterChip(selected = false, onClick = { runCmd(quick) }, label = { Text(quick, fontFamily = Mono) })
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    cmd,
                    { cmd = it },
                    placeholder = { Text("Run command on ${host.name}...") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { runCmd(cmd) }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(enabled = cmd.isNotBlank() && !busy, onClick = { runCmd(cmd) }) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Outlined.PlayArrow, "Run")
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun VpsStep(number: String, title: String, body: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(number, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
