package com.inyogeshwar.agentmt.feature.chat

import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Surface
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.Image
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.inyogeshwar.agentmt.agent.attachments.Attachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.inyogeshwar.agentmt.agent.ApprovalAnswer
import com.inyogeshwar.agentmt.agent.PendingApproval
import com.inyogeshwar.agentmt.agent.PendingQuestion
import com.inyogeshwar.agentmt.agent.tools.ToolKind
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import com.inyogeshwar.agentmt.agent.tools.LiveToolState
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.LinearProgressIndicator
import com.inyogeshwar.agentmt.core.ui.Logo
import com.inyogeshwar.agentmt.core.ui.Markdown
import org.json.JSONObject

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UserBubble(text: String, attachments: List<Attachment> = emptyList(), onRewind: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    var selectDialog by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = 52.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), horizontalAlignment = Alignment.End) {
        var viewing by remember { mutableStateOf<java.io.File?>(null) }
        attachments.forEach { a ->
            val file = java.io.File(ctx.filesDir, a.path)
            if (a.kind == "image") AttachmentThumb(a) { viewing = file } else Row(
                Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                    .clickable(enabled = file.exists()) { FileOpener.open(ctx, file) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(attachmentIcon(a.kind), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(a.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${a.kind.uppercase()} · ${com.inyogeshwar.agentmt.agent.tools.humanSize(a.size)}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        viewing?.let { f -> ImageViewer(f) { viewing = null } }
        if (text.isNotBlank()) Box {
            val bubble = LocalExtra.current.userBubble
            val linkColor = MaterialTheme.colorScheme.primary
            val urlRx = remember { Regex("https?://[^\\s<>\"')]+") }
            val annotated = remember(text, linkColor) {
                buildAnnotatedString {
                    var cursor = 0
                    for (m in urlRx.findAll(text)) {
                        if (m.range.first > cursor) append(text.substring(cursor, m.range.first))
                        val url = m.value.trimEnd('.', ',', ';', ':')
                        pushLink(
                            androidx.compose.ui.text.LinkAnnotation.Url(
                                url,
                                androidx.compose.ui.text.TextLinkStyles(
                                    androidx.compose.ui.text.SpanStyle(
                                        color = linkColor,
                                        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                                    )
                                ),
                            )
                        )
                        append(url)
                        pop()
                        cursor = m.range.first + url.length
                    }
                    if (cursor < text.length) append(text.substring(cursor))
                }
            }
            Text(
                annotated,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp),
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp))
                    .background(bubble)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuOpen = true
                        },
                    )
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Copy message") },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp)) },
                    onClick = {
                        menuOpen = false
                        clipboard.setText(AnnotatedString(text))
                        android.widget.Toast.makeText(ctx, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Select text") },
                    leadingIcon = { Icon(Icons.Outlined.SelectAll, null, Modifier.size(18.dp)) },
                    onClick = { menuOpen = false; selectDialog = true },
                )
                if (onRewind != null) {
                    DropdownMenuItem(
                        text = { Text("Edit & rewind") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp)) },
                        onClick = { menuOpen = false; onRewind() },
                    )
                }
            }
        }
        if (selectDialog) {
            AlertDialog(
                onDismissRequest = { selectDialog = false },
                title = { Text("Select text") },
                text = {
                    SelectionContainer {
                        Text(
                            text,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(text))
                        android.widget.Toast.makeText(ctx, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                        selectDialog = false
                    }) { Text("Copy all") }
                },
                dismissButton = { TextButton(onClick = { selectDialog = false }) { Text("Close") } },
            )
        }
    }
}

@Composable
private fun AttachmentThumb(a: Attachment, onOpen: () -> Unit = {}) {
    val ctx = LocalContext.current
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, a.path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val f = java.io.File(ctx.filesDir, a.path)
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.path, o)
                var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 600) s *= 2
                BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
            }.getOrNull()
        }
    }
    bmp?.let { Image(it, a.name, contentScale = ContentScale.Crop, modifier = Modifier.padding(bottom = 6.dp).size(180.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpen)) }
}

fun attachmentIcon(kind: String): ImageVector = when (kind) {
    "image" -> Icons.Outlined.Image
    "pdf" -> Icons.Outlined.PictureAsPdf
    "text" -> Icons.Outlined.Description
    else -> Icons.Outlined.AttachFile
}

