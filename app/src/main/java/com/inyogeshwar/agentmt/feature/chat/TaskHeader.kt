package com.inyogeshwar.agentmt.feature.chat

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.agent.tools.TodoTool
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.core.ui.AgentPulse
import com.inyogeshwar.agentmt.core.ui.TagChip
import com.inyogeshwar.agentmt.core.ui.TagEditor
import com.inyogeshwar.agentmt.data.db.SessionRow
import org.json.JSONArray
import org.json.JSONObject

data class Todo(val content: String, val status: String)

fun parseTodos(json: String): List<Todo> = runCatching {
    val a = JSONArray(json)
    (0 until a.length()).mapNotNull { idx ->
        val o = a.optJSONObject(idx) ?: return@mapNotNull null
        val text = o.optString("content").trim()
        if (text.isEmpty()) return@mapNotNull null
        Todo(text, TodoTool.normalizeTodoStatus(o.optString("status")))
    }
}.getOrDefault(emptyList())

fun encodeTodos(list: List<Todo>): String {
    val a = JSONArray()
    list.take(50).forEach { t ->
        val text = t.content.trim().take(200)
        if (text.isNotEmpty()) {
            a.put(JSONObject().put("content", text).put("status", TodoTool.normalizeTodoStatus(t.status)))
        }
    }
    return a.toString()
}

val TASK_STATUSES = listOf("todo" to "To do", "active" to "In progress", "blocked" to "Blocked", "done" to "Done")

