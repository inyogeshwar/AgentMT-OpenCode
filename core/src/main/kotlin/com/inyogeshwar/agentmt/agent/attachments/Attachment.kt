package com.inyogeshwar.agentmt.agent.attachments

import com.inyogeshwar.agentmt.agent.llm.Part
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** kind = image | text | pdf | audio | binary. [path] is relative to the app's data folder so backups stay portable. */
data class Attachment(val name: String, val mime: String, val path: String, val size: Long, val kind: String)

/** Platform-free attachment logic shared by Android ([Attachments] in :app) and desktop. */
object AttachmentCodec {
    const val MAX_FILE = 25L * 1024 * 1024
    const val MAX_TEXT_CHARS = 120_000

    private val TEXT_EXT = setOf(
        "txt", "md", "markdown", "kt", "kts", "java", "js", "mjs", "cjs", "ts", "tsx", "jsx", "py", "rb", "go", "rs", "c", "h", "cpp", "hpp",
        "cs", "swift", "dart", "php", "html", "htm", "css", "scss", "json", "xml", "yaml", "yml", "toml", "ini", "gradle", "properties",
        "sh", "bat", "ps1", "sql", "csv", "tsv", "log", "env", "gitignore", "dockerfile", "vue", "svelte", "lua", "r", "tex", "srt", "vtt",
    )

    fun kindOf(name: String, mime: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            mime.startsWith("image/") && ext != "svg" -> "image"
            mime == "application/pdf" || ext == "pdf" -> "pdf"
            mime.startsWith("audio/") || ext in setOf("mp3", "wav", "ogg", "m4a", "aac", "flac", "opus") -> "audio"
            mime.startsWith("text/") || ext in TEXT_EXT || mime in setOf("application/json", "application/xml", "application/javascript") -> "text"
            else -> "binary"
        }
    }

    fun encode(list: List<Attachment>): String? = if (list.isEmpty()) null else JSONArray().apply {
        list.forEach { put(JSONObject().put("name", it.name).put("mime", it.mime).put("path", it.path).put("size", it.size).put("kind", it.kind)) }
    }.toString()

    fun decode(json: String?): List<Attachment> = if (json.isNullOrBlank()) emptyList() else runCatching {
        val a = JSONArray(json)
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            Attachment(it.optString("name"), it.optString("mime"), it.optString("path"), it.optLong("size"), it.optString("kind"))
        }
    }.getOrDefault(emptyList())

    /**
     * Builds what the model sees: text-like files are inlined in the prompt; images and PDFs become content parts
     * (only when [binary] is true, so older turns don't resend large payloads). [fileOf] maps an attachment to its
     * stored file and [imagePart] encodes (and on Android downsizes) an image.
     */
    fun materialize(list: List<Attachment>, binary: Boolean, fileOf: (Attachment) -> File, imagePart: (File) -> Part.Image?): Pair<String, List<Part>> {
        val text = StringBuilder(); val parts = ArrayList<Part>()
        for (a in list) {
            val f = fileOf(a)
            if (!f.exists()) {
                text.append("\n\n[Attachment ${a.name} is no longer stored on this device. If you still need it, ask the user to attach it again.]")
                continue
            }
            when (a.kind) {
                "text" -> {
                    val body = runCatching { f.readText() }.getOrDefault("")
                    val lang = a.name.substringAfterLast('.', "")
                    text.append("\n\n<attached_file name=\"${a.name}\">\n```$lang\n")
                        .append(body.take(MAX_TEXT_CHARS)).append(if (body.length > MAX_TEXT_CHARS) "\n… (truncated)" else "")
                        .append("\n```\n</attached_file>")
                }
                "image" -> if (binary) imagePart(f)?.let { parts += it } ?: text.append("\n\n[Image ${a.name} could not be read]")
                    else text.append("\n\n[Image ${a.name} was shared earlier]")
                "pdf" -> if (binary) {
                    val bytes = runCatching { f.readBytes() }.getOrNull()
                    if (bytes != null) parts += Part.Pdf(a.name, java.util.Base64.getEncoder().encodeToString(bytes))
                    else text.append("\n\n[PDF ${a.name} could not be read from this device]")
                } else text.append("\n\n[PDF ${a.name} was shared earlier]")
                else -> if (a.name.endsWith(".zip", true)) {
                    val names = FolderZip.list(f)
                    text.append("\n\n<attached_archive name=\"${a.name}\" path=\"${f.path}\" files=\"${names.size}${if (names.size >= 200) "+" else ""}\">\n")
                        .append(names.joinToString("\n")).append("\n</attached_archive>\nUnzip it into the project (e.g. run_command `unzip -o '${f.path}' -d .`) to read or build it.")
                } else text.append("\n\n[Attached file ${a.name} (${a.mime}, ${a.size / 1024} KB) — binary content not readable by the model. Saved at ${f.path}]")
            }
        }
        return text.toString() to parts
    }
}
