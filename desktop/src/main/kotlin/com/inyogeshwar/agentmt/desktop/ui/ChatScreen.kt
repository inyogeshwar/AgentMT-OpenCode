package com.inyogeshwar.agentmt.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.agent.ApprovalAnswer
import com.inyogeshwar.agentmt.agent.LiveTurn
import com.inyogeshwar.agentmt.agent.attachments.Attachment
import com.inyogeshwar.agentmt.agent.attachments.AttachmentCodec
import com.inyogeshwar.agentmt.agent.modelList
import com.inyogeshwar.agentmt.data.db.MessageEntity
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import com.inyogeshwar.agentmt.desktop.DesktopContainer
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(c: DesktopContainer, project: ProjectEntity?, sessionId: String?, onSession: (String) -> Unit, onOpenProviders: () -> Unit) {
    val x = LocalExtra.current
    val scope = rememberCoroutineScope()
    val messages by remember(sessionId) { sessionId?.let { c.db.messages().observe(it) } ?: flowOf(emptyList()) }.collectAsState(emptyList())
    val session by remember(sessionId) { sessionId?.let { c.db.sessions().observe(it) } ?: flowOf(null) }.collectAsState(null)
    val providers by remember { c.db.providers().observeAll() }.collectAsState(emptyList())
    val allLive by c.engine.live.collectAsState()
    val live = sessionId?.let { allLive[it] } ?: LiveTurn()
    val settings by c.settings.state.collectAsState()
    var input by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf(false) }
    val attachments = remember { mutableStateListOf<Attachment>() }
    val listState = rememberLazyListState()
    val showThinking = settings.showThinking

    LaunchedEffect(messages.size, live.streamingText.length / 200, live.approval, live.question) {
        val n = messages.size + 2
        if (n > 0) listState.animateScrollToItem(n - 1)
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty() && attachments.isEmpty()) return
        val files = attachments.toList()
        input = ""; attachments.clear()
        scope.launch {
            val sid = sessionId ?: c.newSession((project ?: c.defaultProject()).id).also(onSession)
            c.engine.send(sid, text, files, plan)
        }
    }

    val secretAll by c.engine.secretNotice.collectAsState()
    val secretNotice = secretAll?.takeIf { it.sessionId == sessionId }
    LaunchedEffect(secretNotice?.at) { if (secretNotice != null) { kotlinx.coroutines.delay(10_000); c.engine.dismissSecretNotice() } }

    Column(Modifier.fillMaxSize()) {
        // Header: title, model, effort, plan
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(session?.title ?: "New chat", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(live.servedBy ?: project?.path.orEmpty(), style = MaterialTheme.typography.labelSmall, color = x.subtle, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            ModelPicker(c, sessionId, session?.providerId, session?.modelId, session?.profileId, onSession = onSession, project = project)
            Spacer(Modifier.width(8.dp))
            EffortPicker(settings.effort) { e -> c.settings.update { it.copy(effort = e) } }
            Spacer(Modifier.width(8.dp))
            FilterChip(plan, { plan = !plan }, label = { Text(if (plan) "Plan" else "Build") })
        }
        HorizontalDivider(color = x.border)
        if (live.running) LinearProgressIndicator(Modifier.fillMaxWidth().heightIn(max = 2.dp), color = x.action)

        // A key pasted into the message was moved to the vault; Undo puts the raw text back if it was not a secret.
        secretNotice?.let { n ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)).padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(n.label, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = { c.engine.undoSecretNotice() }) { Text("Undo") }
                IconButton(onClick = { c.engine.dismissSecretNotice() }, modifier = Modifier.size(28.dp)) { Icon(Icons.Outlined.Close, "Dismiss", Modifier.size(14.dp)) }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (providers.isEmpty()) {
                Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Welcome to AgentMT", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.padding(4.dp))
                    Text("Add a provider and an API key to start. Keys stay encrypted on this computer.", color = x.subtle)
                    Spacer(Modifier.padding(8.dp))
                    Button(onClick = onOpenProviders) { Text("Add a provider") }
                }
            } else if (messages.isEmpty() && !live.running) {
                Column(Modifier.align(Alignment.Center).padding(32.dp).widthIn(max = 560.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("What should we build?", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.padding(4.dp))
                    Text("The agent works in ${project?.path ?: "the project folder"}. It reads and edits files and runs commands " +
                        "in your shell — with your approval for changes.", color = x.subtle)
                }
            }
            SelectionContainer {
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(messages.filter { it.role != "summary" }, key = { it.id }) { m -> MessageRow(c, m) }
                    item("live") { LivePart(live, showThinking) }
                    item("end") { Spacer(Modifier.padding(4.dp)) }
                }
            }
        }

        live.approval?.let { a ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp))
                .background(x.surfaceRaised).border(1.dp, x.warning.copy(alpha = 0.6f), RoundedCornerShape(12.dp)).padding(14.dp)) {
                Text("Allow ${a.toolName}?", fontWeight = FontWeight.SemiBold)
                Text(a.summary, color = x.subtle, style = MaterialTheme.typography.bodySmall)
                a.preview?.takeIf { it.isNotBlank() }?.let { pv ->
                    Spacer(Modifier.padding(3.dp))
                    CodeBlock(pv.take(4000), maxHeight = 220)
                }
                Spacer(Modifier.padding(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { sessionId?.let { c.engine.answer(it, ApprovalAnswer.Once) } }) { Text("Allow once") }
                    OutlinedButton(onClick = { sessionId?.let { c.engine.answer(it, ApprovalAnswer.Always) } }) { Text("Always allow") }
                    TextButton(onClick = { sessionId?.let { c.engine.answer(it, ApprovalAnswer.Deny) } },
                        colors = ButtonDefaults.textButtonColors(contentColor = x.danger)) { Text("Deny") }
                }
            }
        }
        live.question?.let { q ->
            var answer by remember(q.id) { mutableStateOf("") }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp))
                .background(x.surfaceRaised).border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), RoundedCornerShape(12.dp)).padding(14.dp)) {
                Text(q.question, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.padding(3.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    q.options.forEach { o -> AssistChip(onClick = { sessionId?.let { c.engine.answerQuestion(it, o) } }, label = { Text(o) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(answer, { answer = it }, Modifier.weight(1f), placeholder = { Text("Or type an answer") }, singleLine = true)
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { sessionId?.let { c.engine.answerQuestion(it, answer) } }, enabled = answer.isNotBlank()) { Text("Answer") }
                }
            }
        }
        live.error?.let { err ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp))
                .background(x.danger.copy(alpha = 0.12f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(err, Modifier.weight(1f), color = x.danger, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { sessionId?.let { c.engine.clearError(it); c.engine.resume(it, plan) } }) { Text("Continue") }
                IconButton(onClick = { sessionId?.let { c.engine.clearError(it) } }) { Icon(Icons.Outlined.Close, "Dismiss", tint = x.subtle) }
            }
        }

        // Composer
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            if (attachments.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                attachments.forEach { a -> AssistChip(onClick = { attachments.remove(a) }, label = { Text(a.name) },
                    trailingIcon = { Icon(Icons.Outlined.Close, "Remove", Modifier.size(14.dp)) }) }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                IconButton(onClick = {
                    pickFiles().forEach { f -> runCatching { c.importAttachment(f) }.onSuccess { attachments += it } }
                }) { Icon(Icons.Outlined.AttachFile, "Attach files", tint = x.subtle) }
                OutlinedTextField(
                    input, { input = it },
                    Modifier.weight(1f).heightIn(min = 52.dp, max = 220.dp).onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.Enter && !e.isShiftPressed) { send(); true } else false
                    },
                    placeholder = { Text(if (live.running) "Steer the running task…" else if (plan) "Plan mode: discuss without changes…" else "Ask AgentMT to build, fix or explain… (Enter to send, Shift+Enter for a new line)") },
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.width(8.dp))
                if (live.running) FilledIconButton(onClick = { sessionId?.let { c.engine.stop(it) } },
                    colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(containerColor = x.danger)) { Icon(Icons.Outlined.Stop, "Stop") }
                FilledIconButton(onClick = { send() }, enabled = input.isNotBlank() || attachments.isNotEmpty()) {
                    Icon(Icons.AutoMirrored.Outlined.Send, "Send")
                }
            }
            live.notice?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = x.subtle, modifier = Modifier.padding(top = 4.dp, start = 48.dp)) }
        }
    }
}