@Composable
fun AssistantBlock(
    text: String, showAvatar: Boolean, streaming: Boolean = false, routeNote: String? = null,
    onCopy: (() -> Unit)? = null, onShare: (() -> Unit)? = null, onRetry: (() -> Unit)? = null,
    filesRoot: String? = null, usage: (@Composable () -> Unit)? = null,
) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 6.dp)) {
        if (showAvatar) {
            if (streaming) com.inyogeshwar.agentmt.core.ui.WorkingLogo(22.dp, Modifier.padding(bottom = 8.dp))
            else Logo(22.dp, Modifier.padding(bottom = 8.dp))
        }
        if (streaming) StreamingMarkdown(text) else Markdown(text)
        if (!streaming) MessageFiles(text, filesRoot)
        usage?.invoke()
        if (onCopy != null || onShare != null || onRetry != null || routeNote != null) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                onCopy?.let { cb ->
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { cb(); copied = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (copied) Icons.Filled.Check else Icons.Outlined.ContentCopy,
                            "Copy",
                            Modifier.size(15.dp),
                            tint = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (copied) {
                            Spacer(Modifier.width(4.dp))
                            Text("Copied", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                onShare?.let { MiniAction(Icons.Outlined.Share, "Share", it) }
                onRetry?.let { MiniAction(Icons.Outlined.Refresh, "Retry", it) }
                routeNote?.let {
                    Text(it, fontFamily = Mono, fontSize = 10.5.sp, color = LocalExtra.current.subtle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp).weight(1f, fill = false))
                }
            }
        }
    }
}

/**
 * Markdown for a growing answer: finished paragraphs are parsed once and kept, only the paragraph being written is
 * re-parsed per update. Includes a smooth breathing cursor & subtle content-size animation (Claude/ChatGPT style).
 */
@Composable
private fun StreamingMarkdown(text: String) {
    val cut = remember(text.length / 64) { stableCut(text) }
    val stable = text.substring(0, cut)
    val tail = text.substring(cut).trimStart('\n')
    Column(
        Modifier.animateContentSize(
            animationSpec = androidx.compose.animation.core.tween(
                durationMillis = 110,
                easing = androidx.compose.animation.core.FastOutSlowInEasing,
            ),
        ),
    ) {
        if (stable.isNotBlank()) {
            val s = remember(stable) { stable }
            Markdown(s)
            Spacer(Modifier.height(10.dp))
        }
        if (tail.isNotBlank()) {
            Markdown(healStreamingMarkdown(tail))
        }
        StreamingIndicator(showLabel = tail.isBlank() && stable.isBlank())
    }
}

/** Auto-closes dangling fences, inline code, or bold markers while streaming to prevent layout flicker. */
private fun healStreamingMarkdown(raw: String): String {
    var out = raw
    val fenceCount = Regex("(?m)^\\s*```").findAll(out).count()
    if (fenceCount % 2 == 1) {
        return "$out\n```"
    }
    val backticks = out.count { it == '`' }
    if (backticks % 2 == 1) out += "`"
    val bolds = Regex("\\*\\*").findAll(out).count()
    if (bolds % 2 == 1) out += "**"
    return out
}

@Composable
private fun StreamingIndicator(showLabel: Boolean) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "streamPulse")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(620, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "streamAlpha",
    )
    val scale by transition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.15f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(620, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "streamScale",
    )
    Row(
        modifier = Modifier.padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(8.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        if (showLabel) {
            Text(
                "Writing…",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = Mono,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f + 0.5f * alpha),
            )
        }
    }
}

/** End of the last complete block (a blank line outside a code fence), or 0. */
internal fun stableCut(text: String): Int {
    var fences = 0; var i = 0; var cut = 0
    while (i < text.length) {
        if (text.startsWith("```", i) && (i == 0 || text[i - 1] == '\n')) { fences++; i += 3; continue }
        if (fences % 2 == 0 && text.startsWith("\n\n", i)) cut = i
        i++
    }
    return cut
}

