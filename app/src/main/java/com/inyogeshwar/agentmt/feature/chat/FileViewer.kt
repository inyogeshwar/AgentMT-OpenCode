package com.inyogeshwar.agentmt.feature.chat

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.inyogeshwar.agentmt.agent.files.FileRefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

private val Mono = androidx.compose.ui.text.font.FontFamily.Monospace

/** Files above this are not loaded into memory for the text/zip viewers. */
private const val MAX_INLINE_BYTES = 8L * 1024 * 1024
/** Text/code shown inline; larger files show their start with a notice. */
private const val MAX_TEXT_BYTES = 512 * 1024

private val WEB_KINDS = setOf("html", "htm", "svg", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf")
private val ARCHIVE_KINDS = setOf("zip", "jar", "apk", "aab", "tar", "gz", "tgz", "7z", "rar")

private fun isTextKind(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase()
    return FileRefs.kindOf(name) == FileRefs.Kind.Text || ext in setOf("kt", "kts", "json", "xml", "properties", "conf", "ini", "sql", "swift", "lua", "rb", "php", "cs", "vue", "svelte", "diff", "patch", "gitignore", "env", "lock")
}

/**
 * Full-screen in-app file viewer: text and code inline, images with zoom, PDF/office/HTML in a WebView, video/audio in the
 * Media3 player, and archives as a file listing. APKs never reach it (they go to the installer).
 */
@Composable
fun FileViewer(f: File, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val ext = f.extension.lowercase()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(f.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        (runCatching { FileRefs.humanSize(f.length()) }.getOrDefault("") + " · " + f.parent.orEmpty()).trim(' ', '·'),
                        fontFamily = Mono, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                ViewerButton(Icons.Outlined.Share, "Share") { FileOpener.share(ctx, f) }
                ViewerButton(Icons.Outlined.OpenInNew, "Open in another app") { runCatching { FileOpener.openExternally(ctx, f) } }
                ViewerButton(Icons.Filled.Close, "Close", onClose)
            }
            Box(Modifier.fillMaxSize()) {
                val sniffed = remember(f.path, f.lastModified()) {
                    if (ext.isBlank()) com.inyogeshwar.agentmt.agent.attachments.Attachments.sniffMime(f) else null
                }
                when {
                    FileRefs.kindOf(f.name) == FileRefs.Kind.Image || sniffed?.startsWith("image/") == true -> ZoomableImage(f)
                    FileRefs.kindOf(f.name) == FileRefs.Kind.Video -> Column { InlineMedia(f, video = true) }
                    FileRefs.kindOf(f.name) == FileRefs.Kind.Audio -> Column { InlineMedia(f, video = false) }
                    ext == "pdf" || sniffed == "application/pdf" -> PdfFileViewer(f)
                    ext in WEB_KINDS -> WebFile(f)
                    ext in ARCHIVE_KINDS -> ArchiveListing(f)
                    isTextKind(f.name) -> TextFile(f)
                    else -> UnknownFile(f)
                }
            }
        }
    }
}

@Composable
fun ViewerButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Text or code, monospaced, horizontally scrollable, truncated with a notice for very large files. */
@Composable
private fun TextFile(f: File) {
    val content by produceState<Pair<String, Boolean>?>(null, f.path, f.lastModified()) {
        value = withContext(Dispatchers.IO) {
            // Read only what is shown: readBytes() on a multi-GB log runs out of memory, and one Text with megabytes
            // of content freezes the UI.
            val tooBig = f.length() > MAX_TEXT_BYTES
            val text = runCatching {
                val buf = ByteArray(minOf(f.length(), MAX_TEXT_BYTES.toLong()).toInt())
                var n = 0
                f.inputStream().use { input ->
                    while (n < buf.size) { val r = input.read(buf, n, buf.size - n); if (r < 0) break; n += r }
                }
                String(buf, 0, n, Charsets.UTF_8)
            }.getOrElse { "Could not read this file as text: ${it.message}" }
            text to tooBig
        }
    }
    val c = content
    if (c == null) Loading() else Column(Modifier.fillMaxSize()) {
        if (c.second) Text("Showing the first ${MAX_TEXT_BYTES / 1024} KB of ${FileRefs.humanSize(f.length())}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(14.dp)) {
            Text(c.first, fontFamily = Mono, fontSize = 12.5.sp, lineHeight = 18.sp)
        }
    }
}

/** Image, pinch/pan to zoom and double-tap-free reset via the close button. */
@Composable
private fun ZoomableImage(f: File) {
    val bmp by produceState<ImageBitmap?>(null, f.path, f.lastModified()) {
        value = withContext(Dispatchers.IO) { decodeImageScaled(f, 2048) }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val b = bmp
    if (b == null) Loading() else Box(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    offset = if (scale <= 1.01f) Offset.Zero else offset + pan
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(b, f.name, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y))
    }
}

