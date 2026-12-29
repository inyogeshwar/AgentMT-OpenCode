package com.inyogeshwar.agentmt.diag

import com.inyogeshwar.agentmt.agent.secrets.SecretGuard
import com.inyogeshwar.agentmt.data.secure.SecretStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-memory ring buffer of what happened in the app (turns, tool runs, installs, errors), for the Troubleshoot screen.
 * Messages are masked as they come in, so a key never sits here in the clear; nothing is written to disk until the
 * user exports it.
 */
object AppLog {
    enum class Level { Info, Warn, Error }
    data class Entry(val at: Long, val level: Level, val tag: String, val message: String)

    const val CAPACITY = 600
    private val buf = ArrayDeque<Entry>(CAPACITY)
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries

    /** Set by the app so messages are masked with the vault's values too. */
    @Volatile var vault: SecretStore? = null

    fun info(tag: String, message: String) = add(Level.Info, tag, message)
    fun warn(tag: String, message: String) = add(Level.Warn, tag, message)
    fun error(tag: String, message: String, e: Throwable? = null) =
        add(Level.Error, tag, if (e == null) message else "$message: ${e.javaClass.simpleName}${e.message?.let { " — $it" } ?: ""}")

    fun add(level: Level, tag: String, message: String, at: Long = System.currentTimeMillis()) {
        val safe = vault?.let { SecretGuard.mask(message, it) } ?: SecretGuard.redactPatterns(message)
        val e = Entry(at, level, tag, safe.orEmpty().take(2000))
        synchronized(buf) {
            if (buf.size >= CAPACITY) buf.removeFirst()
            buf.addLast(e)
            _entries.value = buf.toList()
        }
    }

    fun clear() = synchronized(buf) { buf.clear(); _entries.value = emptyList() }

    fun format(e: Entry): String = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(e.at)) +
        " ${e.level.name.first()} [${e.tag}] ${e.message}"

    /** Plain-text export with a header; every line is masked again on the way out. */
    fun export(header: String, sections: List<Pair<String, List<String>>> = emptyList()): String = buildString {
        appendLine(header)
        sections.forEach { (title, lines) -> appendLine(); appendLine("## $title"); lines.forEach { appendLine(it) } }
        appendLine(); appendLine("## Event log (${entries.value.size})")
        entries.value.forEach { appendLine(format(it)) }
    }.let { text -> vault?.let { SecretGuard.mask(text, it) } ?: SecretGuard.redactPatterns(text) }
}