@Composable
private fun LivePart(live: LiveTurn, showThinking: Boolean) {
    val x = LocalExtra.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showThinking && live.running && live.reasoning.isNotBlank()) {
            Text(live.reasoning.takeLast(1200), style = MaterialTheme.typography.bodySmall, color = x.reasoning.copy(alpha = 0.85f),
                fontFamily = FontFamily.SansSerif)
        }
        if (live.streamingText.isNotBlank()) MarkdownText(live.streamingText)
        live.activeTool?.let { t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(x.action)); Spacer(Modifier.width(8.dp))
                Text(t, style = MaterialTheme.typography.bodySmall, color = x.action)
            }
        }
        live.liveTool?.takeIf { it.outputTail.isNotBlank() }?.let { CodeBlock(it.outputTail.takeLast(2000), maxHeight = 200) }
    }
}

@Composable
private fun MessageRow(c: DesktopContainer, m: MessageEntity) {
    val x = LocalExtra.current
    when (m.role) {
        "user" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Column(Modifier.widthIn(max = 720.dp).clip(RoundedCornerShape(14.dp)).background(x.userBubble).padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(m.text)
                AttachmentCodec.decode(m.attachmentsJson).takeIf { it.isNotEmpty() }?.let { list ->
                    Text(list.joinToString(" · ") { "📎 " + it.name }, style = MaterialTheme.typography.labelSmall, color = x.subtle)
                }
            }
        }
        "assistant" -> if (m.text.isNotBlank()) Column(Modifier.widthIn(max = 900.dp)) {
            MarkdownText(m.text)
            m.routeNote?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = x.subtle) }
        }
        "tool" -> ToolRow(m)
    }
}

