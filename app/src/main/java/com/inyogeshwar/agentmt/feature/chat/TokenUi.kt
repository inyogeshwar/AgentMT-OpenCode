package com.inyogeshwar.agentmt.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.agent.TokenUsage
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono

/** "↑ 3.0k  ↓ 6.5k  ⚡ 1.3M · $0.01 · model" under the last answer of a turn; tap for details. */
@Composable
fun UsageRow(u: TokenUsage.Turn) {
    var open by remember { mutableStateOf(false) }
    val extra = LocalExtra.current
    val cost = remember(u) { TokenUsage.cost(u.model, u.input, u.output, u.cached) }
    Row(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { open = true }.padding(horizontal = 4.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        UsageBit(Icons.Outlined.ArrowUpward, TokenUsage.short(u.input))
        UsageBit(Icons.Outlined.ArrowDownward, TokenUsage.short(u.output))
        if (u.cached > 0) UsageBit(Icons.Outlined.Bolt, TokenUsage.short(u.cached))
        cost?.let { Text(TokenUsage.money(it), fontFamily = Mono, fontSize = 10.5.sp, color = extra.subtle) }
        u.model?.let { Text(it.substringAfterLast('/'), fontFamily = Mono, fontSize = 10.5.sp, color = extra.subtle, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)) }
    }
    if (open) ReplyDetailsSheet(u) { open = false }
}

@Composable
private fun UsageBit(icon: ImageVector, value: String) {
    val c = LocalExtra.current.subtle
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(11.dp), tint = c)
        Spacer(Modifier.width(2.dp))
        Text(value, fontFamily = Mono, fontSize = 10.5.sp, color = c)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplyDetailsSheet(u: TokenUsage.Turn, onDismiss: () -> Unit) {
    val cost = TokenUsage.cost(u.model, u.input, u.output, u.cached)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 4.dp)) {
            Text("This reply", style = MaterialTheme.typography.titleLarge)
            Text("What answering used", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            DetailLine("Model", u.model ?: "unknown")
            DetailLine("Model calls", u.calls.toString())
            DetailLine("Input tokens", "%,d".format(u.input))
            if (u.cached > 0) DetailLine("  of which cached", "%,d (%d%%)".format(u.cached, (u.cached * 100 / maxOf(1, u.input))))
            DetailLine("Output tokens", "%,d".format(u.output))
            DetailLine("Total", "%,d".format(u.total))
            DetailLine("Cost", cost?.let { TokenUsage.money(it) + if (it > 0) " (catalog prices)" else "" } ?: "no price known")
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            fontFamily = Mono,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

/** Small ring in the composer: how full the context window is. */
@Composable
fun ContextChip(ctx: TokenUsage.Context, onClick: () -> Unit) {
    val f = ctx.fraction
    val extra = LocalExtra.current
    val color = when { f == null -> MaterialTheme.colorScheme.onSurfaceVariant; f > 0.85f -> extra.toolError; f > 0.6f -> extra.warning; else -> MaterialTheme.colorScheme.secondary }
    Row(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { f ?: 0f }, modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = color,
                trackColor = MaterialTheme.colorScheme.outlineVariant)
        }
        Spacer(Modifier.width(5.dp))
        Text(f?.let { "${(it * 100).toInt()}%" } ?: TokenUsage.short(ctx.used), style = MaterialTheme.typography.labelMedium, fontFamily = Mono)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextSheet(ctx: TokenUsage.Context, compactAt: Int, compacting: Boolean, onCompact: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 4.dp)) {
            Text("Context window", style = MaterialTheme.typography.titleLarge)
            Text(
                (if (ctx.window != null) "${TokenUsage.short(ctx.used)} of ${TokenUsage.short(ctx.window!!.toLong())} tokens" else "${TokenUsage.short(ctx.used)} tokens (window size unknown)") +
                    if (ctx.measured) "" else " · estimated",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            ctx.fraction?.let { f ->
                LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    color = if (f > 0.85f) LocalExtra.current.toolError else MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
            }
            Text("What's in it", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ctx.slices.forEach { DetailLine(it.label, "≈ " + TokenUsage.short(it.tokens)) }
            Spacer(Modifier.height(10.dp))
            Text("AgentMT summarizes older messages automatically near ${TokenUsage.short(compactAt.toLong())} tokens (or 75% of the model's window). " +
                "The chat keeps showing everything; only what is sent gets shorter.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Close") }
                TextButton(onClick = onCompact, enabled = !compacting) { Text(if (compacting) "Compacting…" else "Compact now", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}
