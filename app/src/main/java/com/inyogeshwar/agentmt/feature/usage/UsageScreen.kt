package com.inyogeshwar.agentmt.feature.usage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.agent.TokenUsage
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.data.db.UsageTotal

/** Where tokens went: per model, per project and per chat (recorded per answer since v0.14). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageScreen(c: AppContainer, onBack: () -> Unit) {
    val byModel by remember { c.db.messages().usageByModel() }.collectAsState(emptyList())
    val byProject by remember { c.db.messages().usageByProject() }.collectAsState(emptyList())
    val byChat by remember { c.db.messages().usageByChat() }.collectAsState(emptyList())
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val totalIn = byModel.sumOf { it.input }; val totalOut = byModel.sumOf { it.output }; val totalCached = byModel.sumOf { it.cached }
    val totalCost = byModel.mapNotNull { TokenUsage.cost(it.label, it.input, it.output, it.cached) }.sum()
    AppScaffold("Usage & tokens", onBack) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Card {
                    Column(Modifier.padding(16.dp)) {
                        Text("All chats", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(TokenUsage.short(totalIn + totalOut) + " tokens", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(6.dp))
                        Text("Input ${TokenUsage.short(totalIn)} · output ${TokenUsage.short(totalOut)}" +
                            (if (totalCached > 0) " · cached ${TokenUsage.short(totalCached)}" else "") +
                            (if (totalCost > 0) " · ≈ ${TokenUsage.money(totalCost)}" else ""),
                            fontFamily = Mono, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Costs use the bundled catalog's list prices; your provider's bill is the source of truth.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("Models", "Projects", "Chats").forEachIndexed { i, l ->
                        SegmentedButton(tab == i, { tab = i }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
                    }
                }
            }
            val list = when (tab) { 0 -> byModel; 1 -> byProject; else -> byChat }
            if (list.isEmpty()) item {
                Text("Nothing recorded yet. Token counts are saved with each answer from v0.14 on.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
            }
            items(list, key = { tab.toString() + it.label + it.calls }) { u -> UsageLine(u, priceModel = if (tab == 0) u.label else null, max = list.maxOf { it.input + it.output }) }
        }
    }
}

@Composable
private fun UsageLine(u: UsageTotal, priceModel: String?, max: Long) {
    val cost = priceModel?.let { TokenUsage.cost(it, u.input, u.output, u.cached) }
    Card {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(u.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(TokenUsage.short(u.input + u.output), fontFamily = Mono, fontSize = 13.sp)
            }
            androidx.compose.material3.LinearProgressIndicator(progress = { ((u.input + u.output).toFloat() / maxOf(1L, max)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            Text("${u.calls} calls · in ${TokenUsage.short(u.input)} · out ${TokenUsage.short(u.output)}" +
                (if (u.cached > 0) " · cached ${TokenUsage.short(u.cached)}" else "") + (cost?.let { " · ${TokenUsage.money(it)}" } ?: ""),
                fontFamily = Mono, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
