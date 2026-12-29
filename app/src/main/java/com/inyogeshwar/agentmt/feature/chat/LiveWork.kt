package com.inyogeshwar.agentmt.feature.chat

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.agent.tools.BackgroundProcs
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import kotlinx.coroutines.*
import kotlin.math.*

private val VERBS = listOf("Thinking", "Working", "Building", "Puzzling", "Crafting", "Shipping")

/** Six rays that turn and breathe while the agent works. */
@Composable
private fun PulseGlyph() {
    val t = rememberInfiniteTransition(label = "glyph")
    val turn by t.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "turn")
    val breathe by t.animateFloat(0.45f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "breathe")
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(16.dp)) {
        val r = size.minDimension / 2
        repeat(6) { i ->
            val a = Math.toRadians((turn + i * 60).toDouble())
            val len = r * if (i % 2 == 0) breathe else 1.45f - breathe
            drawLine(color, center, center + Offset(cos(a).toFloat() * len, sin(a).toFloat() * len), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
fun WorkingStatus(startedAt: Long, step: String?) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val secs = ((now - startedAt) / 1000).coerceAtLeast(0)
    val time = if (secs < 60) "${secs}s" else "${secs / 60}m ${secs % 60}s"
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.inyogeshwar.agentmt.core.ui.WorkingLogo(28.dp)
        Spacer(Modifier.width(10.dp))
        com.inyogeshwar.agentmt.core.ui.AgentPulse()
        Spacer(Modifier.width(10.dp))
        AnimatedContent(
            targetState = step?.takeIf { it.isNotBlank() } ?: VERBS[((secs / 4) % VERBS.size).toInt()],
            transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
            modifier = Modifier.weight(1f, fill = false),
            label = "verb",
        ) { Text("$it…", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Spacer(Modifier.width(8.dp))
        Text(time, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
}

private data class BgRow(
    val id: Int,
    val command: String,
    val alive: Boolean,
    val tail: String,
    val cwd: String,
    val projectName: String,
    val startedAt: Long,
    val port: Int?,
)

private fun fmtUptime(startedAt: Long): String {
    val s = ((System.currentTimeMillis() - startedAt) / 1000).coerceAtLeast(0)
    return when {
        s < 60 -> "${s}s"
        s < 3600 -> "${s / 60}m ${s % 60}s"
        else -> "${s / 3600}h ${(s % 3600) / 60}m"
    }
}

/** Pill above the composer for run_command background=true servers/jobs; shows ports, folder, uptime, logs, Open & Stop. */
@Composable
fun BackgroundTasksBar(onOpenUrl: ((String) -> Unit)? = null) {
    var rows by remember { mutableStateOf(emptyList<BgRow>()) }
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val extra = LocalExtra.current
    LaunchedEffect(Unit) {
        while (true) {
            rows = withContext(Dispatchers.IO) {
                BackgroundProcs.snapshot().map { b ->
                    val tail = BackgroundProcs.tail(b.id, 1200)
                    BgRow(
                        id = b.id,
                        command = b.command,
                        alive = b.proc.isAlive,
                        tail = tail,
                        cwd = b.cwd,
                        projectName = b.projectName,
                        startedAt = b.startedAt,
                        port = BackgroundProcs.detectPort(b.command, tail),
                    )
                }
            }
            delay(1500)
        }
    }
    val running = rows.count { it.alive }
    val runningPorts = rows.filter { it.alive && it.port != null }.mapNotNull { it.port }.distinct()
    AnimatedVisibility(rows.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer).animateContentSize()
        ) {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (running > 0) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (running > 0) "$running server${if (running > 1) "s" else ""} / task${if (running > 1) "s" else ""} running"
                        else "${rows.size} task${if (rows.size > 1) "s" else ""} finished",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (running > 0 && runningPorts.isNotEmpty()) {
                        Text(
                            runningPorts.joinToString(" · ") { "localhost:$it" },
                            fontFamily = Mono,
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.success,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (running > 1) {
                    TextButton(
                        onClick = { scope.launch(Dispatchers.IO) { BackgroundProcs.stopAll() } },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) { Text("Stop all", color = extra.danger, style = MaterialTheme.typography.labelMedium) }
                } else if (running == 0) {
                    TextButton(
                        onClick = { scope.launch(Dispatchers.IO) { BackgroundProcs.clearExited() } },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) { Text("Clear", style = MaterialTheme.typography.labelMedium) }
                }
                Text(if (open) "Hide" else "View", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp))
            }
            if (open) Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                rows.forEachIndexed { idx, p ->
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    Column(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.command, fontFamily = Mono, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val where = listOfNotNull(
                                    p.projectName.takeIf { it.isNotBlank() },
                                    p.port?.let { "localhost:$it" },
                                    if (p.alive) fmtUptime(p.startedAt) else null,
                                ).joinToString(" · ")
                                if (where.isNotBlank()) Text(where, style = MaterialTheme.typography.labelSmall, color = if (p.alive) extra.success else extra.subtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (p.cwd.isNotBlank()) Text(p.cwd.replace("/storage/emulated/0", "Internal storage"), fontFamily = Mono, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (p.alive && p.port != null && onOpenUrl != null) {
                                TextButton(
                                    onClick = { onOpenUrl("http://localhost:${p.port}") },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                ) { Text("Open") }
                            }
                            if (p.alive) {
                                TextButton(
                                    onClick = { scope.launch(Dispatchers.IO) { BackgroundProcs.stop(p.id) } },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                ) { Text("Stop", color = extra.danger) }
                            } else {
                                Text("Exited", style = MaterialTheme.typography.labelSmall, color = extra.subtle, modifier = Modifier.padding(end = 8.dp))
                            }
                        }
                        val last = p.tail.trimEnd().lines().takeLast(3).joinToString("\n")
                        if (last.isNotBlank()) Text(last, fontFamily = Mono, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
