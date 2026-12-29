package com.inyogeshwar.agentmt.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.PriorityHigh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import kotlinx.coroutines.delay

internal enum class MdAlertKind(val label: String) {
    NOTE("Note"),
    TIP("Tip"),
    IMPORTANT("Important"),
    WARNING("Warning"),
    CAUTION("Caution"),
}

internal enum class MdAlign { LEFT, CENTER, RIGHT }

internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Para(val text: String) : MdBlock
    data class Code(val lang: String, val code: String) : MdBlock
    data class MathBlock(val expr: String) : MdBlock
    data class ListItem(val marker: String, val text: String, val indent: Int) : MdBlock
    data class TaskItem(val checked: Boolean, val text: String, val indent: Int) : MdBlock
    data class Quote(val text: String, val alert: MdAlertKind? = null) : MdBlock
    data class Table(val headers: List<String>, val aligns: List<MdAlign>, val rows: List<List<String>>) : MdBlock
    data class Details(val summary: String, val body: String, val openByDefault: Boolean = false) : MdBlock
    data class Image(val alt: String, val url: String) : MdBlock
    data class FootnoteList(val items: List<Pair<String, String>>) : MdBlock
    data object Rule : MdBlock
}

// Compiled once: parseMarkdown() runs on every streamed chunk, so per-line Regex construction is avoided.
private val FENCE_RX = Regex("^(`{3,}|~{3,})(.*)$")
private val HEADING_RX = Regex("^(#{1,6})\\s+(.*?)(?:\\s+#+)?\\s*$")
private val RULE_RX = Regex("^(-\\s*){3,}$|^(\\*\\s*){3,}$|^(_\\s*){3,}$")
private val TASK_RX = Regex("^[-*+]\\s+\\[([ xX])]\\s*(.*)$")
private val LIST_RX = Regex("^([-*+]|\\d+[.)])\\s+(.*)")
private val ALERT_RX = Regex("^\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)]\\s*$", RegexOption.IGNORE_CASE)
private val TABLE_SEP_LINE_RX = Regex("^\\|?\\s*:?-{1,}:?\\s*(\\|\\s*:?-{1,}:?\\s*)*\\|?\\s*$")
private val TABLE_CELL_SEP_RX = Regex("^:?-{1,}:?$")
private val IMAGE_LINE_RX = Regex("^!\\[([^\\]]*)]\\(([^)\\s]+)\\)\\s*$")
private val DETAILS_OPEN_RX = Regex("^<details(\\s+open)?\\s*>", RegexOption.IGNORE_CASE)
private val SUMMARY_INLINE_RX = Regex("<summary>(.*?)</summary>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val LINK_RX = Regex("^\\[((?:[^\\[\\]]|\\[[^\\]]*])*)\\]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)")
private val ANGLE_URL_RX = Regex("^<(https?://[^>\\s]+)>")
private val AUTO_URL_RX = Regex("^https?://[^\\s<>\"]+")
private val EMAIL_RX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
private val FOOTNOTE_DEF_RX = Regex("^\\[\\^([^\\]]+)]:\\s*(.*)$")
private val FOOTNOTE_REF_RX = Regex("^\\[\\^([^\\]]+)]")
private val HTML_COMMENT_RX = Regex("<!--[\\s\\S]*?-->")
private val DIAGRAM_LANGS = setOf("mermaid", "geojson", "topojson", "stl")
private val BR_RX = Regex("^<br\\s*/?>", RegexOption.IGNORE_CASE)
private val SUB_RX = Regex("^<sub>(.*?)</sub>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val SUP_RX = Regex("^<sup>(.*?)</sup>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val INS_RX = Regex("^<ins>(.*?)</ins>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val KBD_RX = Regex("^<kbd>(.*?)</kbd>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val CODE_RX = Regex("(//[^\\n]*|#[^\\n]*|/\\*[\\s\\S]*?\\*/)|(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|\\b(\\d+(?:\\.\\d+)?)\\b|\\b([A-Za-z_]+)\\b")

private const val MAX_NESTING = 8
private val ESCAPABLE = setOf('\\', '`', '*', '_', '{', '}', '[', ']', '(', ')', '#', '+', '-', '.', '!', '|', '~', '>', '<')

internal fun splitTableRow(line: String): List<String> {
    var trimmed = line.trim()
    if (trimmed.startsWith('|')) trimmed = trimmed.substring(1)
    if (trimmed.endsWith('|') && !trimmed.endsWith("\\|")) trimmed = trimmed.substring(0, trimmed.length - 1)
    val cells = ArrayList<String>()
    val buf = StringBuilder()
    var inCode = false
    var i = 0
    while (i < trimmed.length) {
        val c = trimmed[i]
        if (c == '\\' && i + 1 < trimmed.length && trimmed[i + 1] == '|') {
            buf.append('|'); i += 2; continue
        }
        if (c == '`') {
            inCode = !inCode; buf.append(c); i++; continue
        }
        if (c == '|' && !inCode) {
            cells += buf.toString().trim(); buf.clear(); i++; continue
        }
        buf.append(c); i++
    }
    cells += buf.toString().trim()
    return cells
}

private fun parseAlign(cell: String): MdAlign {
    val t = cell.trim()
    return when {
        t.startsWith(':') && t.endsWith(':') -> MdAlign.CENTER
        t.endsWith(':') -> MdAlign.RIGHT
        else -> MdAlign.LEFT
    }
}

private fun stripQuoteMarker(line: String): String {
    val t = line.trimStart()
    if (!t.startsWith('>')) return line
    val after = t.substring(1)
    return if (after.startsWith(' ')) after.substring(1) else after
}

internal fun parseMarkdown(src: String): List<MdBlock> {
    val out = ArrayList<MdBlock>()
    val footnotes = ArrayList<Pair<String, String>>()
    val cleaned = src.replace("\r\n", "\n").replace("\r", "\n").let { text ->
        // Strip HTML comments outside fenced code blocks
        val sb = StringBuilder()
        var inFence = false
        for (rawLine in text.lines()) {
            val trimStart = rawLine.trimStart()
            if (FENCE_RX.containsMatchIn(trimStart)) inFence = !inFence
            sb.append(if (inFence) rawLine else HTML_COMMENT_RX.replace(rawLine, "")).append('\n')
        }
        if (sb.isNotEmpty()) sb.setLength(sb.length - 1)
        sb.toString()
    }
    val lines = cleaned.lines()
    var i = 0
    val para = StringBuilder()
    fun flush() {
        if (para.isNotBlank()) out += MdBlock.Para(para.toString().trim())
        para.clear()
    }
    while (i < lines.size) {
        val line = lines[i]
        val t = line.trimStart()
        val fenceMatch = FENCE_RX.find(t)
        when {
            fenceMatch != null -> {
                flush()
                val fence = fenceMatch.groupValues[1]
                val fenceChar = fence[0]
                val lang = fenceMatch.groupValues[2].trim().substringBefore(' ')
                val code = StringBuilder()
                i++
                while (i < lines.size) {
                    val closing = lines[i].trimStart()
                    if (closing.length >= fence.length && closing.take(fence.length).all { it == fenceChar } && closing.substring(fence.length).isBlank()) {
                        break
                    }
                    code.append(lines[i]).append('\n')
                    i++
                }
                out += MdBlock.Code(lang, code.toString().trimEnd('\n'))
            }
            t.startsWith("$$") -> {
                flush()
                val after = t.removePrefix("$$")
                val sameLineClose = after.indexOf("$$")
                if (sameLineClose >= 0 && after.trim().endsWith("$$")) {
                    out += MdBlock.MathBlock(after.substring(0, sameLineClose).trim())
                } else {
                    val expr = StringBuilder()
                    if (after.isNotBlank()) expr.append(after.trim()).append('\n')
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("$$") && !lines[i].trim().endsWith("$$")) {
                        expr.append(lines[i]).append('\n')
                        i++
                    }
                    if (i < lines.size) {
                        val last = lines[i].trim().removeSuffix("$$").removePrefix("$$").trim()
                        if (last.isNotBlank()) expr.append(last)
                    }
                    out += MdBlock.MathBlock(expr.toString().trim())
                }
            }
            FOOTNOTE_DEF_RX.matches(t) -> {
                flush()
                val m = FOOTNOTE_DEF_RX.find(t)!!
                footnotes += m.groupValues[1] to m.groupValues[2].trim()
            }
            DETAILS_OPEN_RX.containsMatchIn(t) -> {
                flush()
                val openByDefault = DETAILS_OPEN_RX.find(t)?.groupValues?.get(1)?.isNotBlank() == true
                val raw = StringBuilder()
                val afterOpen = DETAILS_OPEN_RX.replaceFirst(t, "")
                raw.append(afterOpen).append('\n')
                var depth = 1
                if (afterOpen.contains("</details>", ignoreCase = true)) depth = 0
                i++
                while (i < lines.size && depth > 0) {
                    val cur = lines[i]
                    val lt = cur.trimStart()
                    if (DETAILS_OPEN_RX.containsMatchIn(lt)) depth++
                    if (lt.contains("</details>", ignoreCase = true)) {
                        depth--
                        if (depth == 0) {
                            val closeIdx = cur.indexOf("</details>", ignoreCase = true)
                            if (closeIdx > 0) raw.append(cur.substring(0, closeIdx))
                            break
                        }
                    }
                    raw.append(cur).append('\n')
                    i++
                }
                val joined = raw.toString()
                val sumMatch = SUMMARY_INLINE_RX.find(joined)
                val summary = sumMatch?.groupValues?.get(1)?.trim().orEmpty().ifBlank { "Details" }
                val body = (if (sumMatch != null) joined.removeRange(sumMatch.range) else joined).trim()
                out += MdBlock.Details(summary, body, openByDefault)
            }
            HEADING_RX.matches(t) -> {
                flush()
                val m = HEADING_RX.find(t)!!
                out += MdBlock.Heading(m.groupValues[1].length, m.groupValues[2].trim())
            }
            t.matches(RULE_RX) -> {
                flush()
                out += MdBlock.Rule
            }
            IMAGE_LINE_RX.matches(t) -> {
                flush()
                val m = IMAGE_LINE_RX.find(t)!!
                out += MdBlock.Image(m.groupValues[1].ifBlank { "Image" }, m.groupValues[2])
            }
            TASK_RX.matches(t) -> {
                flush()
                val m = TASK_RX.find(t)!!
                val checked = m.groupValues[1].equals("x", ignoreCase = true)
                out += MdBlock.TaskItem(checked, m.groupValues[2], (line.length - t.length) / 2)
            }
            LIST_RX.matches(t) -> {
                flush()
                val m = LIST_RX.find(t)!!
                val indent = (line.length - t.length) / 2
                val marker = m.groupValues[1].let {
                    if (it in listOf("-", "*", "+")) when (indent) {
                        0 -> "•"
                        1 -> "◦"
                        else -> "▪"
                    } else it
                }
                out += MdBlock.ListItem(marker, m.groupValues[2], indent)
            }
            t.startsWith(">") -> {
                flush()
                val quoteLines = ArrayList<String>()
                while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                    quoteLines += stripQuoteMarker(lines[i])
                    i++
                }
                val firstAlert = quoteLines.firstOrNull()?.trim()?.let { ALERT_RX.find(it) }
                if (firstAlert != null) {
                    val kind = MdAlertKind.valueOf(firstAlert.groupValues[1].uppercase())
                    val body = quoteLines.drop(1).joinToString("\n").trim()
                    out += MdBlock.Quote(body, alert = kind)
                } else {
                    out += MdBlock.Quote(quoteLines.joinToString("\n").trim())
                }
                continue
            }
            t.contains('|') && i + 1 < lines.size && lines[i + 1].trim().matches(TABLE_SEP_LINE_RX) -> {
                flush()
                val headers = splitTableRow(line)
                val sepCells = splitTableRow(lines[i + 1])
                if (sepCells.all { it.matches(TABLE_CELL_SEP_RX) } && sepCells.isNotEmpty()) {
                    val aligns = headers.indices.map { idx -> sepCells.getOrNull(idx)?.let(::parseAlign) ?: MdAlign.LEFT }
                    val rows = ArrayList<List<String>>()
                    i += 2
                    while (i < lines.size) {
                        val rowLine = lines[i].trim()
                        if (rowLine.isEmpty() || !rowLine.contains('|')) break
                        val parsed = splitTableRow(rowLine)
                        rows += headers.indices.map { idx -> parsed.getOrNull(idx).orEmpty() }
                        i++
                    }
                    out += MdBlock.Table(headers, aligns, rows)
                    continue
                } else {
                    if (para.isNotEmpty()) para.append('\n')
                    para.append(line.trim())
                }
            }
            t.isEmpty() -> flush()
            else -> {
                if (para.isNotEmpty()) para.append('\n')
                para.append(line.trim())
            }
        }
        i++
    }
    flush()
    if (footnotes.isNotEmpty()) out += MdBlock.FootnoteList(footnotes)
    return out
}