@Composable
fun statusTint(status: String) = when (status) {
    "done" -> LocalExtra.current.success
    "blocked" -> LocalExtra.current.danger
    "todo" -> LocalExtra.current.subtle
    else -> MaterialTheme.colorScheme.secondary
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskHeader(
    s: SessionRow,
    tags: List<String>,
    knownTags: List<String>,
    onStatus: (String) -> Unit,
    onInstructions: (String) -> Unit,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    skills: List<String>,
    onSkills: (String) -> Unit,
    onTodos: (String) -> Unit = {},
    compactChecklistOnly: Boolean = false,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var statusMenu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }
    var tagEdit by remember { mutableStateOf(false) }
    var skillEdit by remember { mutableStateOf(false) }

    val todos = remember(s.todosJson) { parseTodos(s.todosJson) }
    val done = todos.count { it.status == "done" }
    val activeCount = todos.count { it.status == "in_progress" }
    val blocked = todos.count { it.status == "blocked" }
    val current = todos.firstOrNull { it.status == "in_progress" }
        ?: todos.firstOrNull { it.status == "blocked" }
        ?: todos.firstOrNull { it.status != "done" }
    val rawProgress = if (todos.isEmpty()) 0f else done.toFloat() / todos.size.toFloat()
    val progress by animateFloatAsState(rawProgress, tween(320), label = "todo_progress")
    val pct = (rawProgress * 100).toInt()
    val allDone = todos.isNotEmpty() && done == todos.size

    val extra = LocalExtra.current
    val statusColor = statusTint(s.status)
    val barColor = if (allDone) extra.success else if (blocked > 0 && activeCount == 0) extra.danger else MaterialTheme.colorScheme.primary

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(Modifier.fillMaxWidth().animateContentSize()) {
            // Header row
            Row(
                Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable { open = !open }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!compactChecklistOnly) {
                    Box {
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(statusColor.copy(alpha = 0.14f))
                                .clickable { statusMenu = true }.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                TASK_STATUSES.firstOrNull { it.first == s.status }?.second ?: s.status,
                                style = MaterialTheme.typography.labelMedium,
                                color = statusColor,
                            )
                        }
                        DropdownMenu(statusMenu, { statusMenu = false }) {
                            TASK_STATUSES.forEach { (k, l) ->
                                DropdownMenuItem({ Text(l) }, onClick = { statusMenu = false; onStatus(k) })
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                } else {
                    Icon(
                        when {
                            allDone -> Icons.Filled.CheckCircle
                            activeCount > 0 -> Icons.Outlined.Timelapse
                            blocked > 0 -> Icons.Outlined.ErrorOutline
                            else -> Icons.Outlined.RadioButtonUnchecked
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = barColor,
                    )
                    Spacer(Modifier.width(10.dp))
                }

                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            todos.isEmpty() -> "Checklist"
                            allDone -> "All ${todos.size} steps done"
                            else -> "$done of ${todos.size} done" +
                                when {
                                    activeCount > 0 -> " · $activeCount active"
                                    blocked > 0 -> " · $blocked blocked"
                                    else -> ""
                                }
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            todos.isEmpty() -> "No steps yet — agent updates progress here"
                            current != null -> current.content
                            else -> "Everything checked off"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (todos.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "$pct%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = barColor,
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(barColor.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                } else if (tags.isNotEmpty() && !compactChecklistOnly) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        tags.first(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (open) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (todos.isNotEmpty()) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(4.dp),
                    color = barColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                )
                Spacer(Modifier.height(if (open) 6.dp else 10.dp))
            }

            if (open) {
                Column(
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Steps (agent)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if (todos.isEmpty()) {
                        Text(
                            "Steps appear here automatically as the agent plans and works.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    } else {
                        todos.forEach { t ->
                            val isActive = t.status == "in_progress"
                            val isBlocked = t.status == "blocked"
                            val isDone = t.status == "done"
                            val rowBg = when {
                                isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                isBlocked -> extra.danger.copy(alpha = 0.08f)
                                else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.50f)
                            }
                            val tint = when {
                                isDone -> extra.success
                                isActive -> MaterialTheme.colorScheme.primary
                                isBlocked -> extra.danger
                                else -> extra.subtle
                            }
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .background(rowBg)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    when {
                                        isDone -> Icons.Filled.CheckCircle
                                        isActive -> Icons.Outlined.Timelapse
                                        isBlocked -> Icons.Outlined.ErrorOutline
                                        else -> Icons.Outlined.RadioButtonUnchecked
                                    },
                                    contentDescription = t.status,
                                    modifier = Modifier.size(18.dp),
                                    tint = tint,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    t.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                    textDecoration = if (isDone) TextDecoration.LineThrough else null,
                                    color = if (isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isActive) {
                                    Spacer(Modifier.width(6.dp))
                                    AgentPulse()
                                } else if (isBlocked) {
                                    Spacer(Modifier.width(6.dp))
                                    Text("Blocked", style = MaterialTheme.typography.labelSmall, color = extra.danger)
                                }
                            }
                        }
                    }

                    if (!compactChecklistOnly) {
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Instructions", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            TextButton(onClick = { editing = s.instructions }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                                Text(if (s.instructions.isBlank()) "Add" else "Edit")
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                                .clickable { editing = s.instructions }.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                s.instructions.ifBlank { "No instructions yet. Add rules the agent must follow for this task." },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (s.instructions.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            tags.forEach { TagChip(it) }
                            TextButton(onClick = { tagEdit = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                                Text(if (tags.isEmpty()) "Add tags" else "Edit tags")
                            }
                            TextButton(onClick = { skillEdit = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                                Text(if (s.skills.isBlank()) "Skills: all" else "Skills: ${s.skills.split(',').count { it.isNotBlank() }}")
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { t ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Task instructions") },
            text = {
                OutlinedTextField(
                    t, { editing = it }, minLines = 4, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("e.g. Use plain HTML/CSS, no frameworks. Keep files under /site.") },
                )
            },
            confirmButton = { TextButton(onClick = { onInstructions(t); editing = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
    if (tagEdit) TagEditor(tags, knownTags, onAdd = onAddTag, onRemove = onRemoveTag) { tagEdit = false }
    if (skillEdit) {
        var sel by remember { mutableStateOf(s.skills.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()) }
        AlertDialog(
            onDismissRequest = { skillEdit = false },
            title = { Text("Skills for this task") },
            text = {
                Column {
                    Text("None selected = every enabled skill is available.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        skills.forEach { n -> FilterChip(n in sel, { sel = if (n in sel) sel - n else sel + n }, label = { Text(n) }) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { onSkills(sel.joinToString(",")); skillEdit = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { skillEdit = false }) { Text("Cancel") } },
        )
    }
}
