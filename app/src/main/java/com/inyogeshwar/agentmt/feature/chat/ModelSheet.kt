package com.inyogeshwar.agentmt.feature.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.core.ui.Pill
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import com.inyogeshwar.agentmt.data.db.RoutingProfileEntity
import org.json.JSONArray

private val EFFORT_DETAILS = listOf(
    Triple("off", "Off", "Direct answers, fastest and cheapest"),
    Triple("auto", "Auto", "Let the model decide when to think"),
    Triple("low", "Low", "Brief reasoning for simple tasks"),
    Triple("medium", "Medium", "Balanced reasoning depth"),
    Triple("high", "High", "Deep reasoning for hard coding tasks"),
)

/**
 * Clean Claude Code-style Model picker:
 * - ONLY providers & models (no Thinking/Effort clutter here).
 * - Dedicated Provider filter chips so you can browse one provider at a time.
 * - Working models in main list; Blocked models in a separate "Blocked (N)" tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSheet(
    choices: List<ModelChoice>,
    current: ModelChoice?,
    onPick: (ModelChoice) -> Unit,
    onManage: () -> Unit,
    profiles: List<RoutingProfileEntity> = emptyList(),
    currentProfile: RoutingProfileEntity? = null,
    onPickProfile: (RoutingProfileEntity?) -> Unit = {},
    recentKeysJson: String = "[]",
    onUnblockModel: ((providerId: String, model: String) -> Unit)? = null,
    onUnblockAll: (() -> Unit)? = null,
    onBlockModel: ((providerId: String, model: String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val extra = LocalExtra.current
    var q by remember { mutableStateOf("") }
    var freeOnly by remember { mutableStateOf(false) }
    var showBlocked by remember { mutableStateOf(false) }
    var providerFilter by remember { mutableStateOf<String?>(null) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val workingChoices = remember(choices) { choices.filterNot { it.blocked } }
    val blockedChoices = remember(choices) { choices.filter { it.blocked } }

    val activeTitle = currentProfile?.name ?: current?.label?.ifBlank { null } ?: "Choose model"
    val activeSub = when {
        currentProfile != null -> "Routing profile"
        current != null && current.model.isNotBlank() -> current.providerName
        else -> "Pick a model or add a provider"
    }

    val recentChoices = remember(recentKeysJson, workingChoices, current, currentProfile) {
        val arr = runCatching { JSONArray(recentKeysJson) }.getOrDefault(JSONArray())
        val map = workingChoices.associateBy { "${it.providerId}\t${it.model}" }
        (0 until arr.length()).mapNotNull { map[arr.optString(it)] }
            .filter { !(currentProfile == null && current?.providerId == it.providerId && current.model == it.model) }
            .take(4)
    }

    val norm = remember { { s: String -> s.lowercase().replace(Regex("[\\s_\\-/]+"), "") } }
    val trimmedQ = q.trim()
    val nq = norm(trimmedQ)
    val providerCounts = remember(workingChoices) {
        workingChoices.groupingBy { it.providerName }.eachCount().toList().sortedBy { it.first.lowercase() }
    }
    val baseList = if (showBlocked) blockedChoices else workingChoices
    val filtered = remember(baseList, freeOnly, providerFilter, trimmedQ, showBlocked) {
        baseList.filter { m ->
            (showBlocked || !freeOnly || m.free) &&
                (providerFilter == null || m.providerName == providerFilter) &&
                (trimmedQ.isEmpty() ||
                    m.model.contains(trimmedQ, true) ||
                    (m.alias?.contains(trimmedQ, true) == true) ||
                    m.providerName.contains(trimmedQ, true) ||
                    norm(m.model).contains(nq) ||
                    (m.alias != null && norm(m.alias).contains(nq)) ||
                    norm(m.providerName).contains(nq))
        }.sortedWith(compareBy({ if (it.free) 0 else 1 }, { it.label.lowercase() }))
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .windowInsetsPadding(
                    androidx.compose.foundation.layout.WindowInsets.ime
                        .union(androidx.compose.foundation.layout.WindowInsets.navigationBars),
                ),
        ) {
            // Compact sticky header with a SINGLE Manage button
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Select model", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${workingChoices.size} working" + if (blockedChoices.isNotEmpty()) " · ${blockedChoices.size} blocked" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onDismiss(); onManage() }) {
                    Icon(Icons.Outlined.Tune, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Manage")
                }
            }

            // ONE single scrollable LazyColumn so dragging ANYWHERE scrolls freely!
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Current active model summary
                item(key = "active") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                            .border(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(8.dp).clip(CircleShape).background(if (currentProfile != null || current != null) extra.success else extra.subtle),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(activeTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(activeSub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        if (currentProfile == null && current != null) Pill("Active", extra.success)
                    }
                }

                // Dedicated Provider filter strip
                if (!showBlocked && providerCounts.isNotEmpty()) {
                    item(key = "providers") {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Providers", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp))
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilterChip(
                                    selected = providerFilter == null,
                                    onClick = { providerFilter = null },
                                    label = { Text("All (${workingChoices.size})", maxLines = 1, softWrap = false) },
                                )
                                providerCounts.forEach { (name, count) ->
                                    FilterChip(
                                        selected = providerFilter == name,
                                        onClick = { providerFilter = if (providerFilter == name) null else name },
                                        label = { Text("$name ($count)", maxLines = 1, softWrap = false) },
                                    )
                                }
                            }
                        }
                    }
                }

                // Search bar
                item(key = "search") {
                    OutlinedTextField(
                        value = q,
                        onValueChange = { q = it },
                        placeholder = {
                            Text(
                                when {
                                    showBlocked -> "Search ${blockedChoices.size} blocked models"
                                    providerFilter != null -> "Search in $providerFilter"
                                    else -> "Search ${workingChoices.size} working models"
                                },
                            )
                        },
                        leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Filled.Close, "Clear", Modifier.size(18.dp)) }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Secondary filter pills: Working / Free / Blocked (N) + Unblock all
                item(key = "filters") {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = !showBlocked && !freeOnly,
                            onClick = { showBlocked = false; freeOnly = false },
                            label = { Text("Working", maxLines = 1, softWrap = false) },
                        )
                        FilterChip(
                            selected = !showBlocked && freeOnly,
                            onClick = { showBlocked = false; freeOnly = !freeOnly },
                            label = { Text("Free only", maxLines = 1, softWrap = false) },
                        )
                        if (blockedChoices.isNotEmpty() || showBlocked) {
                            FilterChip(
                                selected = showBlocked,
                                onClick = { showBlocked = !showBlocked; providerFilter = null },
                                label = { Text("Blocked (${blockedChoices.size})", maxLines = 1, softWrap = false) },
                            )
                        }
                        if (showBlocked && blockedChoices.isNotEmpty() && onUnblockAll != null) {
                            TextButton(onClick = { onUnblockAll(); showBlocked = false }) {
                                Text("Unblock all")
                            }
                        }
                    }
                }

                // Model list
                if (filtered.isEmpty()) {
                    item(key = "empty") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                            Text(
                                when {
                                    showBlocked -> "No blocked models."
                                    workingChoices.isEmpty() -> "No working models yet. Tap Manage above to fetch models."
                                    else -> "No models match \"$trimmedQ\"."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    if (!showBlocked && recentChoices.isNotEmpty() && trimmedQ.isEmpty() && !freeOnly && providerFilter == null) {
                        item(key = "hrecent") { SectionLabel("Recent") }
                        items(recentChoices, key = { "rec:${it.providerId}:${it.model}" }) { m ->
                            CleanModelRow(
                                m = m,
                                selected = false,
                                subtitle = listOfNotNull(m.providerName, if (m.free) "FREE" else null).joinToString(" · "),
                                onClick = { onPick(m); onDismiss() },
                            )
                        }
                    }
                    if (!showBlocked && profiles.isNotEmpty() && trimmedQ.isEmpty() && !freeOnly && providerFilter == null) {
                        item(key = "hp") { SectionLabel("Routing profiles") }
                        items(profiles, key = { "p" + it.id }) { p ->
                            val n = com.inyogeshwar.agentmt.agent.routing.parseCandidates(p.candidatesJson).size
                            Row(
                                Modifier.fillMaxWidth().clickable { onPickProfile(p); onDismiss() }.padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("$n candidates · ${if (p.mode == "pinned") "pinned" else "fallback"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (currentProfile?.id == p.id) Icon(Icons.Filled.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    filtered.groupBy { it.providerName }.toList().sortedWith(
                        compareBy<Pair<String, List<ModelChoice>>> { (_, list) -> if (list.any { it.free }) 0 else 1 }.thenBy { it.first }
                    ).forEach { (provider, list) ->
                        item(key = "h$provider") { SectionLabel("$provider (${list.size})") }
                        items(list, key = { "${if (showBlocked) "blk" else "ok"}:${it.providerId}:${it.model}" }) { m ->
                            if (showBlocked) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Outlined.Block, null, Modifier.size(18.dp), tint = extra.danger)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(m.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            m.blockReason ?: "Marked unavailable",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extra.danger,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (onUnblockModel != null) {
                                        TextButton(onClick = { onUnblockModel(m.providerId, m.model) }) { Text("Unblock") }
                                    }
                                }
                            } else {
                                val selected = currentProfile == null && current?.providerId == m.providerId && current.model == m.model
                                CleanModelRow(
                                    m = m,
                                    selected = selected,
                                    subtitle = listOfNotNull(
                                        m.providerName,
                                        if (m.alias != null) m.model else null,
                                        if (m.vision == true) "vision" else null,
                                    ).joinToString(" · ").ifEmpty { null },
                                    trailingAction = if (onBlockModel != null) ({
                                        IconButton(onClick = { onBlockModel(m.providerId, m.model) }, modifier = Modifier.size(32.dp)) {
                                            Icon(Icons.Outlined.Block, "Block model", Modifier.size(16.dp), tint = extra.subtle)
                                        }
                                    }) else null,
                                    onClick = { onPick(m); onDismiss() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Separate, focused Thinking / Reasoning toggle & effort picker (Claude Code style).
 * Keeps thinking controls cleanly out of the model/provider selector.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThinkingSheet(
    effort: String,
    showThinking: Boolean,
    onEffortChange: (String) -> Unit,
    onShowThinkingChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val thinkingEnabled = !effort.equals("off", ignoreCase = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Thinking", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Extended thinking", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (thinkingEnabled) "Model reasons before answering" else "Off — direct, fastest answers",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                androidx.compose.material3.Switch(
                    checked = thinkingEnabled,
                    onCheckedChange = { on -> onEffortChange(if (on) "medium" else "off") },
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Show thinking in chat", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Display the reasoning box while streaming",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                androidx.compose.material3.Switch(checked = showThinking, onCheckedChange = onShowThinkingChange)
            }
            SectionLabel("Reasoning effort")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EFFORT_DETAILS.forEach { (level, label, hint) ->
                    val selected = effort.equals(level, ignoreCase = true)
                    Surface(
                        onClick = { onEffortChange(level); onDismiss() },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainer,
                        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)) else null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (selected) Icon(Icons.Filled.Check, "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanModelRow(
    m: ModelChoice,
    selected: Boolean,
    subtitle: String?,
    trailingAction: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val extra = LocalExtra.current
    val logoRes = com.inyogeshwar.agentmt.feature.providers.providerLogoRes(m.providerId)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceContainer else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (logoRes != null) {
            com.inyogeshwar.agentmt.feature.providers.ProviderLogo(logoRes, m.providerName, size = 24.dp)
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                m.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (m.free) {
            Spacer(Modifier.width(6.dp))
            Pill("FREE", extra.success)
        }
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Filled.Check, "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        } else {
            trailingAction?.invoke()
        }
    }
}