@Composable
private fun MiniAction(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

fun toolIcon(name: String): ImageVector = when {
    name.startsWith("mcp__") -> Icons.Outlined.Extension
    name == "read_file" -> Icons.Outlined.Description
    name == "write_file" -> Icons.AutoMirrored.Outlined.NoteAdd
    name == "edit_file" -> Icons.Outlined.EditNote
    name == "run_command" -> Icons.Outlined.Terminal
    name == "list_dir" -> Icons.Outlined.FolderOpen
    name == "glob" || name == "grep" -> Icons.Outlined.Search
    name == "web_search" -> Icons.Outlined.TravelExplore
    name == "web_fetch" || name == "browser" || name == "browser_read" -> Icons.Outlined.Language
    name == "load_skill" -> Icons.Outlined.AutoStories
    name == "update_todos" -> Icons.Outlined.Checklist
    else -> Icons.Outlined.Extension
}

fun toolLabel(name: String, args: String): String {
    val a = runCatching { JSONObject(args) }.getOrDefault(JSONObject())
    return when (name) {
        "read_file" -> "Read ${a.optString("path")}"
        "write_file" -> "Write ${a.optString("path")}"
        "edit_file" -> "Edit ${a.optString("path")}"
        "list_dir" -> "List ${a.optString("path", ".").ifEmpty { "." }}"
        "glob" -> "Find ${a.optString("pattern")}"
        "grep" -> "Search “${a.optString("pattern")}”"
        "run_command" -> "$ ${a.optString("command")}"
        "web_search" -> "Search “${a.optString("query")}”"
        "web_fetch" -> "Fetch ${a.optString("url")}"
        "browser" -> when (a.optString("action")) {
            "open" -> "Browser open ${a.optString("url")}"
            "autofill" -> "Browser blind-autofill"
            "list_logins" -> "Browser saved logins"
            else -> "Browser ${a.optString("action")}"
        }
        "browser_read" -> "Read browser page"
        "load_skill" -> "Use skill ${a.optString("name")}"
        "update_todos" -> a.optJSONArray("todos")?.let { t -> "Checklist ${(0 until t.length()).count { t.optJSONObject(it)?.optString("status") == "done" }}/${t.length()}" } ?: "Checklist"
        else -> if (name.startsWith("mcp__")) name.split("__").drop(1).joinToString(" · ") else name
    }
}

/** Computes added/removed line counts for file-editing tools from real args/diff output. */
internal fun toolDiffCounts(name: String, args: String, output: String?): Pair<Int, Int>? {
    if (name !in setOf("edit_file", "write_file", "patch", "apply_patch", "create_file")) return null
    val o = runCatching { JSONObject(args) }.getOrNull()
    return when (name) {
        "edit_file" -> {
            val oldText = o?.optString("old_string").orEmpty().ifEmpty { o?.optString("old_text").orEmpty() }
            val newText = o?.optString("new_string").orEmpty().ifEmpty { o?.optString("new_text").orEmpty() }
            val oldLines = if (oldText.isEmpty()) 0 else oldText.lines().size
            val newLines = if (newText.isEmpty()) 0 else newText.lines().size
            if (oldLines == 0 && newLines == 0) null else newLines to oldLines
        }
        "write_file", "create_file" -> {
            val content = o?.optString("content").orEmpty().ifEmpty { o?.optString("Content").orEmpty() }
            val n = if (content.isEmpty()) 0 else content.lines().size
            if (n == 0) null else n to 0
        }
        "patch", "apply_patch" -> {
            val text = o?.optString("patchText").orEmpty().ifBlank { o?.optString("patch").orEmpty() }.ifBlank { output.orEmpty() }
            var add = 0; var del = 0
            text.lineSequence().forEach { line ->
                when {
                    line.startsWith("+++") || line.startsWith("---") || line.startsWith("***") -> Unit
                    line.startsWith("+") -> add++
                    line.startsWith("-") -> del++
                }
            }
            if (add == 0 && del == 0) null else add to del
        }
        else -> null
    }
}

/** Formats file edits/writes/patches into a unified diff string for inline previews and expanded cards. */
internal fun toolDiffText(name: String, args: String, output: String?): String {
    val o = runCatching { JSONObject(args) }.getOrNull()
    return when (name) {
        "edit_file" -> {
            val oldText = o?.optString("old_string").orEmpty().ifEmpty { o?.optString("old_text").orEmpty() }
            val newText = o?.optString("new_string").orEmpty().ifEmpty { o?.optString("new_text").orEmpty() }
            buildString {
                oldText.lineSequence().take(40).forEach { append("- ").append(it).append('\n') }
                newText.lineSequence().take(40).forEach { append("+ ").append(it).append('\n') }
            }.trimEnd()
        }
        "write_file", "create_file" -> {
            val content = o?.optString("content").orEmpty().ifEmpty { o?.optString("Content").orEmpty() }
            content.lineSequence().take(60).joinToString("\n") { "+ $it" }
        }
        "patch", "apply_patch" -> {
            o?.optString("patchText").orEmpty().ifBlank { o?.optString("patch").orEmpty() }.ifBlank { output.orEmpty() }
        }
        else -> output.orEmpty()
    }
}

private fun toolCompactActionAndTarget(name: String, args: String): Pair<String, String> {
    val o = runCatching { JSONObject(args) }.getOrNull()
    val path = o?.optString("path").orEmpty().ifBlank { o?.optString("file").orEmpty() }
    val baseName = path.substringAfterLast('/').ifBlank { path }
    return when (name) {
        "read_file" -> {
            val off = o?.optInt("offset", 0) ?: 0
            val lim = o?.optInt("limit", 0) ?: 0
            val range = if (off > 0 && lim > 0) " (L$off–${off + lim})" else ""
            "Read" to (baseName + range)
        }
        "write_file", "create_file" -> "Write" to baseName
        "edit_file" -> "Edit" to baseName
        "patch", "apply_patch" -> {
            val pText = o?.optString("patchText").orEmpty()
            val firstFile = pText.lineSequence()
                .firstOrNull { it.startsWith("*** Update File:") || it.startsWith("*** Add File:") || it.startsWith("--- ") }
                ?.substringAfter(':')?.substringAfter("--- ")?.trim()?.substringAfterLast('/').orEmpty()
            "Patch" to (baseName.ifBlank { firstFile }.ifBlank { "files" })
        }
        "list_dir" -> "List" to (path.ifBlank { "." })
        "glob" -> "Find files" to o?.optString("pattern").orEmpty()
        "grep" -> "Search code" to o?.optString("pattern").orEmpty()
        "run_command", "shell" -> "Run" to o?.optString("command").orEmpty().ifBlank { o?.optString("CommandLine").orEmpty() }.lineSequence().firstOrNull().orEmpty()
        "web_search" -> "Web search" to o?.optString("query").orEmpty()
        "web_fetch" -> "Fetch" to o?.optString("url").orEmpty().removePrefix("https://").removePrefix("http://")
        "browser" -> "Browser" to o?.optString("action").orEmpty().ifBlank { o?.optString("url").orEmpty() }
        "load_skill" -> "Skill" to o?.optString("name").orEmpty()
        else -> name.replace('_', ' ').replaceFirstChar { it.uppercase() } to toolLabel(name, args)
    }
}

@Composable
private fun CoralTimelineRail(
    dotColor: Color,
    pulseDot: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val railColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    val alpha = if (pulseDot) {
        val p by rememberInfiniteTransition(label = "railPulse").animateFloat(
            0.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "railAlpha",
        )
        p
    } else 1f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 14.dp)
            .drawBehind {
                val x = 8.dp.toPx()
                val dotY = 26.dp.toPx().coerceAtMost(size.height / 2f)
                drawLine(railColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.6.dp.toPx())
                drawCircle(dotColor.copy(alpha = alpha), radius = 4.dp.toPx(), center = Offset(x, dotY))
            }
            .padding(start = 22.dp, top = 4.dp, bottom = 4.dp),
        content = content,
    )
}

