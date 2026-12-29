package com.inyogeshwar.agentmt.agent.files

import java.io.File

/** Finds files an answer mentions (`out/app.apk`, [video](render/hub.mp4), /sdcard/x.png) so the chat can show them as chips. */
object FileRefs {
    enum class Kind { Image, Video, Audio, Apk, Pdf, Text, Archive, Other }

    private val IMAGE = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic")
    private val VIDEO = setOf("mp4", "webm", "mkv", "mov", "3gp", "m4v")
    private val AUDIO = setOf("mp3", "wav", "ogg", "m4a", "aac", "flac", "opus")
    private val ARCHIVE = setOf("zip", "tar", "gz", "tgz", "7z", "rar", "aab", "jar")
    private val TEXT = setOf("txt", "md", "json", "csv", "log", "html", "xml", "kt", "java", "py", "js", "ts", "c", "cpp", "h", "rs", "go", "sh", "yml", "yaml", "toml", "gradle", "kts", "dart", "gd")

    fun kindOf(name: String): Kind = when (name.substringAfterLast('.', "").lowercase()) {
        in IMAGE -> Kind.Image; in VIDEO -> Kind.Video; in AUDIO -> Kind.Audio
        "apk" -> Kind.Apk; "pdf" -> Kind.Pdf; in ARCHIVE -> Kind.Archive; in TEXT -> Kind.Text
        else -> Kind.Other
    }

    private val CODE_SPAN = Regex("`([^`\\n]{2,240})`")
    private val MD_LINK = Regex("\\]\\(([^)\\s]{2,240})\\)")
    private val BARE = Regex("(?<![\\w/.~-])((?:~|\\.{1,2})?/?[\\w.@+-]+(?:/[\\w.@+-]+)*\\.[A-Za-z0-9]{1,5})(?![\\w/])")

    /** Candidate path strings in [text], in order of appearance, without duplicates. URLs are skipped. */
    fun candidates(text: String): List<String> {
        val out = LinkedHashSet<String>()
        fun add(raw: String) {
            val s = raw.trim().trim('"', '\'', ',', ';', ':').removePrefix("file://")
            if (s.isEmpty() || "://" in s || s.startsWith("www.") || s.startsWith("#")) return
            if (!s.substringAfterLast('/').contains('.')) return
            if (s.length > 240) return
            out += s
        }
        // Code fences are code, not references.
        val prose = text.replace(Regex("```[\\s\\S]*?(```|$)"), " ")
        CODE_SPAN.findAll(prose).forEach { add(it.groupValues[1]) }
        MD_LINK.findAll(prose).forEach { add(it.groupValues[1]) }
        BARE.findAll(prose.replace(CODE_SPAN, " ")).forEach { m ->
            val v = m.groupValues[1]
            // Bare words like "v0.14.0" or "e.g." are not files: require a known extension.
            if (kindOf(v) != Kind.Other || v.contains('/')) add(v)
        }
        return out.toList()
    }

    /** Existing files among [candidates], resolved against [root] (relative) or as absolute paths; at most [limit]. */
    fun resolve(text: String, root: File?, limit: Int = 8, extraRoots: List<File> = emptyList()): List<File> {
        val seen = LinkedHashSet<String>()
        val out = ArrayList<File>()
        for (c in candidates(text)) {
            val path = c.replace(Regex("^/sdcard(?=/|$)"), "/storage/emulated/0")
            val tries = if (path.startsWith("/")) listOf(File(path))
            else (listOfNotNull(root) + extraRoots).map { File(it, path.removePrefix("./")) }
            val f = tries.firstOrNull { runCatching { it.isFile }.getOrDefault(false) } ?: continue
            val key = runCatching { f.canonicalPath }.getOrDefault(f.path)
            if (seen.add(key)) out += f
            if (out.size >= limit) break
        }
        return out
    }

    fun humanSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
        else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    }
}
