package com.inyogeshwar.agentmt.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.desktop.DesktopContainer
import com.inyogeshwar.agentmt.desktop.Platform
import com.inyogeshwar.agentmt.diag.AppLog
import java.io.File

/**
 * Troubleshoot & logs: the in-memory event log (turns, tools, installs, errors) with keys masked, filters, and an export
 * to a masked text file the user can attach to a bug report.
 */
@Composable
fun TroubleshootScreen(c: DesktopContainer) {
    val x = LocalExtra.current
    val entries by AppLog.entries.collectAsState()
    var filter by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    val shown = when (filter) {
        1 -> entries.filter { it.tag == "tool" }
        2 -> entries.filter { it.level != AppLog.Level.Info }
        else -> entries
    }.reversed()

    fun exportText(): String = AppLog.export(
        "AgentMT desktop troubleshooting log\nOS: ${Platform.label} · Java ${System.getProperty("java.version")}\nData folder: ${c.dataDir.path}",
        listOf("Settings" to listOf("Secret guard: ${c.settings.state.value.secretGuard}", "Summarize after: ${c.settings.state.value.compactAtTokens} tokens")),
    )

    Page("Troubleshoot & logs", "What happened in this session. Keys and tokens are masked here and in exports.", actions = {
        OutlinedButton(onClick = {
            val text = exportText()
            val ch = javax.swing.JFileChooser().apply { dialogTitle = "Export log"; selectedFile = File("agentmt-log-${System.currentTimeMillis() / 1000}.txt") }
            if (ch.showSaveDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                status = runCatching { ch.selectedFile.writeText(text); "Saved to ${ch.selectedFile.path}" }.getOrElse { "Could not save: ${it.message}" }
            }
        }) { Icon(Icons.Outlined.Download, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Export") }
        OutlinedButton(onClick = {
            runCatching { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(exportText()), null) }
            status = "Copied the masked log"
        }) { Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Copy") }
        OutlinedButton(onClick = { AppLog.clear(); status = "Cleared" }) { Icon(Icons.Outlined.DeleteSweep, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Clear") }
    }) {
        Row {
            listOf("All (${entries.size})", "Tools", "Problems").forEachIndexed { i, l ->
                FilterChip(filter == i, { filter = i }, label = { Text(l) }); Spacer(Modifier.width(8.dp))
            }
        }
        status?.let { Text(it, color = x.subtle, style = MaterialTheme.typography.bodySmall) }
        Card {
            Box(Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 560.dp).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(10.dp)) {
                SelectionContainer {
                    Column(Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                        if (shown.isEmpty()) Text("Nothing logged yet.", color = x.subtle)
                        shown.take(600).forEach { e ->
                            Text(AppLog.format(e), fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp, color = when (e.level) {
                                AppLog.Level.Error -> MaterialTheme.colorScheme.error
                                AppLog.Level.Warn -> Color(0xFFD08A00)
                                AppLog.Level.Info -> MaterialTheme.colorScheme.onSurface
                            })
                        }
                    }
                }
            }
            Text("Kept in memory for this session (last ${AppLog.CAPACITY} events); nothing is written to disk until you export.", color = x.subtle,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
