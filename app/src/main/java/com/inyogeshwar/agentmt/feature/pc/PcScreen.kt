package com.inyogeshwar.agentmt.feature.pc

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.core.pc.PcLink
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.core.ui.ListRow
import com.inyogeshwar.agentmt.core.ui.Pill
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Settings → Connect to PC: pair computers running pc/agentmt-pc.mjs and pick where commands run. */
@Composable
fun PcScreen(c: AppContainer, onBack: () -> Unit) {
    val link = c.pc
    val pcs by link.pcs.collectAsState()
    val enabled by link.enabled.collectAsState()
    val activeId by link.activeId.collectAsState()
    val extra = LocalExtra.current
    val clip = LocalClipboardManager.current
    val status = remember { mutableStateMapOf<String, Boolean?>() }
    var adding by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<PcLink.Pc?>(null) }
    var remove by remember { mutableStateOf<PcLink.Pc?>(null) }

    LaunchedEffect(pcs.map { it.id }) {
        while (true) {
            pcs.forEach { pc -> launch { status[pc.id] = link.refreshInfo(pc) != null } }
            delay(15_000)
        }
    }

    AppScaffold("Connect to PC", onBack) { pad ->
        LazyColumn(contentPadding = pad) {
            item {
                Card {
                    ListRow("Connect to PC", if (enabled) "On — the agent can use the PC in use" else "Off — everything runs on this phone",
                        Icons.Outlined.Computer, iconTint = MaterialTheme.colorScheme.primary,
                        trailing = { Switch(enabled, { link.setEnabled(it) }) })
                    Text("Run the AgentMT PC companion on your computer (Windows, macOS or Linux, Node 18+), on the same Wi-Fi:",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp))
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("node pc/agentmt-pc.mjs --pair", fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                        TextButton(onClick = { clip.setText(AnnotatedString("node pc/agentmt-pc.mjs --pair")) }) { Text("Copy") }
                    }
                    Text("Get agentmt-pc.mjs from github.com/inyogeshwar/AgentMT (folder pc/). Uses HTTPS by default with a pinned TLS certificate (requires openssl on the PC once). Re-pair older HTTP PCs to enable TLS.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
                }
            }
            item { SectionLabel("Where the agent works") }
            item {
                Card {
                    ListRow("This phone", if (activeId == null || !enabled) "In use" else "Tap to use", Icons.Outlined.PhoneAndroid,
                        trailing = { if (activeId == null || !enabled) Pill("In use", extra.success) }, onClick = { link.use(null) })
                }
            }
            if (pcs.isNotEmpty()) item { SectionLabel("Paired PCs (${pcs.size})") }
            items(pcs, key = { it.id }) { pc ->
                val inUse = enabled && activeId == pc.id
                Card(Modifier.padding(bottom = 8.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Computer, null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(pc.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    pc.address + (if (pc.os.isNotBlank()) " · ${pc.os}" else ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    when {
                                        pc.isEncrypted && pc.hasHmac -> "TLS pinned (${pc.tlsFingerprint.take(12)}…) + HMAC-SHA256"
                                        pc.isEncrypted -> "TLS pinned (${pc.tlsFingerprint.take(12)}…)"
                                        pc.hasHmac -> "HTTP + HMAC-SHA256 signed (no TLS encryption)"
                                        else -> "Unencrypted HTTP — remove and re-pair"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        pc.isEncrypted -> extra.success
                                        pc.hasHmac -> extra.warning
                                        else -> MaterialTheme.colorScheme.error
                                    },
                                )
                            }
                            when (status[pc.id]) {
                                true -> Pill("Reachable", extra.success)
                                false -> Pill("Not reachable", MaterialTheme.colorScheme.error)
                                null -> Pill("Checking…", extra.subtle)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (inUse) Pill("In use", extra.success) else Button(onClick = { link.use(pc.id) }) { Text("Use") }
                            if (pc.isEncrypted) TextButton(onClick = { clip.setText(AnnotatedString(pc.tlsFingerprint)) }) { Text("Copy FP") }
                            TextButton(onClick = { rename = pc }) { Text("Rename") }
                            TextButton(onClick = { remove = pc }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    FilledTonalButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(6.dp)); Text("Add a PC") }
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }

    if (adding) AddPcDialog(link, onDismiss = { adding = false })
    rename?.let { pc ->
        var name by remember(pc.id) { mutableStateOf(pc.name) }
        AlertDialog(onDismissRequest = { rename = null }, title = { Text("Rename PC") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton(onClick = { link.rename(pc.id, name); rename = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { rename = null }) { Text("Cancel") } })
    }
    remove?.let { pc ->
        ConfirmDialog("Remove ${pc.name}?", "Forgets this PC and deletes its token from this phone. To also revoke it on the PC run: node agentmt-pc.mjs --revoke \"${Build.MODEL}\"",
            "Remove", true, onConfirm = { link.remove(pc.id); remove = null }, onDismiss = { remove = null })
    }
}

private sealed interface AddStep {
    data object Scanning : AddStep
    data class Found(val list: List<PcLink.Found>) : AddStep
    data object Manual : AddStep
    data class Code(val name: String, val host: String, val port: Int) : AddStep
    data class Pairing(val name: String) : AddStep
    data class Paired(val pc: PcLink.Pc) : AddStep
}

@Composable
private fun AddPcDialog(link: PcLink, onDismiss: () -> Unit) {
    var step by remember { mutableStateOf<AddStep>(AddStep.Scanning) }
    var error by remember { mutableStateOf<String?>(null) }
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var allowHttp by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun scan() { step = AddStep.Scanning; error = null; scope.launch { step = AddStep.Found(runCatching { link.discover() }.getOrDefault(emptyList())) } }
    LaunchedEffect(Unit) { scan() }

    AlertDialog(onDismissRequest = onDismiss, title = { Text(when (step) {
        is AddStep.Paired -> "Paired"; is AddStep.Code, is AddStep.Pairing -> "Enter pairing code"; else -> "Add a PC" }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (val s = step) {
                    AddStep.Scanning -> { Text("Looking for PCs on this Wi-Fi…"); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    is AddStep.Found -> {
                        if (s.list.isEmpty()) Text("No PC answered. Make sure agentmt-pc.mjs is running and both devices are on the same Wi-Fi.",
                            style = MaterialTheme.typography.bodySmall)
                        s.list.forEach { f ->
                            Row(Modifier.fillMaxWidth().clickable { step = AddStep.Code(f.name, f.host, f.port); code = "" }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Computer, null)
                                Column(Modifier.padding(start = 10.dp)) { Text(f.name); Text("${f.host}:${f.port}", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                        TextButton(onClick = { step = AddStep.Manual }) { Text("Not listed? Enter address") }
                    }
                    AddStep.Manual -> {
                        OutlinedTextField(address, { address = it }, singleLine = true, label = { Text("PC address") },
                            placeholder = { Text("192.168.1.20 or 192.168.1.20:1250") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                        Text("The companion prints its address when it starts.", style = MaterialTheme.typography.bodySmall)
                    }
                    is AddStep.Code -> {
                        Text("Type the 6-digit code shown on ${s.name} (${s.host}:${s.port}).", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(code, { v -> code = v.filter { it.isDigit() }.take(6) }, singleLine = true, label = { Text("Pairing code") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                        Row(Modifier.fillMaxWidth().clickable { allowHttp = !allowHttp }.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = allowHttp, onCheckedChange = { allowHttp = it })
                            Column {
                                Text("Allow HTTP (no TLS)", style = MaterialTheme.typography.bodySmall)
                                Text("Only if PC has no openssl; requests stay HMAC-SHA256 signed.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    is AddStep.Pairing -> { Text("Pairing with ${s.name}…"); LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    is AddStep.Paired -> Text("${s.pc.name} is paired" + (if (s.pc.os.isNotBlank()) " (${s.pc.os})" else "") + ". Use it now so the agent can run commands and edit files there?")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            when (val s = step) {
                is AddStep.Found -> TextButton(onClick = { scan() }) { Text("Scan again") }
                AddStep.Manual -> TextButton(onClick = {
                    val hp = PcLink.parseAddress(address)
                    if (hp == null) error = "Enter an address like 192.168.1.20:1250" else { error = null; step = AddStep.Code(hp.first, hp.first, hp.second); code = "" }
                }) { Text("Next") }
                is AddStep.Code -> TextButton(enabled = code.length == 6, onClick = {
                    step = AddStep.Pairing(s.name); error = null
                    scope.launch {
                        runCatching { link.pair(s.host, s.port, code, Build.MODEL ?: "Android phone", allowHttp = allowHttp) }
                            .onSuccess { step = AddStep.Paired(it) }
                            .onFailure { error = it.message ?: it.javaClass.simpleName; step = s }
                    }
                }) { Text("Pair") }
                is AddStep.Paired -> TextButton(onClick = { link.use(s.pc.id); onDismiss() }) { Text("Use now") }
                else -> {}
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (step is AddStep.Paired) "Later" else "Cancel") } })
}
