package com.inyogeshwar.agentmt.feature.providers

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.agent.ProviderPresets
import com.inyogeshwar.agentmt.agent.modelList
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ListRow
import com.inyogeshwar.agentmt.core.ui.Pill
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ProvidersScreen(c: AppContainer, onBack: () -> Unit, onEdit: (id: String?, preset: String?) -> Unit, onRouting: () -> Unit = {}) {
    val providers by remember { c.db.providers().observeAll() }.collectAsState(initial = emptyList())
    val creds by remember { c.db.credentials().observeAll() }.collectAsState(initial = emptyList())
    val settings by c.settings.state.collectAsState()
    val extra = LocalExtra.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ioMsg by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) scope.launch {
            ioMsg = runCatching {
                val json = withContext(Dispatchers.IO) { ProviderConfigIo.export(c) }
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                "Exported providers, keys and fallback settings."
            }.getOrElse { "Export failed: ${it.message}" }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            ioMsg = runCatching {
                val text = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                withContext(Dispatchers.IO) { ProviderConfigIo.import(c, text) }
            }.getOrElse { "Import failed: ${it.message}" }
        }
    }
    var query by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    AppScaffold("Providers", onBack, actions = {
        androidx.compose.material3.TextButton(onClick = { exportLauncher.launch("agentmt-providers.json") }) { Text("Export") }
        androidx.compose.material3.TextButton(onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }) { Text("Import") }
    }) { pad ->
        val nowSnap = System.currentTimeMillis()
        val totalReady = creds.count { it.enabled && it.status != "invalid" && it.cooldownUntil <= nowSnap }
        val totalIssue = creds.count { it.enabled && (it.status == "invalid" || it.cooldownUntil > nowSnap) }
        LazyColumn(contentPadding = pad, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ioMsg?.let { m -> item { Text(m, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) } }
            item { Text("Export/import includes API keys — keep the JSON file private.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)) }
            item {
                Card {
                    ListRow(
                        "Routing & fallback",
                        "Profiles, smart key rotation, exponential backoff & health",
                        Icons.Outlined.SwapHoriz,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        trailing = {
                            when {
                                totalIssue > 0 -> Pill("$totalIssue limited", extra.warning)
                                totalReady > 0 -> Pill("$totalReady ready", extra.success)
                            }
                        },
                        onClick = onRouting,
                    )
                }
            }
            if (providers.isNotEmpty()) {
                item { SectionLabel("Connected (${providers.size})") }
                item {
                    Card {
                        val now = System.currentTimeMillis()
                        providers.forEachIndexed { idx, p ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            val keys = creds.filter { it.providerId == p.id }
                            val ready = keys.count { it.enabled && it.status != "invalid" && it.cooldownUntil <= now }
                            val n = p.modelList().size
                            ListRow(
                                p.name,
                                listOfNotNull(
                                    if (keys.isEmpty()) (if (ProviderPresets.byId(p.id)?.needsKey == false) "No key needed" else "No key") else "${keys.size} key${if (keys.size == 1) "" else "s"}",
                                    "$n model${if (n == 1) "" else "s"}", if (!p.enabled) "Disabled" else null,
                                ).joinToString(" · "),
                                if (p.kind == "anthropic") Icons.Outlined.Hub else if (p.baseUrl.contains("127.0.0.1") || p.baseUrl.contains("localhost") || p.baseUrl.contains("192.168")) Icons.Outlined.Computer else Icons.Outlined.Cloud,
                                iconTint = MaterialTheme.colorScheme.primary,
                                leading = providerLogoRes(p.id)?.let { logo -> { ProviderLogo(logo, p.name) } },
                                trailing = {
                                    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Switch(checked = p.enabled, onCheckedChange = { on -> scope.launch { c.db.providers().upsert(p.copy(enabled = on)) } })
                                        when {
                                            !p.enabled -> Pill("Off", extra.subtle)
                                            keys.isNotEmpty() && ready == 0 -> Pill(if (keys.any { it.status == "invalid" }) "Check key" else "Cooling", extra.warning)
                                            settings.defaultProviderId == p.id -> Pill("Default", MaterialTheme.colorScheme.secondary)
                                            keys.isNotEmpty() -> Pill("$ready ready", extra.success)
                                        }
                                    }
                                },
                                onClick = { onEdit(p.id, null) },
                            )
                        }
                    }
                }
            }
            val avail = ProviderPresets.all.filter { pr -> providers.none { it.id == pr.id } || pr.id == "custom" }
            item { SectionLabel("Add a provider") }
            item {
                androidx.compose.material3.OutlinedTextField(query, { query = it }, singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("Search ${avail.size} providers") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            androidx.compose.material3.IconButton(onClick = { query = "" }) {
                                Icon(androidx.compose.material.icons.Icons.Filled.Close, "Clear")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
            }
            val q = query.trim().lowercase(java.util.Locale.ROOT)
            val norm = { v: String -> v.lowercase(java.util.Locale.ROOT).replace(Regex("[\\s_\\-]+"), "") }
            val nq = norm(q)
            val shown = if (q.isEmpty()) avail.filter { it.featured } else avail.filter { pr ->
                norm(pr.name).contains(nq) || norm(pr.id).contains(nq) || pr.baseUrl.lowercase(java.util.Locale.ROOT).contains(q) ||
                    pr.note.lowercase(java.util.Locale.ROOT).contains(q) || pr.suggestedModels.any { m -> norm(m).contains(nq) }
            }.sortedWith(
                compareBy(
                    { pr ->
                        val nn = norm(pr.name); val ni = norm(pr.id)
                        when {
                            nn == nq || ni == nq -> 0
                            nn.startsWith(nq) || ni.startsWith(nq) -> 1
                            nn.contains(nq) || ni.contains(nq) -> 2
                            pr.baseUrl.lowercase(java.util.Locale.ROOT).contains(q) -> 3
                            pr.note.lowercase(java.util.Locale.ROOT).contains(q) -> 4
                            else -> 5
                        }
                    },
                    { it.name.lowercase(java.util.Locale.ROOT) },
                )
            )
            if (q.isNotEmpty()) item {
                Text("${shown.size} result${if (shown.size == 1) "" else "s"} for “${query.trim()}”",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            }
            items(shown, key = { "preset" + it.id }) { pr ->
                ListRow(
                    pr.name,
                    pr.note.ifBlank { pr.baseUrl.removePrefix("https://") },
                    Icons.Outlined.AddCircleOutline,
                    leading = providerLogoRes(pr.id)?.let { logo -> { ProviderLogo(logo, pr.name) } },
                    onClick = { onEdit(null, pr.id) },
                )
            }
            if (q.isEmpty()) item {
                Text("${avail.count { !it.featured }} more in the catalog — search by name or model (e.g. \"kimi\", \"free\").",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
