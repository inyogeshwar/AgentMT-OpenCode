package com.inyogeshwar.agentmt.desktop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.inyogeshwar.agentmt.agent.ProviderPresets
import com.inyogeshwar.agentmt.agent.modelList
import com.inyogeshwar.agentmt.data.db.ProviderEntity
import com.inyogeshwar.agentmt.desktop.DesktopContainer
import com.inyogeshwar.agentmt.feature.providers.ProviderOps
import kotlinx.coroutines.launch

@Composable
fun ProvidersScreen(c: DesktopContainer) {
    val scope = rememberCoroutineScope()
    val providers by remember { c.db.providers().observeAll() }.collectAsState(emptyList())
    val creds by remember { c.db.credentials().observeAll() }.collectAsState(emptyList())
    val settings by c.settings.state.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }

    Page("Providers & keys", "Any OpenAI-compatible or Anthropic API. Several keys per provider rotate on rate limits. Keys are encrypted on this computer.",
        actions = { Button(onClick = { adding = true }) { Text("Add provider") } }) {
        if (providers.isEmpty()) Card { Text("No providers yet. Add OpenAI, Anthropic, OpenRouter, Gemini, Groq, a local Ollama or any of 200+ catalog providers.") }
        providers.forEach { p ->
            val keys = creds.filter { it.providerId == p.id }
            Card(Modifier.clickable { editing = if (editing == p.id) null else p.id }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontWeight = FontWeight.SemiBold)
                        Text("${p.baseUrl} · ${p.kind} · ${p.modelList().size} models · ${keys.size} key(s)", style = MaterialTheme.typography.bodySmall,
                            color = LocalExtra.current.subtle)
                    }
                    if (settings.defaultProviderId == p.id) Text("Default", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                }
                if (editing == p.id) ProviderEditor(c, p)
            }
        }
    }
    if (adding) AddProviderDialog(c, onDone = { id -> adding = false; editing = id }, onDismiss = { adding = false })
}

