package com.inyogeshwar.agentmt.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.agent.opencode.OpenCodeStatus
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.Pill
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import kotlinx.coroutines.launch

@Composable
fun OpenCodeSettingsScreen(c: AppContainer, onBack: () -> Unit) {
    val s by c.settings.state.collectAsState()
    val status by c.openCode.status.collectAsState()
    val logs by c.openCode.logs.collectAsState()
    val liveModels by c.openCode.liveModels.collectAsState()
    val extra = LocalExtra.current
    val scope = rememberCoroutineScope()
    var portInput by remember(s.openCodePort) { mutableStateOf(s.openCodePort.toString()) }
    var syncNote by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { c.openCode.refreshStatus() }

    AppScaffold("OpenCode CLI agent", onBack) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { SectionLabel("Agent engine") }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Bolt, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Choose execution engine", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            "Switch between AgentMT's built-in on-device engine and the OpenCode CLI server (`opencode serve`) running inside Ubuntu Linux with OpenCode Zen, skills, MCP and custom providers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val modes = listOf("on_device" to "On-device", "opencode" to "OpenCode CLI")
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            modes.forEachIndexed { i, (id, label) ->
                                SegmentedButton(
                                    selected = s.agentEngineMode == id,
                                    onClick = {
                                        c.settings.update { it.copy(agentEngineMode = id) }
                                        if (id == "opencode" && c.openCode.isInstalled()) c.openCode.startServer()
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                                    icon = {},
                                ) { Text(label, maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                }
            }

            item { SectionLabel("OpenCode Server") }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val (label, col) = when (val st = status) {
                                is OpenCodeStatus.Running -> "Running · :${st.port}" to extra.success
                                is OpenCodeStatus.Starting -> "Starting…" to extra.warning
                                is OpenCodeStatus.Installing -> "Installing…" to MaterialTheme.colorScheme.primary
                                is OpenCodeStatus.Stopped -> "Stopped" to MaterialTheme.colorScheme.onSurfaceVariant
                                is OpenCodeStatus.NotInstalled -> "Not installed" to MaterialTheme.colorScheme.onSurfaceVariant
                                is OpenCodeStatus.Error -> "Error" to extra.danger
                            }
                            Box(Modifier.size(8.dp).clip(CircleShape).background(col))
                            Spacer(Modifier.width(8.dp))
                            Text("opencode serve", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Pill(label, col)
                        }
                        when (val st = status) {
                            is OpenCodeStatus.Installing -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(st.detail, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            is OpenCodeStatus.Error -> {
                                Text(st.message, style = MaterialTheme.typography.bodySmall, color = extra.danger)
                            }
                            is OpenCodeStatus.Running -> {
                                if (liveModels.isNotEmpty()) {
                                    Text(
                                        "${liveModels.size} models discovered via OpenCode server (incl. ${liveModels.count { it.free }} free).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extra.success,
                                    )
                                }
                            }
                            else -> {}
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (status is OpenCodeStatus.NotInstalled) {
                                Button(onClick = { c.openCode.installOrUpdate(enableAfter = true) }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.Download, null, Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Install OpenCode CLI")
                                }
                            } else {
                                if (status is OpenCodeStatus.Running) {
                                    OutlinedButton(onClick = { c.openCode.stopServer() }, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Outlined.Stop, null, Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Stop")
                                    }
                                } else {
                                    Button(onClick = { c.openCode.startServer() }, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Start server")
                                    }
                                }
                                OutlinedButton(onClick = { c.openCode.installOrUpdate(enableAfter = false) }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.Refresh, null, Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Update")
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    runCatching { c.openCode.syncConfig() }
                                        .onSuccess { syncNote = "Synced providers, API keys, MCP & skills to ~/.config/opencode/opencode.json" }
                                        .onFailure { syncNote = "Sync failed: ${it.message}" }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Sync, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sync providers, Zen & skills to OpenCode")
                        }
                        syncNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }

            item { SectionLabel("Configuration") }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { v ->
                                portInput = v.filter { it.isDigit() }.take(5)
                                portInput.toIntOrNull()?.takeIf { it in 1024..65535 }?.let { p ->
                                    c.settings.update { it.copy(openCodePort = p) }
                                }
                            },
                            label = { Text("Server port") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Auto-start server", style = MaterialTheme.typography.bodyLarge)
                                Text("Start `opencode serve` automatically when OpenCode CLI mode is selected", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = s.openCodeAutoStart, onCheckedChange = { v -> c.settings.update { it.copy(openCodeAutoStart = v) } })
                        }
                    }
                }
            }

            if (logs.isNotBlank()) {
                item { SectionLabel("Server logs") }
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = extra.code,
                        border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    ) {
                        Text(
                            logs,
                            fontFamily = Mono,
                            fontSize = 11.sp,
                            lineHeight = 15.5.sp,
                            color = extra.codeText,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()).padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}
