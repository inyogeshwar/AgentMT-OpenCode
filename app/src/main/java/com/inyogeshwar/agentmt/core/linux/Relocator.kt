package com.inyogeshwar.agentmt.core.linux

import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Moves a Termux-built prefix from /data/data/com.termux to /data/data/in.agentmt (AgentMT's own code, D-049).
 *
 * Both package names are exactly 10 bytes, so every occurrence can be overwritten in place: file sizes,
 * ELF offsets and string tables stay the same and only the matched bytes change. Symlink targets are
 * rewritten the same way. Pure JVM code (no Android APIs) so it is unit-tested on the host.
 */
object Relocator {
    const val FROM = "com.termux"
    const val TO = "in.openamt"

    /** Replaces every [from] with [to] (same length) inside [data] in place; returns the number of matches. */
    fun rewrite(data: ByteArray, from: ByteArray = FROM.toByteArray(), to: ByteArray = TO.toByteArray(), length: Int = data.size): Int {
        require(from.size == to.size && from.isNotEmpty()) { "Replacement must have the same length" }
        var count = 0
        var i = 0
        val last = length - from.size
        while (i <= last) {
            if (data[i] == from[0] && matchesAt(data, i, from)) {
                System.arraycopy(to, 0, data, i, to.size); count++; i += from.size
            } else i++
        }
        return count
    }

    private fun matchesAt(data: ByteArray, at: Int, p: ByteArray): Boolean {
        for (k in 1 until p.size) if (data[at + k] != p[k]) return false
        return true
    }

    /**
     * Rewrites a regular file in place, writing only the matched byte ranges. Reads in chunks with an overlap of
     * pattern-length-1 so a match across a chunk border is still found. Symlinks and non-regular files are skipped.
     */
    fun rewriteFile(f: File, from: String = FROM, to: String = TO, chunk: Int = 1 shl 20): Int {
        val path = f.toPath()
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return 0
        val p = from.toByteArray(); val r = to.toByteArray()
        require(p.size == r.size && p.isNotEmpty())
        val overlap = p.size - 1
        val buf = ByteArray(chunk.coerceAtLeast(p.size * 2) + overlap)
        val hits = ArrayList<Long>()
        RandomAccessFile(f, "rw").use { raf ->
            val len = raf.length()
            var base = 0L // file offset of buf[0]
            var carry = 0
            while (base + carry < len) {
                raf.seek(base + carry)
                val want = (buf.size - carry).toLong().coerceAtMost(len - base - carry).toInt()
                raf.readFully(buf, carry, want)
                val n = carry + want
                var i = 0
                while (i <= n - p.size) {
                    if (buf[i] == p[0] && matchesAt(buf, i, p)) { hits += base + i; i += p.size } else i++
                }
                if (base + n >= len) break
                // Keep the tail that could start a match, but never re-scan bytes of a match already found.
                val keepFrom = maxOf(n - overlap, i)
                carry = n - keepFrom
                System.arraycopy(buf, keepFrom, buf, 0, carry)
                base += keepFrom
            }
            for (off in hits) { raf.seek(off); raf.write(r) }
        }
        return hits.size
    }

    fun rewriteText(s: String, from: String = FROM, to: String = TO) = s.replace(from, to)

    /** Termux bootstrap SYMLINKS.txt: one "target←./link/path" per line. */
    fun parseSymlinks(text: String): List<Pair<String, String>> = text.lineSequence()
        .map { it.trimEnd('\r') }.filter { it.isNotBlank() }
        .mapNotNull { line -> val i = line.indexOf('←'); if (i <= 0) null else line.substring(0, i) to line.substring(i + 1) }
        .toList()

    /** Creates the bootstrap's symlinks under [root] with relocated targets. Returns how many were made. */
    fun createSymlinks(root: File, links: List<Pair<String, String>>): Int {
        var n = 0
        val rootPath = root.toPath().toAbsolutePath().normalize()
        for ((target, link) in links) {
            val lp = rootPath.resolve(link.removePrefix("./")).normalize()
            require(lp.startsWith(rootPath)) { "Symlink outside prefix: $link" }
            Files.createDirectories(lp.parent)
            Files.deleteIfExists(lp)
            Files.createSymbolicLink(lp, Paths.get(rewriteText(target)))
            n++
        }
        return n
    }

    data class Stats(val files: Int, val filesChanged: Int, val matches: Int, val linksChanged: Int)

    /**
     * Relocates everything under [root]: file contents, symlink targets and file names containing [FROM].
     * [progress] gets (done, total) regular files.
     */
    fun relocateTree(root: File, progress: (Int, Int) -> Unit = { _, _ -> }): Stats {
        val all = ArrayList<Path>()
        Files.walk(root.toPath()).use { s -> s.forEach { all.add(it) } }
        val regular = all.filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
        var changed = 0; var matches = 0; var links = 0
        regular.forEachIndexed { i, p ->
            val m = rewriteFile(p.toFile())
            if (m > 0) { changed++; matches += m }
            if (i % 50 == 0 || i == regular.lastIndex) progress(i + 1, regular.size)
        }
        for (p in all) if (Files.isSymbolicLink(p)) {
            val t = Files.readSymbolicLink(p).toString()
            if (t.contains(FROM)) { Files.delete(p); Files.createSymbolicLink(p, Paths.get(rewriteText(t))); links++ }
        }
        // Deepest first so renaming a directory never invalidates a path still to visit.
        all.sortedByDescending { it.nameCount }.forEach { p ->
            val name = p.fileName?.toString() ?: return@forEach
            if (name.contains(FROM)) Files.move(p, p.resolveSibling(rewriteText(name)), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        }
        return Stats(regular.size, changed, matches, links)
    }

    /** True for paths Termux marks executable after extracting a bootstrap. */
    fun isExecutable(rel: String): Boolean {
        val r = rel.removePrefix("./")
        return r.startsWith("bin/") || r.startsWith("libexec/") || r == "lib/apt/apt-helper" || r.startsWith("lib/apt/methods/") ||
            (r.startsWith("etc/termux/") && r.endsWith(".sh"))
    }

    /** Counts remaining [FROM] occurrences (contents of regular files + symlink targets + names). For checks/tests. */
    fun remaining(root: File): Int {
        var n = 0
        val p = FROM.toByteArray()
        Files.walk(root.toPath()).use { s -> s.forEach { path ->
            if (path.fileName?.toString()?.contains(FROM) == true) n++
            if (Files.isSymbolicLink(path)) { if (Files.readSymbolicLink(path).toString().contains(FROM)) n++ }
            else if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                val b = Files.readAllBytes(path); n += rewrite(b.copyOf(), p, p)
            }
        } }
        return n
    }
}