@Composable
private fun ToolRow(m: MessageEntity) {
    val x = LocalExtra.current
    var open by remember(m.id) { mutableStateOf(false) }
    val color = when (m.status) { "ok" -> x.success; "denied" -> x.warning; else -> x.danger }
    val arg = runCatching { org.json.JSONObject(m.toolArgs ?: "{}") }.getOrNull()
    val label = arg?.let { a -> listOf("command", "path", "pattern", "url", "query", "name", "task").firstNotNullOfOrNull { k -> a.optString(k).takeIf { it.isNotBlank() } } }.orEmpty()
    Column(Modifier.widthIn(max = 900.dp).clip(RoundedCornerShape(10.dp)).background(x.surfaceRaised).border(1.dp, x.border, RoundedCornerShape(10.dp))) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(color)); Spacer(Modifier.width(8.dp))
            Text(m.toolName ?: "tool", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(label.lineSequence().firstOrNull().orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = x.subtle,
                maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace)
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(16.dp), tint = x.subtle)
        }
        if (open) Box(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) { CodeBlock(m.text.take(20_000), maxHeight = 360) }
    }
}

@Composable
fun CodeBlock(text: String, maxHeight: Int = 400) {
    val x = LocalExtra.current
    Box(Modifier.fillMaxWidth().heightIn(max = maxHeight.dp).clip(RoundedCornerShape(8.dp)).background(x.code)
        .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(10.dp)) {
        Text(text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = x.codeText)
    }
}

/** Light Markdown: fenced code blocks become code boxes; headings and bullets render as plain styled text. */
@Composable
fun MarkdownText(text: String) {
    val parts = remember(text) { splitFences(text) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parts.forEach { (code, body) ->
            if (code) CodeBlock(body.trimEnd(), maxHeight = 480)
            else if (body.isNotBlank()) Text(inlineMarkdown(body.trim('\n')), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp))
        }
    }
}

private fun splitFences(text: String): List<Pair<Boolean, String>> {
    val out = ArrayList<Pair<Boolean, String>>()
    var inCode = false; val buf = StringBuilder()
    text.lines().forEach { line ->
        if (line.trimStart().startsWith("```")) {
            out += inCode to buf.toString(); buf.setLength(0); inCode = !inCode
        } else buf.append(line).append('\n')
    }
    out += inCode to buf.toString()
    return out
}