@Composable
fun ToolStepRow(item: ChatItem.ToolStep, running: Boolean) {
    var open by rememberSaveable(item.key) { mutableStateOf(false) }
    val extra = LocalExtra.current
    val chevron by animateFloatAsState(if (open) 180f else 0f, tween(180), label = "toolChevron")
    val isActive = item.status == null && running

    val stateColor = when {
        isActive -> extra.toolRunning
        item.status == "ok" -> extra.toolSuccess
        item.status == "denied" -> extra.warning
        item.status == "error" -> extra.toolError
        else -> extra.subtle
    }
    val (action, target) = remember(item.name, item.args) { toolCompactActionAndTarget(item.name, item.args) }
    val diff = remember(item.name, item.args, item.output) { toolDiffCounts(item.name, item.args, item.output) }
    val isShell = item.name == "run_command" || item.name == "shell"
    val isWrite = item.name in setOf("write_file", "edit_file", "apply_patch", "patch", "create_file")
    val isDarkCard = isShell || isWrite

    val cardBg = if (isDarkCard) Color(0xFF1B1A18) else MaterialTheme.colorScheme.surfaceContainerLow
    val cardFg = if (isDarkCard) Color(0xFFF3EFEA) else MaterialTheme.colorScheme.onSurface
    val cardMuted = if (isDarkCard) Color(0xFFA8A39B) else MaterialTheme.colorScheme.onSurfaceVariant
    val cardBorder = if (isDarkCard) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
    val boxBg = if (isDarkCard) Color(0xFF131210) else extra.code
    val boxText = if (isDarkCard) Color(0xFFE8E4DC) else extra.codeText
    val badgeBg = stateColor.copy(alpha = if (isDarkCard) 0.18f else 0.12f)
    val statusText = when {
        isActive -> "Running"
        item.status == "ok" -> "Completed"
        item.status == "denied" -> "Denied"
        item.status == "error" -> "Failed"
        else -> null
    }
    val titleText = when {
        isShell && isActive -> "Running command"
        isShell -> "Terminal command"
        item.name == "edit_file" || item.name == "patch" || item.name == "apply_patch" -> "Edit code"
        item.name == "write_file" || item.name == "create_file" -> "Write file"
        item.name == "read_file" -> "Read files"
        else -> action
    }

    CoralTimelineRail(dotColor = if (isActive) MaterialTheme.colorScheme.primary else stateColor, pulseDot = isActive) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(0.9.dp, cardBorder, RoundedCornerShape(18.dp))
            .animateContentSize(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable { open = !open }
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(badgeBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(toolIcon(item.name), null, Modifier.size(17.dp), tint = stateColor)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    titleText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cardFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (target.isNotBlank()) {
                    Text(
                        target,
                        fontFamily = Mono,
                        fontSize = 11.5.sp,
                        color = cardMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (diff != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    buildString {
                        if (diff.first > 0) append("+${diff.first}")
                        if (diff.first > 0 && diff.second > 0) append(" ")
                        if (diff.second > 0) append("−${diff.second}")
                    },
                    fontFamily = Mono,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (diff.first >= diff.second) extra.toolSuccess else extra.toolError,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(6.dp))
            when {
                isActive -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.8.dp, color = stateColor)
                item.status == "ok" -> Icon(Icons.Filled.Check, statusText, Modifier.size(16.dp), tint = extra.toolSuccess)
                item.status == "denied" -> Icon(Icons.Filled.Block, statusText, Modifier.size(15.dp), tint = stateColor)
                item.status == "error" -> Icon(Icons.Filled.ErrorOutline, statusText, Modifier.size(16.dp), tint = extra.toolError)
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Filled.KeyboardArrowDown,
                if (open) "Collapse" else "Expand",
                Modifier.size(18.dp).rotate(chevron),
                tint = cardMuted,
            )
        }

        if (!open && isDarkCard) {
            val previewLines = remember(item.name, item.args, item.output) {
                if (isWrite) {
                    val diffSrc = toolDiffText(item.name, item.args, item.output)
                    val lines = diffSrc.lines().filter { it.isNotBlank() }
                    val del = lines.filter { it.startsWith("-") }.take(2)
                    val add = lines.filter { it.startsWith("+") }.take(3)
                    (del + add).ifEmpty { item.output?.trim()?.lines()?.take(3).orEmpty() }
                } else {
                    item.output?.trim()?.lines()?.filter { it.isNotBlank() }?.take(3).orEmpty()
                }
            }
            if (previewLines.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 13.dp, end = 13.dp, bottom = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    previewLines.forEach { ln ->
                        val lineColor = when {
                            ln.startsWith("+") -> Color(0xFF4ADE80)
                            ln.startsWith("-") -> Color(0xFFFB7185)
                            else -> cardMuted
                        }
                        Text(
                            ln,
                            fontFamily = Mono,
                            fontSize = 11.sp,
                            lineHeight = 15.5.sp,
                            color = lineColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (open) {
            val formattedInput = remember(item.name, item.args) {
                runCatching { JSONObject(item.args).toString(2) }.getOrDefault(item.args).ifBlank { "(none)" }
            }
            val outText = remember(item.name, item.args, item.output) {
                val raw = item.output?.take(6000)?.ifBlank { "(no output)" } ?: "…"
                if (isWrite) {
                    val diffSrc = toolDiffText(item.name, item.args, item.output)
                    if (diffSrc.isNotBlank()) "$diffSrc\n\n$raw".trim() else raw
                } else raw
            }
            Column(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ToolDetailBox(
                    label = "INPUT",
                    content = AnnotatedString(formattedInput),
                    surfaceColor = boxBg,
                    textColor = boxText,
                    borderColor = cardBorder,
                )
                ToolDetailBox(
                    label = "OUTPUT",
                    content = if (isWrite) diffColored(outText) else AnnotatedString(outText),
                    surfaceColor = boxBg,
                    textColor = boxText,
                    borderColor = cardBorder,
                )
            }
        }

        if (isActive) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = stateColor,
                trackColor = stateColor.copy(alpha = 0.16f),
            )
        }
    }
    }
}

@Composable
private fun ToolDetailBox(
    label: String,
    content: AnnotatedString,
    surfaceColor: Color,
    textColor: Color,
    borderColor: Color,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(surfaceColor)
            .border(0.7.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            label,
            fontFamily = Mono,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SelectionContainer {
            Text(
                content,
                fontFamily = Mono,
                fontSize = 11.5.sp,
                lineHeight = 16.5.sp,
                color = textColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState()),
                softWrap = false,
            )
        }
    }
}

@Composable
fun LiveTerminalCard(state: LiveToolState) {
    val extra = LocalExtra.current
    var expanded by remember { mutableStateOf(true) }
    var now by remember(state.startedAt) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val elapsedSec = ((now - state.startedAt) / 1000L).coerceAtLeast(0L)
    val quietSec = ((now - state.lastOutputAt) / 1000L).coerceAtLeast(0L)
    val timerText = "${elapsedSec / 60}:${(elapsedSec % 60).toString().padStart(2, '0')}"
    val logScroll = rememberScrollState()
    LaunchedEffect(state.outputTail.length) {
        logScroll.scrollTo(logScroll.maxValue)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(0.9.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f), RoundedCornerShape(18.dp))
            .animateContentSize(),
    ) {
        Row(
            Modifier.clickable { expanded = !expanded }.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(extra.toolRunning.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Terminal, null, Modifier.size(17.dp), tint = extra.toolRunning)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Running command",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Live · $timerText · ${state.lines} ${if (state.lines == 1) "line" else "lines"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.toolRunning,
                    fontWeight = FontWeight.Medium,
                )
            }
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.8.dp, color = extra.toolRunning)
            Spacer(Modifier.width(6.dp))
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(extra.code)
                    .border(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (quietSec >= 6L && state.lines == 0) {
                    Text(
                        "Still working (${quietSec}s with no new line yet)...",
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.warning,
                    )
                }
                Text(
                    "$ ${state.command.ifBlank { state.toolName }}",
                    fontFamily = Mono,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = extra.toolSuccess,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    state.outputTail.ifBlank { "Waiting for output..." },
                    fontFamily = Mono,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = if (state.outputTail.isBlank()) extra.codeText.copy(alpha = 0.55f) else extra.codeText,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(logScroll),
                )
            }
        }
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().height(2.5.dp),
            color = extra.toolRunning,
            trackColor = extra.toolRunning.copy(alpha = 0.16f),
        )
    }
}

