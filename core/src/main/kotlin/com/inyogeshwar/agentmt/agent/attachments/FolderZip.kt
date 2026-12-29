package com.inyogeshwar.agentmt.agent.attachments

import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Packs a picked folder into one .zip attachment (folders the agent should see whole, not 25 loose files). */
object FolderZip {
    val SKIP_DIRS = setOf(".git", "node_modules", "build", ".gradle", "__pycache__", ".venv", "venv", "dist", ".idea", ".dart_tool", "target", ".next")
    const val MAX_BYTES = 24L * 1024 * 1024
    const val MAX_FILES = 5000

    class Entry(val path: String, val size: Long, val open: () -> InputStream)
    data class Result(val files: Int, val bytes: Long, val skipped: Int)

    /** True when a directory with this name should be left out. */
    fun skipDir(name: String) = name in SKIP_DIRS

    /**
     * Writes [entries] under [root]/ into [out]. Stops adding files once [maxBytes] of input or [maxFiles] files are
     * reached; the rest are counted in [Result.skipped].
     */
    fun write(out: OutputStream, root: String, entries: Sequence<Entry>, maxBytes: Long = MAX_BYTES, maxFiles: Int = MAX_FILES): Result {
        var files = 0; var bytes = 0L; var skipped = 0
        val base = root.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "folder" }
        ZipOutputStream(out).use { zip ->
            for (e in entries) {
                val clean = e.path.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." && it != ".." }.joinToString("/")
                if (clean.isEmpty()) continue
                if (files >= maxFiles || bytes + e.size > maxBytes) { skipped++; continue }
                zip.putNextEntry(ZipEntry("$base/$clean"))
                val n = runCatching { e.open().use { it.copyTo(zip) } }.getOrDefault(0L)
                zip.closeEntry()
                files++; bytes += n
            }
        }
        return Result(files, bytes, skipped)
    }

    /** Up to [limit] entry names of a zip file, for the model's view of an attached archive. */
    fun list(file: java.io.File, limit: Int = 200): List<String> = runCatching {
        java.util.zip.ZipFile(file).use { z -> z.entries().asSequence().filter { !it.isDirectory }.take(limit).map { "${it.name} (${it.size} B)" }.toList() }
    }.getOrDefault(emptyList())
}