@Composable
fun inline(text: String): AnnotatedString {
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val link = MaterialTheme.colorScheme.primary
    val kbdBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val kbdBorder = MaterialTheme.colorScheme.outlineVariant
    return remember(text, codeBg, link, kbdBg, kbdBorder) {
        buildAnnotatedString {
            appendInline(text, codeBg, link, kbdBg, kbdBorder, 0)
        }
    }
}

private fun AnnotatedString.Builder.appendInline(
    text: String,
    codeBg: Color,
    link: Color,
    kbdBg: Color,
    kbdBorder: Color,
    depth: Int,
) {
    if (depth > MAX_NESTING) {
        append(text)
        return
    }
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            // Backslash escape for Markdown punctuation
            c == '\\' && i + 1 < text.length && text[i + 1] in ESCAPABLE -> {
                append(text[i + 1]); i += 2
            }
            // Inline code (supports single or multiple backticks)
            c == '`' -> {
                val ticks = text.drop(i).takeWhile { it == '`' }.length
                val delim = "`".repeat(ticks)
                val e = text.indexOf(delim, i + ticks)
                if (e > i + ticks) {
                    val code = text.substring(i + ticks, e).trim().let { if (it.isEmpty()) text.substring(i + ticks, e) else it }
                    withStyle(SpanStyle(fontFamily = Mono, background = codeBg, fontSize = 13.5.sp)) {
                        append("\u00A0$code\u00A0")
                    }
                    i = e + ticks
                } else {
                    append(delim); i += ticks
                }
            }
            // Bold + Italic (***text*** or ___text___)
            (text.startsWith("***", i) || text.startsWith("___", i)) -> {
                val d = text.substring(i, i + 3)
                val e = text.indexOf(d, i + 3)
                if (e > i + 3) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                        appendInline(text.substring(i + 3, e), codeBg, link, kbdBg, kbdBorder, depth + 1)
                    }
                    i = e + 3
                } else {
                    append(d); i += 3
                }
            }
            // Bold (**text** or __text__)
            (text.startsWith("**", i) || text.startsWith("__", i)) -> {
                val d = text.substring(i, i + 2)
                val e = findClosingDouble(text, d, i + 2)
                if (e > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        appendInline(text.substring(i + 2, e), codeBg, link, kbdBg, kbdBorder, depth + 1)
                    }
                    i = e + 2
                } else {
                    append(d); i += 2
                }
            }
            // Strikethrough (~~text~~)
            text.startsWith("~~", i) -> {
                val e = text.indexOf("~~", i + 2)
                if (e > i + 2) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        appendInline(text.substring(i + 2, e), codeBg, link, kbdBg, kbdBorder, depth + 1)
                    }
                    i = e + 2
                } else {
                    append("~~"); i += 2
                }
            }
            // Italic (*text* or _text_)
            (c == '*' || c == '_') && i + 1 < text.length && !text[i + 1].isWhitespace() -> {
                val validOpen = c == '*' || i == 0 || !text[i - 1].isLetterOrDigit()
                val e = if (validOpen) findClosingSingle(text, c, i + 1) else -1
                if (e > i + 1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        appendInline(text.substring(i + 1, e), codeBg, link, kbdBg, kbdBorder, depth + 1)
                    }
                    i = e + 1
                } else {
                    append(c); i++
                }
            }
            // Inline HTML tags from GitHub Quickstart
            c == '<' -> {
                val sub = text.substring(i)
                val br = BR_RX.find(sub)
                val angleUrl = ANGLE_URL_RX.find(sub)
                val subTag = SUB_RX.find(sub)
                val supTag = SUP_RX.find(sub)
                val insTag = INS_RX.find(sub)
                val kbdTag = KBD_RX.find(sub)
                when {
                    br != null -> { append('\n'); i += br.value.length }
                    angleUrl != null -> {
                        val url = angleUrl.groupValues[1]
                        withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) {
                            append(url)
                        }
                        i += angleUrl.value.length
                    }
                    subTag != null -> {
                        withStyle(SpanStyle(fontSize = 11.sp, baselineShift = BaselineShift.Subscript)) {
                            appendInline(subTag.groupValues[1], codeBg, link, kbdBg, kbdBorder, depth + 1)
                        }
                        i += subTag.value.length
                    }
                    supTag != null -> {
                        withStyle(SpanStyle(fontSize = 11.sp, baselineShift = BaselineShift.Superscript)) {
                            appendInline(supTag.groupValues[1], codeBg, link, kbdBg, kbdBorder, depth + 1)
                        }
                        i += supTag.value.length
                    }
                    insTag != null -> {
                        withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) {
                            appendInline(insTag.groupValues[1], codeBg, link, kbdBg, kbdBorder, depth + 1)
                        }
                        i += insTag.value.length
                    }
                    kbdTag != null -> {
                        withStyle(SpanStyle(fontFamily = Mono, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, background = kbdBg)) {
                            append("\u00A0${kbdTag.groupValues[1]}\u00A0")
                        }
                        i += kbdTag.value.length
                    }
                    else -> { append(c); i++ }
                }
            }
            // Footnote reference [^id]
            c == '[' && i + 2 < text.length && text[i + 1] == '^' -> {
                val m = FOOTNOTE_REF_RX.find(text.substring(i))
                if (m != null) {
                    withStyle(SpanStyle(color = link, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, baselineShift = BaselineShift.Superscript)) {
                        append("[${m.groupValues[1]}]")
                    }
                    i += m.value.length
                } else {
                    append(c); i++
                }
            }
            // Inline math $expr$ (skip currency like "$100" by rejecting leading/trailing whitespace or pure digits)
            c == '$' && i + 1 < text.length && !text[i + 1].isWhitespace() -> {
                val e = text.indexOf('$', i + 1)
                val inner = if (e > i + 1) text.substring(i + 1, e) else ""
                val looksLikeMath = inner.isNotEmpty() && !inner.last().isWhitespace() && !inner.contains('\n') &&
                    inner.any { it.isLetter() || it in "+-=*/^_\\(){}" } && !inner.all { it.isDigit() || it == '.' || it == ',' }
                if (e > i + 1 && looksLikeMath) {
                    withStyle(SpanStyle(fontFamily = Mono, fontStyle = FontStyle.Italic, background = codeBg, fontSize = 13.5.sp)) {
                        append("\u00A0$inner\u00A0")
                    }
                    i = e + 1
                } else {
                    append(c); i++
                }
            }
            // Bare email autolink
            c.isLetterOrDigit() && (i == 0 || text[i - 1].isWhitespace() || text[i - 1] in "([<") && text.indexOf('@', i).let { it in (i + 1)..(i + 40) } -> {
                val m = EMAIL_RX.find(text.substring(i))
                if (m != null) {
                    val email = m.value
                    withLink(LinkAnnotation.Url("mailto:$email", TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) {
                        append(email)
                    }
                    i += email.length
                } else {
                    append(c); i++
                }
            }
            // Markdown link [label](url)
            c == '[' -> {
                val m = LINK_RX.find(text.substring(i))
                if (m != null) {
                    val label = m.groupValues[1]
                    val url = m.groupValues[2]
                    withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) {
                        appendInline(label, codeBg, link, kbdBg, kbdBorder, depth + 1)
                    }
                    i += m.value.length
                } else {
                    append(c); i++
                }
            }
            // Bare URL autolink
            c == 'h' && (text.startsWith("https://", i) || text.startsWith("http://", i)) -> {
                val m = AUTO_URL_RX.find(text.substring(i))
                if (m != null && (i == 0 || text[i - 1].isWhitespace() || text[i - 1] in "([<")) {
                    var url = m.value
                    while (url.isNotEmpty() && url.last() in ".,;:!?)") url = url.dropLast(1)
                    withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) {
                        append(url)
                    }
                    i += url.length
                } else {
                    append(c); i++
                }
            }
            else -> {
                append(c); i++
            }
        }
    }
}