@Composable
private fun ProviderEditor(c: DesktopContainer, p: ProviderEntity) {
    val x = LocalExtra.current
    val scope = rememberCoroutineScope()
    val creds by remember(p.id) { c.db.credentials().observeFor(p.id) }.collectAsState(emptyList())
    var name by remember(p.id) { mutableStateOf(p.name) }
    var baseUrl by remember(p.id) { mutableStateOf(p.baseUrl) }
    var models by remember(p.id, p.models) { mutableStateOf(p.models) }
    var defaultModel by remember(p.id, p.defaultModel) { mutableStateOf(p.defaultModel.orEmpty()) }
    var kind by remember(p.id) { mutableStateOf(p.kind) }
    var newKey by remember(p.id) { mutableStateOf("") }
    var newLabel by remember(p.id) { mutableStateOf("") }
    var status by remember(p.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(p.id) { mutableStateOf(false) }

    HorizontalDivider(color = x.border)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, Modifier.weight(1f), label = { Text("Name") }, singleLine = true)
            OutlinedTextField(baseUrl, { baseUrl = it }, Modifier.weight(2f), label = { Text("Base URL") }, singleLine = true)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("API style:"); Spacer(Modifier.width(8.dp))
            listOf("openai" to "OpenAI-compatible", "anthropic" to "Anthropic").forEach { (k, l) ->
                RadioButton(kind == k, { kind = k }); Text(l); Spacer(Modifier.width(12.dp))
            }
        }
        OutlinedTextField(models, { models = it }, Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 200.dp), label = { Text("Models (one per line)") })
        OutlinedTextField(defaultModel, { defaultModel = it }, Modifier.fillMaxWidth(), label = { Text("Default model") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                scope.launch {
                    val updated = p.copy(name = name.trim().ifEmpty { p.name }, baseUrl = ProviderOps.normalizeBaseUrl(baseUrl), kind = kind,
                        models = models.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n"),
                        defaultModel = defaultModel.trim().ifEmpty { null })
                    c.db.providers().upsert(updated)
                    status = "Saved."
                }
            }) { Text("Save") }
            OutlinedButton(onClick = {
                status = "Fetching models…"
                scope.launch {
                    status = runCatching {
                        val list = ProviderOps.fetchModels(c, p.copy(baseUrl = ProviderOps.normalizeBaseUrl(baseUrl), kind = kind), null)
                        if (list.isNotEmpty()) {
                            models = list.map { it.id }.sorted().joinToString("\n")
                            c.db.providers().get(p.id)?.let { c.db.providers().upsert(it.copy(models = models, defaultModel = it.defaultModel ?: list.first().id)) }
                        }
                        "Found ${list.size} models."
                    }.getOrElse { "Couldn't list models: ${it.message}" }
                }
            }) { Text("Fetch models") }
            OutlinedButton(onClick = {
                c.settings.update { it.copy(defaultProviderId = p.id, defaultModelId = defaultModel.ifBlank { p.defaultModel ?: p.modelList().firstOrNull() }, defaultProfileId = null) }
                status = "Default for new chats."
            }) { Text("Make default") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { confirmDelete = true }) { Text("Delete provider", color = x.danger) }
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = x.subtle) }

        SectionLabel("API keys")
        creds.forEach { k ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${k.label}  ${mask(c.vault.get("cred:${k.id}"))}", fontFamily = FontFamily.Monospace)
                    Text("${k.status}${k.lastError?.let { " · $it" } ?: ""} · ${k.requests} requests", style = MaterialTheme.typography.bodySmall, color = x.subtle)
                }
                TextButton(onClick = { scope.launch { ProviderOps.testKey(c, p, k) } }) { Text("Test") }
                TextButton(onClick = { scope.launch { c.router.resetCredential(k.id) } }) { Text("Reset") }
                TextButton(onClick = { scope.launch { ProviderOps.deleteKey(c, k) } }) { Text("Remove", color = x.danger) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(newLabel, { newLabel = it }, Modifier.width(160.dp), label = { Text("Label") }, singleLine = true)
            OutlinedTextField(newKey, { newKey = it }, Modifier.weight(1f), label = { Text("API key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation())
            Button(enabled = newKey.isNotBlank(), onClick = {
                val key = newKey; val label = newLabel.ifBlank { if (creds.isEmpty()) "Main" else "" }
                newKey = ""; newLabel = ""
                scope.launch { val cred = ProviderOps.addKey(c, p.id, label, key); ProviderOps.testKey(c, p, cred) }
            }) { Text("Add key") }
        }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${p.name}?") }, text = { Text("Its keys are removed from this computer too.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; scope.launch { ProviderOps.deleteProvider(c, p.id) } }) { Text("Delete", color = x.danger) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
}

@Composable
private fun AddProviderDialog(c: DesktopContainer, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<com.inyogeshwar.agentmt.agent.ProviderPreset?>(null) }
    var key by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val all = remember { ProviderPresets.all }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(picked?.name ?: "Add a provider") }, text = {
        Column(Modifier.width(560.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val pr = picked
            if (pr == null) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search ${all.size} providers") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(all.filter { query.isBlank() || it.name.contains(query, true) || it.id.contains(query, true) }, key = { it.id }) { p ->
                        Column(Modifier.fillMaxWidth().clickable { picked = p; url = p.baseUrl }.padding(vertical = 8.dp, horizontal = 4.dp)) {
                            Text(p.name, fontWeight = if (p.featured) FontWeight.SemiBold else FontWeight.Normal)
                            Text(listOf(p.baseUrl, p.note).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                color = LocalExtra.current.subtle)
                        }
                    }
                }
            } else {
                OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Base URL") }, singleLine = true)
                OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), label = { Text(if (pr.needsKey) "API key" else "API key (optional)") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                pr.keyUrl?.let { Text("Get a key: $it", style = MaterialTheme.typography.bodySmall, color = LocalExtra.current.link) }
                if (pr.note.isNotBlank()) Text(pr.note, style = MaterialTheme.typography.bodySmall, color = LocalExtra.current.subtle)
                error?.let { Text(it, color = LocalExtra.current.danger, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }, confirmButton = {
        val pr = picked
        if (pr != null) Button(enabled = !busy && url.startsWith("http") && (key.isNotBlank() || !pr.needsKey), onClick = {
            busy = true; error = null
            scope.launch {
                val base = ProviderOps.fromPreset(pr)
                val p = base.copy(baseUrl = ProviderOps.normalizeBaseUrl(url), sortOrder = c.db.providers().list().size)
                c.db.providers().upsert(p)
                if (key.isNotBlank()) ProviderOps.addKey(c, p.id, "Main", key)
                val list = runCatching { ProviderOps.fetchModels(c, p, key.ifBlank { null }) }.getOrElse { error = "Saved, but listing models failed: ${it.message}"; emptyList() }
                if (list.isNotEmpty()) {
                    val ids = list.map { it.id }
                    val keep = (p.modelList().filter { it in ids } + ids).distinct()
                    c.db.providers().get(p.id)?.let { c.db.providers().upsert(it.copy(models = keep.joinToString("\n"), defaultModel = it.defaultModel?.takeIf { d -> d in keep } ?: keep.first())) }
                }
                if (c.settings.state.value.defaultProviderId == null) {
                    val saved = c.db.providers().get(p.id)
                    c.settings.update { it.copy(defaultProviderId = p.id, defaultModelId = saved?.defaultModel) }
                }
                busy = false
                onDone(p.id)
            }
        }) { Text(if (busy) "Adding…" else "Add") }
    }, dismissButton = {
        TextButton(onClick = { if (picked != null) picked = null else onDismiss() }) { Text(if (picked != null) "Back" else "Cancel") }
    })
}
