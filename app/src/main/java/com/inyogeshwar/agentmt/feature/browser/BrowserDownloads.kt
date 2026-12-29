package com.inyogeshwar.agentmt.feature.browser

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.core.content.FileProvider
import java.io.File
import java.net.URLDecoder
import org.json.JSONArray
import org.json.JSONObject

data class BrowserDownload(
    val id: Long,
    val fileName: String,
    val url: String,
    val mimeType: String = "",
    val localUri: String = "",
    val localPath: String = "",
    val status: Int = DownloadManager.STATUS_RUNNING,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val createdAt: Long = System.currentTimeMillis(),
    val reason: String? = null,
) {
    val isComplete: Boolean get() = status == DownloadManager.STATUS_SUCCESSFUL
    val isActive: Boolean get() = status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PENDING || status == DownloadManager.STATUS_PAUSED
    val isFailed: Boolean get() = status == DownloadManager.STATUS_FAILED

    fun category(): DownloadCategory = BrowserDownloads.classify(fileName, mimeType)

    fun extension(): String = fileName.substringAfterLast('.', "").lowercase()
}

enum class DownloadCategory(val label: String) {
    All("All"),
    Images("Images"),
    Videos("Videos"),
    Documents("Docs"),
    Files("Files"),
}

object BrowserDownloads {
    private val IMAGE_EXTS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "avif", "svg", "ico")
    private val VIDEO_EXTS = setOf("mp4", "webm", "mkv", "mov", "avi", "m4v", "3gp", "flv", "ts")
    private val DOC_EXTS = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml", "html", "epub", "rtf")
    private val AUDIO_EXTS = setOf("mp3", "wav", "m4a", "aac", "ogg", "opus", "flac")

    fun classify(fileName: String, mimeType: String): DownloadCategory {
        val m = mimeType.lowercase()
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when {
            m.startsWith("image/") || ext in IMAGE_EXTS -> DownloadCategory.Images
            m.startsWith("video/") || ext in VIDEO_EXTS -> DownloadCategory.Videos
            m == "application/pdf" || m.startsWith("text/") || ext in DOC_EXTS -> DownloadCategory.Documents
            else -> DownloadCategory.Files
        }
    }

    fun isAudio(fileName: String, mimeType: String): Boolean {
        val m = mimeType.lowercase()
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return m.startsWith("audio/") || ext in AUDIO_EXTS
    }

    fun inferMimeType(fileName: String, rawMime: String? = null): String {
        val clean = rawMime?.substringBefore(';')?.trim().orEmpty()
        if (clean.isNotBlank() && clean != "application/octet-stream" && clean != "binary/octet-stream") {
            return clean
        }
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
            return when (ext) {
                "apk" -> "application/vnd.android.package-archive"
                "webp" -> "image/webp"
                "avif" -> "image/avif"
                "svg" -> "image/svg+xml"
                "mp4", "m4v" -> "video/mp4"
                "webm" -> "video/webm"
                "mkv" -> "video/x-matroska"
                "mov" -> "video/quicktime"
                "pdf" -> "application/pdf"
                "json" -> "application/json"
                "md" -> "text/markdown"
                "zip" -> "application/zip"
                else -> clean.ifBlank { "*/*" }
            }
        }
        return clean.ifBlank { "*/*" }
    }

    fun sanitizeFileName(
        rawName: String?,
        url: String,
        mimeType: String? = null,
        contentDisposition: String? = null,
    ): String {
        val fromDisp = parseContentDispositionFilename(contentDisposition)
        val guessed = when {
            !rawName.isNullOrBlank() -> rawName.trim()
            !fromDisp.isNullOrBlank() -> fromDisp
            url.startsWith("data:") -> "download"
            url.startsWith("blob:") -> "download"
            else -> runCatching { URLUtil.guessFileName(url, contentDisposition, mimeType) }.getOrNull().orEmpty()
        }
        var clean = guessed
            .replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_")
            .trim()
            .trim('.')
        if (clean.isBlank() || clean == "downloadfile" || clean == "download.bin") {
            clean = "download"
        }
        val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        val hasExt = '.' in clean && clean.substringAfterLast('.').length in 1..6
        if (!hasExt && cleanMime.isNotBlank() && cleanMime != "application/octet-stream" && cleanMime != "*/*") {
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(cleanMime)
                ?: when (cleanMime) {
                    "image/webp" -> "webp"
                    "image/jpeg" -> "jpg"
                    "image/png" -> "png"
                    "image/gif" -> "gif"
                    "image/svg+xml" -> "svg"
                    "video/mp4" -> "mp4"
                    "video/webm" -> "webm"
                    "application/pdf" -> "pdf"
                    "application/zip" -> "zip"
                    "application/json" -> "json"
                    "application/vnd.android.package-archive" -> "apk"
                    else -> null
                }
            if (!ext.isNullOrBlank()) clean = "$clean.$ext"
        }
        return clean.take(120)
    }

    private fun parseContentDispositionFilename(disp: String?): String? {
        if (disp.isNullOrBlank()) return null
        val utfMatch = Regex("filename\\*\\s*=\\s*(?:UTF-8''|utf-8'')([^;]+)").find(disp)
        if (utfMatch != null) {
            return runCatching { URLDecoder.decode(utfMatch.groupValues[1].trim(), "UTF-8") }.getOrNull()
        }
        val basicMatch = Regex("filename\\s*=\\s*\"?([^\";]+)\"?").find(disp)
        return basicMatch?.groupValues?.getOrNull(1)?.trim()
    }

    fun uniqueDestFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val base = desiredName.substringBeforeLast('.', desiredName)
        val ext = desiredName.substringAfterLast('.', "")
        for (i in 1..999) {
            val numbered = if (ext.isNotEmpty() && base != desiredName) "$base ($i).$ext" else "$desiredName ($i)"
            candidate = File(dir, numbered)
            if (!candidate.exists()) return candidate
        }
        return File(dir, "${System.currentTimeMillis()}_$desiredName")
    }

    fun decodeDataUri(dataUrl: String): Pair<String, ByteArray>? {
        if (!dataUrl.startsWith("data:", ignoreCase = true)) return null
        val comma = dataUrl.indexOf(',')
        if (comma < 0) return null
        val header = dataUrl.substring(5, comma)
        val payload = dataUrl.substring(comma + 1)
        val isBase64 = header.endsWith(";base64", ignoreCase = true) || header.equals("base64", ignoreCase = true)
        val mime = header
            .removeSuffix(";base64")
            .removeSuffix(";BASE64")
            .substringBefore(';')
            .trim()
            .ifBlank { "application/octet-stream" }
        val bytes = runCatching {
            if (isBase64) Base64.decode(payload.replace("\\s+".toRegex(), ""), Base64.DEFAULT)
            else URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
        }.getOrNull() ?: return null
        return mime to bytes
    }

    fun publicAgentMtDownloadsDir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        "AgentMT",
    )

    fun enqueueHttpDownload(
        ctx: Context,
        url: String,
        userAgent: String? = null,
        contentDisposition: String? = null,
        mimeType: String? = null,
        suggestedName: String? = null,
    ): BrowserDownload? {
        val fileName = sanitizeFileName(suggestedName, url, mimeType, contentDisposition)
        val resolvedMime = inferMimeType(fileName, mimeType)
        val req = DownloadManager.Request(Uri.parse(url)).apply {
            setTitle(fileName)
            setDescription("Saving to Downloads/AgentMT/$fileName")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (resolvedMime != "*/*") setMimeType(resolvedMime)
            @Suppress("DEPRECATION")
            allowScanningByMediaScanner()
            val cookies = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
            if (!cookies.isNullOrBlank()) addRequestHeader("Cookie", cookies)
            if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "AgentMT/$fileName")
        }
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = dm.enqueue(req)
        val destPath = File(publicAgentMtDownloadsDir(), fileName).absolutePath
        return BrowserDownload(
            id = id,
            fileName = fileName,
            url = url,
            mimeType = resolvedMime,
            localPath = destPath,
            status = DownloadManager.STATUS_PENDING,
        )
    }

    fun saveBytesDownload(
        ctx: Context,
        bytes: ByteArray,
        sourceUrl: String,
        mimeType: String? = null,
        suggestedName: String? = null,
    ): BrowserDownload {
        val fileName = sanitizeFileName(suggestedName, sourceUrl, mimeType, null)
        val resolvedMime = inferMimeType(fileName, mimeType)
        val now = System.currentTimeMillis()
        val id = -now

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val savedMedia = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/AgentMT")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = ctx.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@runCatching null
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                val guessPath = File(publicAgentMtDownloadsDir(), fileName).absolutePath
                uri.toString() to guessPath
            }.getOrNull()
            if (savedMedia != null) {
                return BrowserDownload(
                    id = id,
                    fileName = fileName,
                    url = sourceUrl.take(512),
                    mimeType = resolvedMime,
                    localUri = savedMedia.first,
                    localPath = savedMedia.second,
                    status = DownloadManager.STATUS_SUCCESSFUL,
                    downloadedBytes = bytes.size.toLong(),
                    totalBytes = bytes.size.toLong(),
                    createdAt = now,
                )
            }
        }

        val targetDir = publicAgentMtDownloadsDir()
        val savedFile = runCatching {
            targetDir.mkdirs()
            val out = uniqueDestFile(targetDir, fileName)
            out.writeBytes(bytes)
            MediaScannerConnection.scanFile(ctx, arrayOf(out.absolutePath), arrayOf(resolvedMime), null)
            out
        }.getOrElse {
            val fallbackDir = File(ctx.filesDir, "browser_downloads").apply { mkdirs() }
            uniqueDestFile(fallbackDir, fileName).apply { writeBytes(bytes) }
        }
        return BrowserDownload(
            id = id,
            fileName = savedFile.name,
            url = sourceUrl.take(512),
            mimeType = resolvedMime,
            localPath = savedFile.absolutePath,
            status = DownloadManager.STATUS_SUCCESSFUL,
            downloadedBytes = bytes.size.toLong(),
            totalBytes = bytes.size.toLong(),
            createdAt = now,
        )
    }

    fun refreshFromSystem(ctx: Context, current: List<BrowserDownload>): List<BrowserDownload> {
        val dmIds = current.filter { it.id > 0 }.map { it.id }.toLongArray()
        if (dmIds.isEmpty()) return current
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return current
        val found = HashMap<Long, BrowserDownload>()
        runCatching {
            dm.query(DownloadManager.Query().setFilterById(*dmIds))?.use { c ->
                val idxId = c.getColumnIndex(DownloadManager.COLUMN_ID)
                val idxStatus = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                val idxDl = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                val idxTotal = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                val idxUri = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                val idxMime = c.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE)
                val idxTitle = c.getColumnIndex(DownloadManager.COLUMN_TITLE)
                val idxReason = c.getColumnIndex(DownloadManager.COLUMN_REASON)
                while (c.moveToNext()) {
                    val id = c.getLong(idxId)
                    val prev = current.firstOrNull { it.id == id } ?: continue
                    val status = c.getInt(idxStatus)
                    val dlBytes = c.getLong(idxDl).coerceAtLeast(0L)
                    val totalBytes = c.getLong(idxTotal)
                    val localUriRaw = if (idxUri >= 0) c.getString(idxUri).orEmpty() else ""
                    val mimeRaw = if (idxMime >= 0) c.getString(idxMime).orEmpty() else ""
                    val titleRaw = if (idxTitle >= 0) c.getString(idxTitle).orEmpty() else ""
                    val reasonCode = if (idxReason >= 0) c.getInt(idxReason) else 0

                    val filePath = when {
                        localUriRaw.startsWith("file://") -> Uri.parse(localUriRaw).path ?: prev.localPath
                        else -> prev.localPath
                    }
                    val contentUri = when {
                        status == DownloadManager.STATUS_SUCCESSFUL ->
                            runCatching { dm.getUriForDownloadedFile(id)?.toString() }.getOrNull() ?: prev.localUri
                        else -> prev.localUri
                    }
                    val fileName = titleRaw.ifBlank {
                        if (filePath.isNotBlank()) File(filePath).name else prev.fileName
                    }
                    val reasonText = if (status == DownloadManager.STATUS_FAILED) failureReason(reasonCode) else null
                    found[id] = prev.copy(
                        fileName = fileName,
                        mimeType = inferMimeType(fileName, mimeRaw.ifBlank { prev.mimeType }),
                        localUri = contentUri,
                        localPath = filePath,
                        status = status,
                        downloadedBytes = dlBytes,
                        totalBytes = totalBytes,
                        reason = reasonText,
                    )
                }
            }
        }
        return current.map { found[it.id] ?: it }
    }

    private fun failureReason(code: Int): String = when (code) {
        DownloadManager.ERROR_CANNOT_RESUME -> "Cannot resume"
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Storage unavailable"
        DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "File already exists"
        DownloadManager.ERROR_FILE_ERROR -> "Storage write error"
        DownloadManager.ERROR_HTTP_DATA_ERROR -> "Network data error"
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough storage"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Too many redirects"
        DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "Server rejected request"
        else -> "Download failed"
    }

    fun fileExists(ctx: Context, item: BrowserDownload): Boolean {
        if (item.localPath.isNotBlank() && File(item.localPath).exists()) return true
        if (item.localUri.startsWith("content://")) {
            return runCatching {
                ctx.contentResolver.openAssetFileDescriptor(Uri.parse(item.localUri), "r")?.use { true } ?: false
            }.getOrDefault(false)
        }
        return false
    }

    fun resolveOpenUri(ctx: Context, item: BrowserDownload): Pair<Uri, String>? {
        val mime = inferMimeType(item.fileName, item.mimeType)
        if (item.localUri.startsWith("content://")) {
            val u = Uri.parse(item.localUri)
            val ok = runCatching { ctx.contentResolver.openAssetFileDescriptor(u, "r")?.use { true } ?: false }.getOrDefault(false)
            if (ok) return u to mime
        }
        if (item.localPath.isNotBlank()) {
            val f = File(item.localPath)
            if (f.exists()) {
                val u = runCatching { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f) }.getOrNull()
                if (u != null) return u to mime
            }
        }
        return null
    }

    fun openDownload(ctx: Context, item: BrowserDownload): Boolean {
        val (uri, mime) = resolveOpenUri(ctx, item) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            ctx.startActivity(Intent.createChooser(intent, "Open ${item.fileName}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrElse {
            runCatching { ctx.startActivity(intent); true }.getOrDefault(false)
        }
    }

    fun shareDownload(ctx: Context, item: BrowserDownload): Boolean {
        val (uri, mime) = resolveOpenUri(ctx, item) ?: return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, item.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            ctx.startActivity(Intent.createChooser(intent, "Share ${item.fileName}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun deleteBackingFile(ctx: Context, item: BrowserDownload) {
        if (item.id > 0) {
            runCatching { (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(item.id) }
        }
        if (item.localUri.startsWith("content://")) {
            runCatching { ctx.contentResolver.delete(Uri.parse(item.localUri), null, null) }
        }
        if (item.localPath.isNotBlank()) {
            runCatching { File(item.localPath).delete() }
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return ""
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${(bytes / 1024.0).let { "%.1f".format(it) }} KB"
            bytes < 1024L * 1024L * 1024L -> "${(bytes / (1024.0 * 1024.0)).let { "%.1f".format(it) }} MB"
            else -> "${(bytes / (1024.0 * 1024.0 * 1024.0)).let { "%.2f".format(it) }} GB"
        }
    }

    fun load(file: File): List<BrowserDownload> = runCatching {
        if (!file.isFile) return emptyList()
        val arr = JSONArray(file.readText())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("fileName")
            val u = o.optString("url")
            if (name.isBlank()) null
            else BrowserDownload(
                id = o.optLong("id", 0L),
                fileName = name,
                url = u,
                mimeType = o.optString("mimeType"),
                localUri = o.optString("localUri"),
                localPath = o.optString("localPath"),
                status = o.optInt("status", DownloadManager.STATUS_SUCCESSFUL),
                downloadedBytes = o.optLong("downloadedBytes", 0L),
                totalBytes = o.optLong("totalBytes", -1L),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                reason = o.optString("reason").takeIf { it.isNotBlank() },
            )
        }
    }.getOrDefault(emptyList())

    fun save(file: File, list: List<BrowserDownload>) {
        runCatching {
            val arr = JSONArray()
            list.take(200).forEach { d ->
                arr.put(
                    JSONObject()
                        .put("id", d.id)
                        .put("fileName", d.fileName)
                        .put("url", d.url)
                        .put("mimeType", d.mimeType)
                        .put("localUri", d.localUri)
                        .put("localPath", d.localPath)
                        .put("status", d.status)
                        .put("downloadedBytes", d.downloadedBytes)
                        .put("totalBytes", d.totalBytes)
                        .put("createdAt", d.createdAt)
                        .put("reason", d.reason.orEmpty())
                )
            }
            file.writeText(arr.toString())
        }
    }
}