private fun findClosingDouble(text: String, delim: String, start: Int): Int {
    var i = start
    while (i < text.length - 1) {
        if (text[i] == '\\') { i += 2; continue }
        if (text[i] == '`') {
            val e = text.indexOf('`', i + 1)
            if (e > i) { i = e + 1; continue }
        }
        if (text.startsWith(delim, i) && !text[i - 1].isWhitespace()) return i
        i++
    }
    return -1
}

private fun findClosingSingle(text: String, ch: Char, start: Int): Int {
    var i = start
    while (i < text.length) {
        if (text[i] == '\\') { i += 2; continue }
        if (text[i] == '`') {
            val e = text.indexOf('`', i + 1)
            if (e > i) { i = e + 1; continue }
        }
        if (text[i] == ch && !text[i - 1].isWhitespace()) {
            // Skip double markers like ** inside *...*
            val nextSame = i + 1 < text.length && text[i + 1] == ch
            if (nextSame) {
                val closeDouble = findClosingDouble(text, "$ch$ch", i + 2)
                if (closeDouble > 0) { i = closeDouble + 2; continue }
            }
            val validClose = ch == '*' || i + 1 == text.length || !text[i + 1].isLetterOrDigit()
            if (validClose) return i
        }
        i++
    }
    return -1
}