@Composable
fun LiveStatus(text: String, icon: ImageVector = Icons.Outlined.Psychology) {
    val extra = LocalExtra.current
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(50)).background(extra.action.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 1.8.dp, color = extra.action)
        Spacer(Modifier.width(10.dp))
        Icon(icon, null, Modifier.size(15.dp), tint = extra.action)
        Spacer(Modifier.width(7.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ReasoningBox(text: String, active: Boolean = false) {
    var open by rememberSaveable { mutableStateOf(false) }
    val extra = LocalExtra.current
    val chevron by animateFloatAsState(if (open) 180f else 0f, tween(180), label = "thinkChevron")
    val preview = text.takeLast(140).replace("\n", " ").trim()
    CoralTimelineRail(dotColor = MaterialTheme.colorScheme.primary, pulseDot = active) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f), RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .animateContentSize(),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Psychology, null, Modifier.size(16.dp), tint = extra.reasoning)
            Spacer(Modifier.width(8.dp))
            Text(
                if (active) "Thinking…" else if (open || preview.isBlank()) "Thinking" else preview,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(16.dp).rotate(chevron), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) {
            Text(
                text.takeLast(2000),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                    .drawBehind {
                        drawLine(extra.reasoning.copy(alpha = 0.35f), Offset(0f, 0f), Offset(0f, size.height), 2.dp.toPx())
                    }
                    .padding(start = 10.dp),
            )
        }
    }
    }
}

