package com.inyogeshwar.agentmt.data.projects

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Parsing and unpacking for "clone from GitHub" (shared so the desktop app can reuse it). */
object ProjectClone {
    data class Spec(val owner: String, val repo: String) {
        val httpsUrl get() = "https://github.com/$owner/$repo.git"
    }

    private val ownerRepo = Regex("^[A-Za-z0-9-]{1,39}/[A-Za-z0-9._-]{1,100}$")

    /** Accepts https://github.com/o/r(.git)(/tree/...), git@github.com:o/r.git, github.com/o/r or o/r. */
    fun parse(input: String): Spec? {
        var s = input.trim().removeSuffix("/")
        if (s.isEmpty()) return null
        s = s.removePrefix("git@github.com:").removePrefix("https://").removePrefix("http://").removePrefix("www.")
        s = s.removePrefix("github.com/")
        val parts = s.split('/').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val owner = parts[0]; val repo = parts[1].removeSuffix(".git")
        val joined = "$owner/$repo"
        if (!ownerRepo.matches(joined) || repo == "." || repo == "..") return null
        return Spec(owner, repo)
    }

    /** Unzips a GitHub zipball into [dest], dropping its single top-level folder. Rejects entries escaping [dest]. */
    fun unzipStripRoot(input: InputStream, dest: File) {
        dest.mkdirs()
        val root = dest.canonicalFile
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val rel = e.name.substringAfter('/', "")
                if (rel.isEmpty()) continue
                val out = File(root, rel).canonicalFile
                if (!out.path.startsWith(root.path + File.separator)) continue
                if (e.isDirectory) out.mkdirs() else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                }
            }
        }
    }
}
