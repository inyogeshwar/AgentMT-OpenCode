package com.inyogeshwar.agentmt.agent.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Runs [pb] to completion (or [timeout] seconds), streaming the output tail to [ctx]'s live progress.
 * Shared by Android's run_command (native/proot/sh) and the desktop's run_command (the machine's own shell).
 */
suspend fun runProcess(name: String, cmdText: String, pb: ProcessBuilder, timeout: Long, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
    val startedAt = System.currentTimeMillis()
    val lastOutputAt = java.util.concurrent.atomic.AtomicLong(startedAt)
    val lineCount = java.util.concurrent.atomic.AtomicInteger(0)
    val lastEmitAt = java.util.concurrent.atomic.AtomicLong(0L)
    ctx.onProgress(LiveToolState(toolName = name, command = cmdText, startedAt = startedAt, lastOutputAt = startedAt))
    val proc = pb.redirectErrorStream(true).start()
    val out = StringBuilder()
    val lock = Any()
    fun emitNow(force: Boolean = false) {
        val now = System.currentTimeMillis()
        val prev = lastEmitAt.get()
        if (!force && now - prev < 250L) return
        lastEmitAt.set(now)
        val tail = synchronized(lock) {
            if (out.length <= 2000) out.toString() else out.substring(out.length - 2000)
        }
        ctx.onProgress(
            LiveToolState(
                toolName = name,
                command = cmdText,
                outputTail = tail,
                lines = lineCount.get(),
                startedAt = startedAt,
                lastOutputAt = lastOutputAt.get(),
            )
        )
    }
    val reader = Thread {
        runCatching {
            proc.inputStream.bufferedReader().forEachLine { line ->
                synchronized(lock) {
                    if (out.length < 30_000) out.append(line).append('\n')
                }
                lineCount.incrementAndGet()
                lastOutputAt.set(System.currentTimeMillis())
                emitNow(force = false)
            }
        }
    }.apply { start() }
    var finished = false
    val deadline = System.currentTimeMillis() + timeout * 1000
    while (System.currentTimeMillis() < deadline && currentCoroutineContext().isActive) {
        if (proc.waitFor(200, TimeUnit.MILLISECONDS)) { finished = true; break }
    }
    if (!finished) proc.destroyForcibly()
    reader.join(1000)
    emitNow(force = true)
    val code = if (finished) proc.exitValue() else -1
    val text = synchronized(lock) { out.toString() }.ifEmpty { "(no output)" } +
        (if (synchronized(lock) { out.length >= 30_000 }) "\n… output truncated" else "") +
        "\n[exit ${if (finished) code else "timeout after ${timeout}s"}]"
    ToolResult(text, isError = code != 0)
}

/** Long-running commands started with run_command background=true. Output goes to a log file per process. */
object BackgroundProcs {
    class Bg(
        val id: Int,
        val command: String,
        val proc: Process,
        val log: java.io.File,
        val cwd: String = "",
        val projectName: String = "",
        val startedAt: Long = System.currentTimeMillis(),
    )
    private val all = java.util.concurrent.ConcurrentHashMap<Int, Bg>()
    private val next = java.util.concurrent.atomic.AtomicInteger(1)

    private val CMD_PORT_REGEX = Regex(
        """(?:--port[=\s]+|-p\s+|\bPORT=|:)(3\d{3}|4\d{3}|5\d{3}|6\d{3}|7\d{3}|8\d{3}|9\d{3}|\d{4,5})\b"""
    )
    private val LOG_PORT_REGEX = Regex(
        """(?:https?://)?(?:localhost|127\.0\.0\.1|0\.0\.0\.0|\[::\]|::):(\d{2,5})\b|(?:listening|started|running|ready|server)\s+(?:on|at)\s+(?:port\s+)?(\d{2,5})\b""",
        RegexOption.IGNORE_CASE,
    )

    fun detectPort(command: String, logTail: String = ""): Int? {
        if (logTail.isNotBlank()) {
            LOG_PORT_REGEX.findAll(logTail).lastOrNull()?.let { m ->
                val raw = m.groupValues[1].ifBlank { m.groupValues[2] }
                raw.toIntOrNull()?.takeIf { it in 80..65535 }?.let { return it }
            }
        }
        CMD_PORT_REGEX.findAll(command).lastOrNull()?.let { m ->
            m.groupValues[1].toIntOrNull()?.takeIf { it in 80..65535 }?.let { return it }
        }
        return null
    }

    fun start(command: String, pb: ProcessBuilder, cwd: String = "", projectName: String = ""): Bg {
        val id = next.getAndIncrement()
        val log = java.io.File(System.getProperty("java.io.tmpdir") ?: "/data/local/tmp", "agentmt-bg-$id.log")
        val proc = pb.redirectErrorStream(true).redirectOutput(log).start()
        return Bg(
            id = id,
            command = command,
            proc = proc,
            log = log,
            cwd = cwd.ifBlank { pb.directory()?.path.orEmpty() },
            projectName = projectName.ifBlank { pb.directory()?.name.orEmpty() },
            startedAt = System.currentTimeMillis(),
        ).also { all[id] = it }
    }

    fun tail(id: Int, chars: Int): String = all[id]?.log?.let { f -> runCatching {
        java.io.RandomAccessFile(f, "r").use { r -> val start = (r.length() - chars).coerceAtLeast(0); r.seek(start)
            ByteArray((r.length() - start).toInt()).also { r.readFully(it) }.toString(Charsets.UTF_8) }
    }.getOrDefault("") }.orEmpty()

    fun snapshot(): List<Bg> = all.values.sortedBy { it.id }

    fun runningCount(): Int = all.values.count { it.proc.isAlive }

    fun list(): String = all.values.sortedBy { it.id }.joinToString("\n") { b ->
        val port = detectPort(b.command, tail(b.id, 1200))
        val state = if (b.proc.isAlive) "running" else "exited ${runCatching { b.proc.exitValue() }.getOrDefault(-1)}"
        val where = buildString {
            if (b.projectName.isNotBlank()) append(" [${b.projectName}]")
            if (port != null) append(" http://localhost:$port")
            if (b.cwd.isNotBlank()) append(" (${b.cwd})")
        }
        "#${b.id} $state$where: ${b.command.take(100)}"
    }.ifEmpty { "No background processes." }

    fun stop(id: Int): Boolean = all[id]?.let { b ->
        runCatching {
            val pidField = runCatching { b.proc.javaClass.getDeclaredField("pid").apply { isAccessible = true }.getInt(b.proc) }.getOrNull()
            if (pidField != null && pidField > 0) {
                runCatching { ProcessBuilder("pkill", "-TERM", "-P", pidField.toString()).start().waitFor(1, TimeUnit.SECONDS) }
            }
            b.proc.destroy()
            if (!b.proc.waitFor(2, TimeUnit.SECONDS)) {
                if (pidField != null && pidField > 0) {
                    runCatching { ProcessBuilder("pkill", "-KILL", "-P", pidField.toString()).start().waitFor(1, TimeUnit.SECONDS) }
                }
                b.proc.destroyForcibly()
            }
        }
        true
    } ?: false

    fun stopAll(): Int {
        val ids = all.values.filter { it.proc.isAlive }.map { it.id }
        ids.forEach { stop(it) }
        return ids.size
    }

    fun clearExited() {
        val dead = all.entries.filter { !it.value.proc.isAlive }.map { it.key }
        dead.forEach { id ->
            all.remove(id)?.log?.let { runCatching { it.delete() } }
        }
    }
}

class BackgroundProcessTool : Tool {
    override val name = "background_process"
    override val kind = ToolKind.Execute
    override val description = "Manage commands started with run_command background=true: list, output (recent log) or stop."
    override val schema = schema(p("action", "string", "list, output or stop"), p("id", "integer", "Process number for output/stop"),
        required = listOf("action"))
    override fun target(args: JSONObject) = args.optString("action") + " " + args.optInt("id", 0)
    override fun summary(args: JSONObject) = when (args.optString("action")) { "stop" -> "Stopped process #${args.optInt("id")}"; "output" -> "Read output of #${args.optInt("id")}"; else -> "Listed background processes" }
    override suspend fun run(args: JSONObject, ctx: ToolContext) = when (args.optString("action")) {
        "output" -> ToolResult(BackgroundProcs.tail(args.optInt("id"), 8000).ifBlank { "(no output)" } + "\n\n" + BackgroundProcs.list())
        "stop" -> if (BackgroundProcs.stop(args.optInt("id"))) ToolResult("Stopped #${args.optInt("id")}") else ToolResult("No such process", true)
        else -> ToolResult(BackgroundProcs.list())
    }
}
