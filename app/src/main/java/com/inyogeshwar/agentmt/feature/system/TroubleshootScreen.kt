package com.inyogeshwar.agentmt.feature.system

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.core.CrashReporter
import com.inyogeshwar.agentmt.core.linux.LinuxEnv
import com.inyogeshwar.agentmt.core.linux.NativeEnv
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.diag.AppLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What happened in the app: events, tool runs, errors, and what is installed. Export is masked. */
@Composable
fun TroubleshootScreen(c: AppContainer, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val entries by AppLog.entries.collectAsState()
    val runs by remember { c.db.runs().observeAll() }.collectAsState(emptyList())
    val tools by c.toolStore.tools.collectAsState()
    val mcp by remember { c.db.mcp().observeAll() }.collectAsState(emptyList())
    val jobs by c.linuxJobs.jobs.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val crash = remember { CrashReporter.pending(ctx) }
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.US) }

    fun linuxLine() = when {
        NativeEnv.ready -> "AgentMT Linux (native) installed"
        LinuxEnv.ready -> "${LinuxEnv.distro?.label} ${LinuxEnv.distro?.version} (proot)"
        else -> "Linux not installed"
    }
    fun installedLines(): List<String> = listOf(linuxLine()) +
        tools.map { "${it.kind}: ${it.name}" + (if (it.source.isNotBlank() && it.source != it.kind) " (${it.source})" else "") + " · " + fmt.format(Date(it.installedAt)) } +
        mcp.map { "mcp: ${it.name} · ${if (it.enabled) "on" else "off"}" }
    fun runLines() = runs.take(100).map { r ->
        "${fmt.format(Date(r.startedAt))} ${r.status} · ${r.title.take(60)} · ${r.model ?: "-"} · ${r.toolCalls} tools" + (r.error?.let { " · ${it.take(200)}" } ?: "")
    }

    fun export() {
        val text = AppLog.export(
            "AgentMT ${com.inyogeshwar.agentmt.BuildConfig.VERSION_NAME} (${com.inyogeshwar.agentmt.BuildConfig.VERSION_CODE}) · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}",
            listOfNotNull(
                "Installed" to installedLines(),
                "Runs" to runLines(),
                "Linux jobs" to jobs.map { "${it.title} · ${if (it.running) "running" else "exit ${it.exitCode}"} · ${it.lastLine}" },
                crash?.let { "Last crash" to it.lines().take(60) },
            ),
        )
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "AgentMT logs").putExtra(Intent.EXTRA_TEXT, text), "Export logs"))
    }

    AppScaffold("Troubleshoot & logs", onBack, actions = {
        IconButton(onClick = { AppLog.clear() }) { Icon(Icons.Outlined.DeleteSweep, "Clear log") }
        IconButton(onClick = ::export) { Icon(Icons.Outlined.IosShare, "Export logs") }
    }) { pad ->
        val tabs = listOf("Events", "Tool runs", "Errors", "Runs", "Installed")
        val rows: List<Pair<String, Color?>> = when (tab) {
            0 -> entries.reversed().map { AppLog.format(it) to levelColor(it.level) }
            1 -> entries.filter { it.tag == "tool" }.reversed().map { AppLog.format(it) to levelColor(it.level) }
            2 -> (entries.filter { it.level != AppLog.Level.Info }.reversed().map { AppLog.format(it) to levelColor(it.level) } +
                runs.filter { it.status == "failed" }.map { "${fmt.format(Date(it.startedAt))} run failed · ${it.error.orEmpty().take(300)}" to Color(0xFFEF4444) } +
                listOfNotNull(crash?.let { "Last crash:\n" + it.lines().take(20).joinToString("\n") to Color(0xFFEF4444) }))
            3 -> runLines().map { it to null }
            else -> installedLines().map { it to null } + jobs.reversed().map { "job: ${it.title} · ${if (it.running) "running" else "exit ${it.exitCode}"}" to null }
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tabs.forEachIndexed { i, t -> FilterChip(tab == i, { tab = i }, label = { Text(t) }) }
                }
            }
            item {
                Text("Kept in memory for this session (last ${AppLog.CAPACITY} events). Keys and tokens are masked; Export shares a masked text file.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
            }
            if (rows.isEmpty()) item {
                Text("Nothing here yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
            }
            items(rows) { (line, color) ->
                Card {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(line, fontFamily = Mono, fontSize = 11.sp, color = color ?: MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

private fun levelColor(l: AppLog.Level): Color? = when (l) {
    AppLog.Level.Info -> null
    AppLog.Level.Warn -> Color(0xFFF59E0B)
    AppLog.Level.Error -> Color(0xFFEF4444)
}
