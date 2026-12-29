package com.inyogeshwar.agentmt.agent.attachments

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import com.inyogeshwar.agentmt.agent.llm.Part
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID


object Attachments {
    const val MAX_FILE = AttachmentCodec.MAX_FILE
    private const val MAX_IMAGE_SIDE = 1568

    fun kindOf(name: String, mime: String): String = AttachmentCodec.kindOf(name, mime)

    fun dir(c: Context) = File(c.filesDir, "attachments").apply { mkdirs() }

    /** Sniffs common image/PDF magic bytes when Android providers omit name or MIME type. */
    fun sniffMime(f: File): String? = runCatching {
        if (!f.exists() || f.length() < 4) return@runCatching null
        val h = ByteArray(12)
        val n = f.inputStream().use { it.read(h) }
        if (n < 4) return@runCatching null
        when {
            h[0] == 0xFF.toByte() && h[1] == 0xD8.toByte() && h[2] == 0xFF.toByte() -> "image/jpeg"
            h[0] == 0x89.toByte() && h[1] == 0x50.toByte() && h[2] == 0x4E.toByte() && h[3] == 0x47.toByte() -> "image/png"
            h[0] == 0x47.toByte() && h[1] == 0x49.toByte() && h[2] == 0x46.toByte() -> "image/gif"
            n >= 12 && h[0] == 'R'.code.toByte() && h[1] == 'I'.code.toByte() && h[2] == 'F'.code.toByte() && h[3] == 'F'.code.toByte() &&
                h[8] == 'W'.code.toByte() && h[9] == 'E'.code.toByte() && h[10] == 'B'.code.toByte() && h[11] == 'P'.code.toByte() -> "image/webp"
            h[0] == '%'.code.toByte() && h[1] == 'P'.code.toByte() && h[2] == 'D'.code.toByte() && h[3] == 'F'.code.toByte() -> "application/pdf"
            else -> null
        }
    }.getOrNull()

    private fun extForMime(mime: String): String = when (mime.lowercase()) {
        "image/jpeg", "image/jpg" -> ".jpg"
        "image/png" -> ".png"
        "image/webp" -> ".webp"
        "image/gif" -> ".gif"
        "application/pdf" -> ".pdf"
        else -> ""
    }

    /** Copies a local file (e.g. from the camera launcher) into app storage preserving its name and image MIME. */
    fun importFile(c: Context, src: File, displayName: String = src.name, mimeHint: String? = null): Attachment {
        if (!src.exists() || src.length() == 0L) throw IllegalArgumentException("No file captured")
        if (src.length() > MAX_FILE) throw IllegalArgumentException("$displayName is larger than 25 MB")
        val sniffed = sniffMime(src)
        val extMime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(displayName.substringAfterLast('.', "").lowercase())
        val mime = sniffed ?: mimeHint ?: extMime ?: "application/octet-stream"
        var finalName = displayName.ifBlank { "file" }
        if (!finalName.contains('.')) finalName += extForMime(mime)
        val safe = finalName.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(80).ifBlank { "file" }
        val rel = "attachments/${UUID.randomUUID().toString().take(8)}-$safe"
        val out = File(c.filesDir, rel)
        val parent = out.parentFile ?: throw IllegalStateException("Invalid attachment path")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory)
            throw IllegalStateException("Could not create ${parent.path}")
        src.inputStream().use { input -> out.outputStream().use { dst -> input.copyTo(dst) } }
        return Attachment(finalName, mime, rel, out.length(), kindOf(finalName, mime))
    }

    /** Copies a picked document into app storage. */
    fun import(c: Context, uri: Uri): Attachment {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            return importFile(c, File(uri.path!!))
        }
        var name = "file"; var size = -1L
        c.contentResolver.query(uri, null, null, null, null)?.use { cur ->
            if (cur.moveToFirst()) {
                cur.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = cur.getString(it) ?: name }
                cur.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = cur.getLong(it) }
            }
        }
        if (size > MAX_FILE) throw IllegalArgumentException("$name is larger than 25 MB")
        val rawMime = c.contentResolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        val safeBase = name.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(80).ifBlank { "file" }
        val tempRel = "attachments/${UUID.randomUUID().toString().take(8)}-$safeBase"
        val out = File(c.filesDir, tempRel)
        val parent = out.parentFile ?: throw IllegalStateException("Invalid attachment path")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory)
            throw IllegalStateException("Could not create ${parent.path}")
        val input = c.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Could not open $name from the file picker. Try again or copy it to a different folder.")
        try {
            input.use { src -> out.outputStream().use { dst -> src.copyTo(dst) } }
        } catch (e: Exception) {
            out.delete()
            throw IllegalArgumentException("Could not save $name: ${e.message ?: e.javaClass.simpleName}", e)
        }
        if (out.length() == 0L && size > 0) {
            out.delete()
            throw IllegalArgumentException("$name came through empty. Try sharing it directly instead.")
        }
        val mime = when {
            !rawMime.isNullOrBlank() && rawMime != "application/octet-stream" -> rawMime
            else -> sniffMime(out) ?: "application/octet-stream"
        }
        var finalName = name
        var finalRel = tempRel
        if (!finalName.contains('.')) {
            val inferred = extForMime(mime)
            if (inferred.isNotEmpty()) {
                finalName += inferred
                val renamed = File(c.filesDir, tempRel + inferred)
                if (out.renameTo(renamed)) finalRel = tempRel + inferred
            }
        }
        return Attachment(finalName, mime, finalRel, out.length(), kindOf(finalName, mime))
    }

    fun encode(list: List<Attachment>): String? = AttachmentCodec.encode(list)

    fun decode(json: String?): List<Attachment> = AttachmentCodec.decode(json)

    fun file(c: Context, a: Attachment) = File(c.filesDir, a.path)

    /**
     * Builds what the model sees: text-like files are inlined in the prompt; images and PDFs become content parts
     * (only when [binary] is true, so older turns don't resend large payloads).
     */
    fun materialize(c: Context, list: List<Attachment>, binary: Boolean): Pair<String, List<Part>> =
        AttachmentCodec.materialize(list, binary, { file(c, it) }, ::imagePart)

    private fun imagePart(f: File): Part.Image? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, opts)
        if (opts.outWidth <= 0) return null
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / (sample * 2) >= MAX_IMAGE_SIDE) sample *= 2
        val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = MAX_IMAGE_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Part.Image("image/jpeg", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
    }
}