@Composable
private fun inlineMarkdown(s: String): androidx.compose.ui.text.AnnotatedString {
    val x = LocalExtra.current
    return androidx.compose.ui.text.buildAnnotatedString {
        s.lines().forEachIndexed { li, raw ->
            if (li > 0) append('\n')
            var line = raw
            val heading = Regex("^#{1,6}\\s+").find(line)
            if (heading != null) line = line.removeRange(heading.range)
            if (line.trimStart().startsWith("- ") || line.trimStart().startsWith("* ")) line = line.replaceFirst(Regex("^(\\s*)[-*] "), "$1• ")
            val start = length
            var i = 0
            while (i < line.length) {
                when {
                    line.startsWith("**", i) && line.indexOf("**", i + 2) > 0 -> {
                        val e = line.indexOf("**", i + 2)
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.SemiBold)); append(line.substring(i + 2, e)); pop(); i = e + 2
                    }
                    line[i] == '`' && line.indexOf('`', i + 1) > 0 -> {
                        val e = line.indexOf('`', i + 1)
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontFamily = FontFamily.Monospace, background = x.code, color = x.codeText))
                        append(line.substring(i + 1, e)); pop(); i = e + 1
                    }
                    else -> { append(line[i]); i++ }
                }
            }
            if (heading != null) addStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp), start, length)
        }
    }
}

@Composable
private fun ModelPicker(
    c: DesktopContainer, sessionId: String?, providerId: String?, modelId: String?, profileId: String?,
    onSession: (String) -> Unit, project: ProjectEntity?,
) {
    val scope = rememberCoroutineScope()
    val providers by remember { c.db.providers().observeAll() }.collectAsState(emptyList())
    val profiles by remember { c.db.routing().observeAll() }.collectAsState(emptyList())
    val settings by c.settings.state.collectAsState()
    var open by remember { mutableStateOf(false) }
    val pid = providerId ?: settings.defaultProviderId
    val label = profileId?.let { id -> profiles.firstOrNull { it.id == id }?.let { "Profile: ${it.name}" } }
        ?: (modelId ?: settings.defaultModelId)?.let { m -> (providers.firstOrNull { it.id == pid }?.name?.let { "$it · " } ?: "") + m }
        ?: "Pick a model"
    Box {
        OutlinedButton(onClick = { open = true }) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 280.dp)) }
        DropdownMenu(open, { open = false }, modifier = Modifier.heightIn(max = 520.dp)) {
            if (profiles.isNotEmpty()) {
                Text("Routing profiles", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = LocalExtra.current.subtle)
                profiles.forEach { pr ->
                    DropdownMenuItem(text = { Text(pr.name) }, onClick = {
                        open = false
                        scope.launch {
                            val sid = sessionId ?: c.newSession((project ?: c.defaultProject()).id).also(onSession)
                            c.db.sessions().setProfile(sid, pr.id)
                        }
                    })
                }
                HorizontalDivider()
            }
            providers.filter { it.enabled }.forEach { p ->
                Text(p.name, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = LocalExtra.current.subtle)
                p.modelList().take(60).forEach { m ->
                    DropdownMenuItem(text = { Text(m, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }, onClick = {
                        open = false
                        scope.launch {
                            val sid = sessionId ?: c.newSession((project ?: c.defaultProject()).id).also(onSession)
                            c.db.sessions().pinModel(sid, p.id, m)
                            c.settings.update { it.copy(defaultProviderId = p.id, defaultModelId = m) }
                            c.engine.prewarm(sid, p.id)
                        }
                    })
                }
            }
            if (providers.isEmpty()) DropdownMenuItem(text = { Text("No providers yet") }, onClick = { open = false })
        }
    }
}

@Composable
private fun EffortPicker(effort: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text("Effort: $effort") }
        DropdownMenu(open, { open = false }) {
            listOf("auto", "off", "low", "medium", "high").forEach { e ->
                DropdownMenuItem(text = { Text(e) }, onClick = { open = false; onPick(e) })
            }
        }
    }
}