/** Clozed-style end-of-turn summary pill: "14 Code edits  |  24 Commands". */
@Composable
fun TurnSummaryPill(edits: Int, commands: Int) {
    if (edits <= 0 && commands <= 0) return
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (edits > 0) {
                Column {
                    Text(edits.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text("Code edits", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (commands > 0) {
                Column {
                    Text(commands.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text("Commands", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun ModeSwitchCard(onSwitch: () -> Unit, onStay: () -> Unit) {
    val extra = LocalExtra.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, extra.warning.copy(alpha = 0.55f), RoundedCornerShape(18.dp)).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).background(extra.warning.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Shield, null, Modifier.size(18.dp), tint = extra.warning)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Switch to Build mode?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("The agent can now edit files, run commands and call cloud tools. Plan mode restrictions are lifted.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            TextButton(onClick = onStay) { Text("Stay in Plan") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onSwitch) { Text("Switch to Build") }
        }
    }
}

@Composable
fun ApprovalCard(a: PendingApproval, onAnswer: (ApprovalAnswer) -> Unit) {
    val extra = LocalExtra.current
    val verb = when (a.kind) {
        ToolKind.Write -> "Allow this change?"
        ToolKind.Execute -> "Run this command?"
        ToolKind.Network -> "Allow network access?"
        ToolKind.Read -> "Allow reading?"
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, extra.warning.copy(alpha = 0.55f), RoundedCornerShape(18.dp)).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).background(extra.warning.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Shield, null, Modifier.size(18.dp), tint = extra.warning)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(verb, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(toolLabel(a.toolName, "{}").takeIf { a.toolName.startsWith("mcp__") } ?: a.summary,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        a.preview?.takeIf { it.isNotBlank() }?.let { pv ->
            Spacer(Modifier.size(12.dp))
            Text(
                diffColored(pv), fontFamily = Mono, fontSize = 12.sp, lineHeight = 17.sp, softWrap = false,
                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp).clip(RoundedCornerShape(12.dp)).background(extra.code)
                    .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(12.dp),
            )
        }
        Spacer(Modifier.size(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { onAnswer(ApprovalAnswer.Deny) }, modifier = Modifier.weight(1f)) { Text("Deny") }
            Button(onClick = { onAnswer(ApprovalAnswer.Once) }, modifier = Modifier.weight(1f)) { Text("Allow") }
        }
        TextButton(onClick = { onAnswer(ApprovalAnswer.Always) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Always allow ${if (a.kind == ToolKind.Execute) "this command" else "this"}", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun QuestionCard(q: PendingQuestion, onAnswer: (String) -> Unit) {
    var text by rememberSaveable(q.id) { mutableStateOf("") }
    fun submit() { if (text.isNotBlank()) onAnswer(text.trim()) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(20.dp)).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.HelpOutline, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Needs your input", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("Pick an answer or type your own", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.size(12.dp))
        SelectionContainer { Text(q.question, style = MaterialTheme.typography.bodyLarge) }
        if (q.options.isNotEmpty()) {
            Spacer(Modifier.size(12.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                q.options.forEachIndexed { i, option ->
                    Surface(
                        onClick = { onAnswer(option) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                                Text(('A' + i.coerceAtMost(25)).toString(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(option, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.size(12.dp))
        OutlinedTextField(
            value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Type your own answer") }, maxLines = 4, shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onAnswer("(skipped)") }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Skip") }
            Spacer(Modifier.width(6.dp))
            Button(onClick = { submit() }, enabled = text.isNotBlank(), shape = RoundedCornerShape(12.dp)) { Text("Send") }
        }
    }
}

@Composable
fun diffColored(text: String): AnnotatedString {
    val extra = LocalExtra.current
    return buildAnnotatedString {
        text.lines().forEachIndexed { i, l ->
            val col = when {
                l.startsWith("+") -> extra.success
                l.startsWith("-") -> extra.danger
                l.startsWith("@@") -> extra.subtle
                else -> extra.codeText
            }
            withStyle(SpanStyle(color = col)) { append(l) }
            if (i < text.lines().size - 1) append('\n')
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ErrorCard(message: String, onRetry: () -> Unit, onDismiss: () -> Unit, onFix: (() -> Unit)?, onContinue: (() -> Unit)? = null) {
    val extra = LocalExtra.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(18.dp))
            .background(extra.danger.copy(alpha = 0.10f))
            .border(1.dp, extra.danger.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.ErrorOutline, null, tint = extra.danger, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { Text("Dismiss", maxLines = 1) }
            if (onFix != null) {
                TextButton(onClick = onFix, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { Text("Open providers", maxLines = 1) }
            }
            if (onContinue != null) {
                TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) { Text("Restart", maxLines = 1) }
                Button(
                    onClick = onContinue,
                    colors = ButtonDefaults.buttonColors(containerColor = extra.danger.copy(alpha = 0.90f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) { Text("Continue", maxLines = 1) }
            } else {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = extra.danger.copy(alpha = 0.90f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) { Text("Retry", maxLines = 1) }
            }
        }
    }
}

/** "Worked 12s · 3 tool calls · 2 steps": AntiGem-style pill card with visible Edit/Read/Search/Run breakdown + expand + Summary sheet. */
@Composable
fun ActivityRow(item: ChatItem.Activity, running: Boolean) {
    val active = running && item.steps.any { it.status == null }
    var open by rememberSaveable(item.key) { mutableStateOf(false) }
    var showSummary by rememberSaveable(item.key) { mutableStateOf(false) }
    val expanded = open || active
    val extra = LocalExtra.current
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, tween(180), label = "activityChevron")
    val breakdown = remember(item.steps) {
        var edits = 0; var reads = 0; var searches = 0; var cmds = 0
        var addTotal = 0; var delTotal = 0
        item.steps.forEach { s ->
            when (s.name) {
                "edit_file", "write_file", "patch", "apply_patch", "create_file" -> {
                    edits++
                    toolDiffCounts(s.name, s.args, s.output)?.let { (a, d) -> addTotal += a; delTotal += d }
                }
                "read_file", "list_dir" -> reads++
                "grep", "glob", "web_search", "web_fetch" -> searches++
                "run_command", "shell" -> cmds++
            }
        }
        listOfNotNull(
            if (edits > 0) "Edit $edits" + (if (addTotal > 0 || delTotal > 0) " (+$addTotal −$delTotal)" else "") else null,
            if (searches > 0) "Search $searches" else null,
            if (reads > 0) "Read $reads" else null,
            if (cmds > 0) "Run $cmds" else null,
        ).joinToString(" · ")
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).animateContentSize(tween(200)),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Column(Modifier.padding(vertical = 4.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { open = !expanded }.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (active) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.6.dp, color = extra.toolRunning)
                else Icon(
                    if (item.failed > 0) Icons.Filled.ErrorOutline else Icons.Filled.Check,
                    null,
                    Modifier.size(15.dp),
                    tint = if (item.failed > 0) extra.toolError else extra.toolSuccess,
                )
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        activityLabel(item, active),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (breakdown.isNotBlank()) {
                        Text(
                            breakdown,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    Modifier.size(32.dp).clip(CircleShape).clickable { showSummary = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.FormatListBulleted,
                        "Summary",
                        Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    if (expanded) "Collapse" else "Expand",
                    Modifier.padding(end = 6.dp).size(18.dp).rotate(chevron),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!expanded) {
                // Show Search, Read, Edit (+diff counts), and Run rows directly instead of hiding them under a single count.
                val previewSteps = remember(item.steps) {
                    val priority = item.steps.filter {
                        it.name in setOf("edit_file", "write_file", "patch", "apply_patch", "create_file", "grep", "glob", "web_search", "read_file", "run_command")
                    }
                    (if (priority.isNotEmpty()) priority else item.steps).takeLast(4)
                }
                Column(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (item.steps.size > previewSteps.size) {
                        Text(
                            "Showing last ${previewSteps.size} of ${item.steps.size} steps · tap to expand",
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.subtle,
                        )
                    }
                    previewSteps.forEach { s ->
                        val (act, tgt) = remember(s.name, s.args) { toolCompactActionAndTarget(s.name, s.args) }
                        val diff = remember(s.name, s.args, s.output) { toolDiffCounts(s.name, s.args, s.output) }
                        val isWriteStep = s.name in setOf("edit_file", "write_file", "patch", "apply_patch", "create_file")
                        val dotCol = when {
                            s.status == "ok" -> extra.toolSuccess
                            s.status == "denied" -> extra.warning
                            s.status == "error" -> extra.toolError
                            else -> extra.toolRunning
                        }
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isWriteStep) extra.code.copy(alpha = 0.08f) else Color.Transparent)
                                .clickable { open = true }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(toolIcon(s.name), null, Modifier.size(14.dp), tint = dotCol)
                            Spacer(Modifier.width(7.dp))
                            Text(
                                act,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (tgt.isNotBlank()) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    tgt,
                                    fontFamily = Mono,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            if (diff != null) {
                                Text(
                                    buildString {
                                        if (diff.first > 0) append("+${diff.first}")
                                        if (diff.first > 0 && diff.second > 0) append(" ")
                                        if (diff.second > 0) append("−${diff.second}")
                                    },
                                    fontFamily = Mono,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (diff.first >= diff.second) extra.toolSuccess else extra.toolError,
                                )
                            }
                        }
                    }
                }
            } else {
                // While actively running with many steps, cap live inline ToolStepRows to avoid main-thread layout stalls; full list is always in Summary & after finish.
                val visibleSteps = if (active && item.steps.size > 10) item.steps.takeLast(8) else item.steps
                Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp)) {
                    if (active && item.steps.size > visibleSteps.size) {
                        Text(
                            "${item.steps.size - visibleSteps.size} earlier steps · tap Summary list to view all",
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.subtle,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                    visibleSteps.forEach { ToolStepRow(it, running) }
                }
            }
        }
    }
    if (showSummary) {
        ActivitySummarySheet(item = item, running = active, onDismiss = { showSummary = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActivitySummarySheet(item: ChatItem.Activity, running: Boolean, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selected by remember { mutableStateOf<ChatItem.ToolStep?>(null) }
    val extra = LocalExtra.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp)) {
            val step = selected
            if (step == null) {
                Text("Summary", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    activityLabel(item, running),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                    item.steps.forEach { s ->
                        val (action, target) = remember(s.name, s.args) { toolCompactActionAndTarget(s.name, s.args) }
                        val diff = remember(s.name, s.args, s.output) { toolDiffCounts(s.name, s.args, s.output) }
                        val color = when {
                            s.status == null && running -> extra.toolRunning
                            s.status == "ok" -> extra.toolSuccess
                            s.status == "denied" -> extra.warning
                            s.status == "error" -> extra.toolError
                            else -> extra.subtle
                        }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { selected = s }
                                .padding(horizontal = 10.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(action, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                if (target.isNotBlank()) Text(
                                    target,
                                    fontFamily = Mono,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (diff != null) {
                                Text(
                                    buildString {
                                        if (diff.first > 0) append("+${diff.first}")
                                        if (diff.first > 0 && diff.second > 0) append(" ")
                                        if (diff.second > 0) append("−${diff.second}")
                                    },
                                    fontFamily = Mono,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (diff.first >= diff.second) extra.toolSuccess else extra.toolError,
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                            }
                            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(16.dp).rotate(-90f), tint = extra.subtle)
                        }
                    }
                }
            } else {
                val (action, target) = remember(step.name, step.args) { toolCompactActionAndTarget(step.name, step.args) }
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).clickable { selected = null },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        Text(action, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        if (target.isNotBlank()) Text(
                            target,
                            fontFamily = Mono,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                val isWriteStep = step.name in setOf("edit_file", "write_file", "patch", "apply_patch", "create_file")
                Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val req = remember(step.name, step.args) {
                        when {
                            step.name == "run_command" || step.name == "shell" ->
                                runCatching { JSONObject(step.args).optString("command").ifBlank { JSONObject(step.args).optString("CommandLine") } }.getOrDefault(step.args)
                            isWriteStep -> toolDiffText(step.name, step.args, step.output)
                            else -> runCatching { JSONObject(step.args).toString(2) }.getOrDefault(step.args)
                        }
                    }
                    Text(if (isWriteStep) "Diff / Changes" else "Request", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SelectionContainer {
                        Text(
                            if (isWriteStep) diffColored(req.ifBlank { "(empty)" }) else AnnotatedString(req.ifBlank { "(empty)" }),
                            fontFamily = Mono,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = extra.codeText,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(extra.code)
                                .horizontalScroll(rememberScrollState()).padding(12.dp),
                            softWrap = false,
                        )
                    }
                    Text("Response", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SelectionContainer {
                        Text(
                            step.output?.take(8000)?.ifBlank { "(no output)" } ?: "…",
                            fontFamily = Mono,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = extra.codeText,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(extra.code)
                                .horizontalScroll(rememberScrollState()).padding(12.dp),
                            softWrap = false,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

fun activityLabel(item: ChatItem.Activity, active: Boolean): String {
    val calls = item.steps.size
    val secs = item.durationMs / 1000
    val time = when { secs < 1 -> "<1s"; secs < 60 -> "${secs}s"; else -> "${secs / 60}m ${secs % 60}s" }
    return buildString {
        append(if (active) "Working" else "Worked $time")
        append(" · ").append(calls).append(if (calls == 1) " tool call" else " tool calls")
        if (item.thoughts > 1) append(" · ").append(item.thoughts).append(" steps")
        if (item.failed > 0) append(" · ").append(item.failed).append(" failed")
    }
}