/** Native offline PDF viewer powered by Android PdfRenderer (WebView cannot render local file:// PDFs). */
@Composable
private fun PdfFileViewer(f: File) {
    val pages by produceState<List<ImageBitmap>?>(null, f.path, f.lastModified()) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    android.graphics.pdf.PdfRenderer(pfd).use { renderer ->
                        val count = renderer.pageCount.coerceAtMost(40)
                        (0 until count).map { idx ->
                            renderer.openPage(idx).use { page ->
                                val scale = (1080f / page.width.coerceAtLeast(1)).coerceIn(1f, 2.2f)
                                val bmp = android.graphics.Bitmap.createBitmap(
                                    (page.width * scale).toInt().coerceAtLeast(1),
                                    (page.height * scale).toInt().coerceAtLeast(1),
                                    android.graphics.Bitmap.Config.ARGB_8888,
                                )
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bmp.asImageBitmap()
                            }
                        }
                    }
                }
            }.getOrNull()
        }
    }
    val list = pages
    when {
        list == null -> Loading()
        list.isEmpty() -> UnknownFile(f)
        else -> androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "${list.size} page${if (list.size == 1) "" else "s"} rendered offline",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            items(list.size) { i ->
                Image(
                    bitmap = list[i],
                    contentDescription = "Page ${i + 1}",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().background(Color.White),
                )
            }
        }
    }
}

/** PDF, HTML, SVG and office documents rendered by the system WebView (file:// keeps it offline and local). */
@Composable
private fun WebFile(f: File) {
    AndroidView(
        factory = { c ->
            WebView(c).apply {
                val dark = (c.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
                settings.apply {
                    javaScriptEnabled = true
                    allowFileAccess = true
                    builtInZoomControls = true
                    displayZoomControls = false
                    setSupportZoom(true)
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    if (dark) {
                        runCatching { androidx.webkit.WebSettingsCompat.setForceDark(this, androidx.webkit.WebSettingsCompat.FORCE_DARK_ON) }
                    }
                }
                setBackgroundColor(if (dark) 0xFF101014.toInt() else 0xFFFFFFFF.toInt())
                webViewClient = WebViewClient()
                loadUrl("file://${f.absolutePath}")
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

/** Entries of a zip/jar/apk (or a plain listing hint for other archives); tap a small text entry to open it. */
@Composable
private fun ArchiveListing(f: File) {
    val entries by produceState<List<Triple<String, Long, ByteArray?>>?>(null, f.path, f.lastModified()) {
        value = withContext(Dispatchers.IO) {
            val isZip = f.name.substringAfterLast('.').lowercase() in setOf("zip", "jar", "apk", "aab", "docx", "xlsx", "pptx", "odt", "ods", "odp")
            if (!isZip) return@withContext listOf(Triple("First entry only for zip archives", 0L, null))
            if (f.length() > MAX_INLINE_BYTES * 8) return@withContext listOf(Triple("Archive too large to list (${FileRefs.humanSize(f.length())})", 0L, null))
            val out = ArrayList<Triple<String, Long, ByteArray?>>()
            runCatching {
                ZipInputStream(f.inputStream()).use { z ->
                    var e = z.nextEntry
                    while (e != null && out.size < 400) {
                        val name = e.name
                        if (!e.isDirectory && out.size < 400) {
                            val smallText = e.size in 1..200_000 && isTextKind(name)
                            val data = if (smallText) runCatching { z.readBytes() }.getOrNull() else null
                            out += Triple(name, e.size, data)
                        }
                        e = z.nextEntry
                    }
                }
            }
            if (out.isEmpty()) listOf(Triple("Empty or unreadable archive", 0L, null)) else out
        }
    }
    var opened by remember { mutableStateOf<Pair<String, String>?>(null) }
    val list = entries
    if (list == null) Loading() else Column(Modifier.fillMaxSize()) {
        Text("${list.size} entries${if (list.size >= 400) " (first 400)" else ""}", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            list.forEach { (name, size, data) ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp)
                        .then(if (data != null) Modifier.clickable { opened = name to data.toString(Charsets.UTF_8) } else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, fontFamily = Mono, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (data != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(FileRefs.humanSize(size), fontFamily = Mono, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    opened?.let { (name, text) ->
        Dialog({ opened = null }, DialogProperties(usePlatformDefaultWidth = false)) {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ViewerButton(Icons.Filled.Close, "Close") { opened = null }
                }
                Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(14.dp)) {
                    Text(text, fontFamily = Mono, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
        }
    }
}

/** Anything with no inline renderer: say what it is and offer the two useful actions. */
@Composable
private fun UnknownFile(f: File) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(fileKindIcon(FileRefs.kindOf(f.name)), null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text("No built-in viewer for .${f.extension}", style = MaterialTheme.typography.titleSmall)
        Text("${FileRefs.humanSize(f.length())} · ${f.name}", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            androidx.compose.material3.OutlinedButton({ runCatching { FileOpener.openExternally(ctx, f) } }) { Text("Open with another app") }
            androidx.compose.material3.OutlinedButton({ FileOpener.share(ctx, f) }) { Text("Share") }
        }
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
}

/** Decodes an image scaled down to about [maxPx] on its long side (the chat's decoder is private to FileChips). */
private fun decodeImageScaled(f: File, maxPx: Int): ImageBitmap? = runCatching {
    val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeFile(f.path, o)
    var s = 1
    while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxPx) s *= 2
    android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
}.getOrNull()
