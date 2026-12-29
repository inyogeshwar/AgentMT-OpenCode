package com.inyogeshwar.agentmt.feature.chat

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.inyogeshwar.agentmt.agent.files.FileRefs
import com.inyogeshwar.agentmt.app.theme.Mono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What tapping a file does: APKs go to the package installer (Android only opens apps that way), everything else opens
 * in the in-app viewer so the chat never leaves the screen.
 */
object FileOpener {
    fun uri(ctx: Context, f: File): Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)

    /** Set by the chat screen; receives the file to show in the in-app viewer. */
    @Volatile var viewer: ((File) -> Unit)? = null

    fun mime(f: File): String = when (f.extension.lowercase()) {
        "apk" -> "application/vnd.android.package-archive"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
    }

    fun open(ctx: Context, f: File) {
        runCatching {
            if (FileRefs.kindOf(f.name) == FileRefs.Kind.Apk) return install(ctx, f)
            viewer?.invoke(f) ?: openExternally(ctx, f)
        }.onFailure { Toast.makeText(ctx, "Can't open ${f.name}: ${it.message ?: "no app for this file"}", Toast.LENGTH_LONG).show() }
    }

    /** Fallback when no viewer is attached: hand the file to another app. */
    fun openExternally(ctx: Context, f: File) {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri(ctx, f), mime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun share(ctx: Context, f: File) {
        runCatching {
            val i = Intent(Intent.ACTION_SEND).setType(mime(f)).putExtra(Intent.EXTRA_STREAM, uri(ctx, f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { Toast.makeText(ctx, "Can't share ${f.name}", Toast.LENGTH_SHORT).show() }
    }

    /** Hands an APK to Android's installer; first sends the user to "Install unknown apps" when that is still off. */
    fun install(ctx: Context, f: File) {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(ctx, "Allow AgentMT to install apps, then tap the APK again", Toast.LENGTH_LONG).show()
            runCatching {
                ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri(ctx, f), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun fileKindIcon(k: FileRefs.Kind): ImageVector = when (k) {
    FileRefs.Kind.Image -> Icons.Outlined.Image
    FileRefs.Kind.Video -> Icons.Outlined.VideoFile
    FileRefs.Kind.Audio -> Icons.Outlined.AudioFile
    FileRefs.Kind.Apk -> Icons.Outlined.Android
    FileRefs.Kind.Pdf -> Icons.Outlined.PictureAsPdf
    FileRefs.Kind.Archive -> Icons.Outlined.FolderZip
    FileRefs.Kind.Text -> Icons.Outlined.Description
    FileRefs.Kind.Other -> Icons.Outlined.InsertDriveFile
}

/** Media inline (images, video, audio), then a chip per file. Files are looked up off the main thread. */
@Composable
fun MessageFiles(text: String, root: String?) {
    val files by produceState(emptyList<File>(), text, root) {
        value = withContext(Dispatchers.IO) { FileRefs.resolve(text, root?.let { File(it) }) }
    }
    if (files.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        files.forEach { f ->
            when (FileRefs.kindOf(f.name)) {
                FileRefs.Kind.Image -> InlineImage(f)
                FileRefs.Kind.Video -> InlineMedia(f, video = true)
                FileRefs.Kind.Audio -> InlineMedia(f, video = false)
                else -> {}
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            files.forEach { FileChip(it) }
        }
    }
}

@Composable
fun FileChip(f: File) {
    val ctx = LocalContext.current
    val kind = FileRefs.kindOf(f.name)
    val size by produceState("", f) { value = withContext(Dispatchers.IO) { FileRefs.humanSize(f.length()) } }
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow).clickable { FileOpener.open(ctx, f) }
            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(fileKindIcon(kind), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.widthIn(max = 200.dp)) {
            Text(f.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (kind == FileRefs.Kind.Apk) "$size · Tap to install" else size, fontFamily = Mono, fontSize = 10.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.size(32.dp).clip(CircleShape).clickable { FileOpener.share(ctx, f) }, contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Share, "Share ${f.name}", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Decodes an image file scaled down to about [maxPx] on its long side. */
private fun decodeScaled(f: File, maxPx: Int): ImageBitmap? = runCatching {
    val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeFile(f.path, o)
    var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxPx) s *= 2
    android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
}.getOrNull()

@Composable
fun InlineImage(f: File) {
    var full by remember { mutableStateOf(false) }
    val bmp by produceState<ImageBitmap?>(null, f.path, f.lastModified()) { value = withContext(Dispatchers.IO) { decodeScaled(f, 1080) } }
    val b = bmp ?: return
    Image(b, f.name, contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow).clickable { full = true })
    if (full) ImageViewer(f) { full = false }
}

/** Fullscreen image with pinch-zoom and pan. */
@Composable
fun ImageViewer(f: File, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, f.path) { value = withContext(Dispatchers.IO) { decodeScaled(f, 2560) } }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            bmp?.let { b ->
                Image(b, f.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 6f)
                            offset = if (scale == 1f) Offset.Zero else offset + pan
                        }
                    }
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y })
            }
            Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) {
                ViewerButton(Icons.Outlined.OpenInNew, "Open with") { FileOpener.open(ctx, f) }
                ViewerButton(Icons.Outlined.Share, "Share") { FileOpener.share(ctx, f) }
                ViewerButton(Icons.Filled.Close, "Close", onClose)
            }
            Text(f.name, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp))
        }
    }
}


/**
 * Inline Media3 player for a generated video or audio file: play/pause, seek bar, ±10 s, and fullscreen for video.
 * The player is created when the row is shown and released when it scrolls away.
 */
@Composable
fun InlineMedia(f: File, video: Boolean) {
    val ctx = LocalContext.current
    var fullscreen by remember { mutableStateOf(false) }
    val player = remember(f.path) {
        ExoPlayer.Builder(ctx).setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(f))); prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    Column {
        val shape = RoundedCornerShape(14.dp)
        val mod = if (video) Modifier.fillMaxWidth().aspectRatio(16f / 9f) else Modifier.fillMaxWidth().height(72.dp)
        if (!fullscreen) AndroidView(
            factory = { c -> PlayerView(c).apply {
                this.player = player
                setBackgroundColor(android.graphics.Color.BLACK)
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setShowRewindButton(true); setShowFastForwardButton(true)
                setShowNextButton(false); setShowPreviousButton(false)
                if (!video) {
                    controllerShowTimeoutMs = 0; controllerHideOnTouch = false; useArtwork = false; showController()
                } else {
                    controllerShowTimeoutMs = 2500
                    setFullscreenButtonClickListener { fullscreen = true }
                }
            } },
            modifier = mod.clip(shape).background(Color.Black),
        ) else Box(mod.clip(shape).background(Color.Black))
        Text(f.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (fullscreen) Dialog({ fullscreen = false }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(factory = { c -> PlayerView(c).apply {
                this.player = player
                setShowNextButton(false); setShowPreviousButton(false)
                setFullscreenButtonState(true)
                setFullscreenButtonClickListener { fullscreen = false }
            } }, modifier = Modifier.fillMaxSize())
            Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) { ViewerButton(Icons.Filled.Close, "Close") { fullscreen = false } }
        }
    }
}