@Composable
fun Markdown(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    MarkdownInner(text, modifier, color, depth = 0)
}

@Composable
private fun MarkdownInner(text: String, modifier: Modifier = Modifier, color: Color, depth: Int) {
    val blocks = remember(text) { parseMarkdown(text) }
    val bodyStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp, lineHeight = 24.sp)
    val content: @Composable () -> Unit = {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEach { b ->
                when (b) {
                    is MdBlock.Heading -> Text(
                        inline(b.text),
                        color = if (b.level == 6) MaterialTheme.colorScheme.onSurfaceVariant else color,
                        modifier = Modifier.fillMaxWidth().padding(top = if (b.level <= 2) 10.dp else 6.dp),
                        style = when (b.level) {
                            1 -> MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
                            2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
                            3 -> MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
                            4 -> MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
                            else -> MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        },
                    )
                    is MdBlock.Para -> Text(inline(b.text), style = bodyStyle, color = color)
                    is MdBlock.ListItem -> Row(Modifier.fillMaxWidth().padding(start = (b.indent.coerceAtMost(3) * 12 + 2).dp)) {
                        Text(
                            b.marker,
                            style = bodyStyle,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(if (b.marker.length == 1) 18.dp else 28.dp),
                        )
                        Text(inline(b.text), style = bodyStyle, color = color, modifier = Modifier.weight(1f))
                    }
                    is MdBlock.TaskItem -> Row(
                        Modifier.fillMaxWidth().padding(start = (b.indent.coerceAtMost(3) * 12 + 2).dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            if (b.checked) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                            contentDescription = if (b.checked) "Completed" else "Incomplete",
                            modifier = Modifier.padding(top = 3.dp).size(18.dp),
                            tint = if (b.checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            inline(b.text),
                            style = bodyStyle.copy(
                                textDecoration = if (b.checked) TextDecoration.LineThrough else null,
                            ),
                            color = if (b.checked) MaterialTheme.colorScheme.onSurfaceVariant else color,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    is MdBlock.Quote -> {
                        if (b.alert != null) {
                            AlertBlock(b.alert, b.text, depth)
                        } else {
                            Row(Modifier.height(IntrinsicSize.Min).padding(vertical = 2.dp)) {
                                Box(
                                    Modifier.width(3.dp).fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), RoundedCornerShape(2.dp)),
                                )
                                Spacer(Modifier.width(12.dp))
                                if (depth < MAX_NESTING) {
                                    MarkdownInner(b.text, Modifier.weight(1f), MaterialTheme.colorScheme.onSurfaceVariant, depth + 1)
                                } else {
                                    Text(inline(b.text), style = bodyStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    is MdBlock.Code -> CodeBlock(b.code, b.lang)
                    is MdBlock.MathBlock -> MathBlockView(b.expr)
                    is MdBlock.Table -> MarkdownTable(b)
                    is MdBlock.Details -> DetailsBlock(b.summary, b.body, b.openByDefault, color, depth)
                    is MdBlock.Image -> ImageLinkChip(b.alt, b.url)
                    is MdBlock.FootnoteList -> FootnoteSection(b.items)
                    MdBlock.Rule -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
    }
    if (depth == 0) SelectionContainer { content() } else content()
}

@Composable
private fun AlertBlock(kind: MdAlertKind, body: String, depth: Int) {
    val accent: Color
    val icon: ImageVector
    when (kind) {
        MdAlertKind.NOTE -> { accent = Color(0xFF2F81F7); icon = Icons.Outlined.Info }
        MdAlertKind.TIP -> { accent = Color(0xFF3FB950); icon = Icons.Outlined.Lightbulb }
        MdAlertKind.IMPORTANT -> { accent = Color(0xFFA371F7); icon = Icons.Outlined.PriorityHigh }
        MdAlertKind.WARNING -> { accent = Color(0xFFD29922); icon = Icons.Outlined.WarningAmber }
        MdAlertKind.CAUTION -> { accent = Color(0xFFF85149); icon = Icons.Outlined.ErrorOutline }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.08f)),
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, null, Modifier.size(16.dp), tint = accent)
                Text(kind.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = accent)
            }
            if (body.isNotBlank()) {
                if (depth < MAX_NESTING) {
                    MarkdownInner(body, Modifier.fillMaxWidth(), MaterialTheme.colorScheme.onSurface, depth + 1)
                } else {
                    Text(inline(body), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun MarkdownTable(table: MdBlock.Table) {
    val allRows = listOf(table.headers) + table.rows
    val colWidths = remember(table) {
        table.headers.indices.map { idx ->
            val maxLen = allRows.maxOfOrNull { it.getOrNull(idx)?.length ?: 0 } ?: 6
            (maxLen * 8 + 22).coerceIn(80, 190).dp
        }
    }
    Box(
        Modifier
            .horizontalScroll(rememberScrollState())
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
    ) {
        Column {
            allRows.forEachIndexed { r, row ->
                Row(
                    Modifier.background(
                        when {
                            r == 0 -> MaterialTheme.colorScheme.surfaceContainerHigh
                            r % 2 == 1 -> Color.Transparent
                            else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f)
                        },
                    ),
                ) {
                    table.headers.indices.forEach { cIdx ->
                        val cell = row.getOrNull(cIdx).orEmpty()
                        val align = when (table.aligns.getOrNull(cIdx) ?: MdAlign.LEFT) {
                            MdAlign.LEFT -> TextAlign.Start
                            MdAlign.CENTER -> TextAlign.Center
                            MdAlign.RIGHT -> TextAlign.End
                        }
                        Text(
                            inline(cell),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (r == 0) FontWeight.SemiBold else null,
                            textAlign = align,
                            modifier = Modifier.width(colWidths[cIdx]).padding(10.dp),
                        )
                    }
                }
                if (r < allRows.size - 1) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun DetailsBlock(summary: String, body: String, openByDefault: Boolean, color: Color, depth: Int) {
    var open by remember(summary, openByDefault) { mutableStateOf(openByDefault) }
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable { open = !open }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (open) "Collapse" else "Expand",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(inline(summary), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = color)
        }
        if (open && body.isNotBlank()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.padding(12.dp)) {
                if (depth < MAX_NESTING) {
                    MarkdownInner(body, Modifier.fillMaxWidth(), color, depth + 1)
                } else {
                    Text(inline(body), style = MaterialTheme.typography.bodyMedium, color = color)
                }
            }
        }
    }
}

@Composable
private fun ImageLinkChip(alt: String, url: String) {
    val uriHandler = LocalUriHandler.current
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .clickable { runCatching { uriHandler.openUri(url) } }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.Image, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            alt,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline,
        )
    }
}

@Composable
private fun MathBlockView(expr: String) {
    val extra = LocalExtra.current
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(extra.code.copy(alpha = 0.7f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            expr,
            fontFamily = Mono,
            fontStyle = FontStyle.Italic,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = extra.codeText,
            softWrap = false,
        )
    }
}

@Composable
private fun FootnoteSection(items: List<Pair<String, String>>) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        Spacer(Modifier.height(2.dp))
        items.forEach { (id, text) ->
            Row(Modifier.fillMaxWidth()) {
                Text(
                    "[$id]",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 6.dp, top = 2.dp),
                )
                Text(
                    inline(text),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun CodeBlock(code: String, lang: String = "", modifier: Modifier = Modifier) {
    val clip = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    val extra = LocalExtra.current
    val normalizedLang = lang.lowercase()
    val headerLabel = when {
        normalizedLang in DIAGRAM_LANGS -> "Diagram · $lang"
        lang.isBlank() -> "code"
        else -> lang
    }
    Column(modifier.fillMaxWidth().background(extra.code, RoundedCornerShape(14.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))) {
        Row(
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f), RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(headerLabel, style = MaterialTheme.typography.labelMedium, color = extra.subtle, modifier = Modifier.weight(1f))
            TextButton(onClick = { clip.setText(AnnotatedString(code)); copied = true }) {
                Icon(if (copied) Icons.Filled.Check else Icons.Outlined.ContentCopy, null, Modifier.size(15.dp), tint = if (copied) MaterialTheme.colorScheme.primary else extra.subtle)
                Spacer(Modifier.width(6.dp))
                Text(if (copied) "Copied" else "Copy code", style = MaterialTheme.typography.labelMedium, color = if (copied) MaterialTheme.colorScheme.primary else extra.subtle)
            }
        }
        val highlighted = remember(code, normalizedLang, extra.codeText) {
            if (normalizedLang == "diff" || normalizedLang == "patch") highlightDiff(code, extra.codeText)
            else highlight(code, extra.codeText)
        }
        Text(
            highlighted,
            fontFamily = Mono, fontSize = 13.sp, lineHeight = 19.sp,
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(14.dp),
            softWrap = false,
        )
    }
}

private fun highlightDiff(code: String, base: Color): AnnotatedString = buildAnnotatedString {
    val addFg = Color(0xFF7EE787)
    val delFg = Color(0xFFFF7B72)
    val hunkFg = Color(0xFF79C0FF)
    code.lines().forEachIndexed { idx, line ->
        if (idx > 0) append('\n')
        val color = when {
            line.startsWith("+++") || line.startsWith("---") -> base.copy(alpha = 0.7f)
            line.startsWith("+") -> addFg
            line.startsWith("-") -> delFg
            line.startsWith("@@") -> hunkFg
            else -> base
        }
        withStyle(SpanStyle(color = color)) { append(line) }
    }
}

private val KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "if", "else", "when", "for", "while", "return", "import", "package", "private",
    "public", "protected", "internal", "override", "suspend", "data", "sealed", "enum", "const", "function", "let", "def", "from",
    "async", "await", "export", "default", "new", "this", "true", "false", "null", "None", "True", "False", "try", "catch", "finally",
    "throw", "static", "void", "int", "string", "boolean", "type", "extends", "implements", "lateinit", "in", "is", "as", "elif", "lambda", "with",
)

private fun highlight(code: String, base: Color): AnnotatedString = buildAnnotatedString {
    val kw = Color(0xFFC792EA); val str = Color(0xFFA5D6A7); val num = Color(0xFFF78C6C); val com = Color(0xFF7F8796)
    val rx = CODE_RX
    var last = 0
    if (code.length > 6_000) { withStyle(SpanStyle(color = base)) { append(code) }; return@buildAnnotatedString }
    for (m in rx.findAll(code)) {
        withStyle(SpanStyle(color = base)) { append(code.substring(last, m.range.first)) }
        val (c, s, n, w) = m.destructured
        when {
            c.isNotEmpty() -> withStyle(SpanStyle(color = com, fontStyle = FontStyle.Italic)) { append(c) }
            s.isNotEmpty() -> withStyle(SpanStyle(color = str)) { append(s) }
            n.isNotEmpty() -> withStyle(SpanStyle(color = num)) { append(n) }
            w in KEYWORDS -> withStyle(SpanStyle(color = kw)) { append(w) }
            else -> withStyle(SpanStyle(color = base)) { append(w) }
        }
        last = m.range.last + 1
    }
    withStyle(SpanStyle(color = base)) { append(code.substring(last)) }
}
