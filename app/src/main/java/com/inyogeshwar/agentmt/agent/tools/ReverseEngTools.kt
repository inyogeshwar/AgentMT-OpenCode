package com.inyogeshwar.agentmt.agent.tools

import com.inyogeshwar.agentmt.core.linux.LinuxEnv
import com.inyogeshwar.agentmt.core.linux.LinuxJobs
import com.inyogeshwar.agentmt.core.linux.ReverseEng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Runs a CLI inside the Ubuntu subsystem, streaming its combined output to a file so a huge dump never fills the
 * conversation: up to ~30 KB is returned inline, otherwise the first and last few KB plus the saved log path.
 */
internal object LinuxCliRunner {
    private const val INLINE_LIMIT = 30_000
    private const val HEAD_CHARS = 2_800
    private const val TAIL_CAP = 6_000
    private const val KEEP_TAIL = 4_000
    private const val DEFAULT_TIMEOUT_MS = 300_000L
    private const val MAX_TIMEOUT_MS = 1_800_000L

    data class Result(val exitCode: Int, val timedOut: Boolean, val output: String, val savedGuest: String?, val totalChars: Int)

    fun timeout(args: JSONObject): Long =
        args.optLong("timeout_ms", DEFAULT_TIMEOUT_MS).coerceIn(5_000L, MAX_TIMEOUT_MS)

    fun run(prefix: String, program: String, args: String, timeoutMs: Long, workGuest: String, outGuest: String): Result {
        val workDir = LinuxEnv.hostPath(workGuest).apply { mkdirs() }
        val outDir = LinuxEnv.hostPath(outGuest).apply { mkdirs() }
        val cmd = "cd ${shq(workGuest)} && $program $args"
        val proc = LinuxEnv.process(workDir, cmd).redirectErrorStream(true).start()
        val stamp = System.currentTimeMillis()
        val tmp = File(outDir, ".$prefix-$stamp.tmp")
        val head = StringBuilder()
        val tail = LinuxJobs.Tail(TAIL_CAP)
        val total = java.util.concurrent.atomic.AtomicInteger(0)
        val reader = Thread({
            try {
                proc.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
                    tmp.outputStream().bufferedWriter(Charsets.UTF_8).use { w ->
                        val buf = CharArray(4096)
                        while (true) {
                            val n = r.read(buf)
                            if (n < 0) break
                            w.write(buf, 0, n)
                            if (head.length < HEAD_CHARS) {
                                val room = HEAD_CHARS - head.length
                                head.append(buf, 0, minOf(n, room))
                            }
                            tail.feed(String(buf, 0, n))
                            total.addAndGet(n)
                        }
                    }
                }
            } catch (_: Throwable) {
                // Process was killed on timeout or the pipe closed; whatever was captured stays valid.
            }
        }, "agentmt-cli-reader").apply { isDaemon = true; start() }

        val finished = try {
            proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt(); false
        }
        var timedOut = false
        if (!finished) {
            timedOut = true
            runCatching { proc.destroyForcibly() }
            runCatching { proc.inputStream.close() }
        }
        runCatching { reader.join(if (timedOut) 4000 else 15_000) }
        if (proc.isAlive) runCatching { proc.destroyForcibly() }
        val exit = if (finished) runCatching { proc.exitValue() }.getOrDefault(-1) else -1
        if (reader.isAlive && !timedOut) runCatching { reader.join(2000) }

        val chars = total.get()
        if (chars > INLINE_LIMIT) {
            val saved = File(outDir, "$prefix-$stamp.log")
            val ok = runCatching {
                if (!tmp.renameTo(saved)) { tmp.copyTo(saved, overwrite = true); tmp.delete() }
            }.isSuccess
            val guest = "$outGuest/${saved.name}"
            val body = buildString {
                append(head.toString().trimEnd())
                append("\n\n… output truncated (${chars} chars total). Full log saved inside Linux at $guest")
                append(if (ok) " — inspect it with run_command (head/tail/grep)." else " (could not move the temporary log).")
                append(" …\n\n")
                append(tail.text().trim().takeLast(KEEP_TAIL))
            }
            return Result(exit, timedOut, body, if (ok) guest else null, chars)
        }
        val body = runCatching { if (tmp.isFile) tmp.readText(Charsets.UTF_8) else "" }.getOrDefault("")
        runCatching { tmp.delete() }
        return Result(exit, timedOut, body, null, chars)
    }

    private fun shq(s: String) = "'" + s.replace("'", "'\"'\"'") + "'"
}

/** Runs the REA CLI inside Ubuntu Linux. Refuses politely until REA is installed and switched on. */
class ReaExecTool(private val rev: ReverseEng) : Tool {
    override val name = "rea_exec"
    override val kind = ToolKind.Execute
    override val description = "Run the REA reverse-engineering CLI inside Ubuntu Linux on the phone. " +
        "Pass the program arguments in `args` (everything after `rea`), for example `--help` or an analyze/scan command. " +
        "Output over ~30 KB is saved to a log file and only its start and end are shown. " +
        "Only inspect software the user owns or is authorized to examine; never download an app or APK from the internet to analyze it. " +
        "Load the reverse-engineering skill before the first call. Needs REA installed and enabled in Settings → Reverse engineering. " +
        "Check status and the doctor report with rea_info."
    override val schema = schema(
        p("args", "string", "Arguments for the rea program (everything after `rea`); use \"--help\" to list commands"),
        p("timeout_ms", "integer", "Optional timeout in milliseconds (5000–1800000, default 300000)"),
        required = listOf("args"),
    )
    override fun target(args: JSONObject) = args.optString("args").trim()
    override fun summary(args: JSONObject) = "REA ${target(args).take(80)}".trim()

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
        rev.reaBlockReason()?.let { return@withContext ToolResult(it, true) }
        val cliArgs = args.optString("args").trim()
        if (cliArgs.isEmpty()) return@withContext ToolResult("Pass arguments for rea in `args` (for example \"--help\").", true)
        val timeout = LinuxCliRunner.timeout(args)
        val out = LinuxCliRunner.run("rea", "rea", cliArgs, timeout, "/root/work", "/root/work/rea_out")
        val text = buildString {
            if (out.output.isNotBlank()) append(out.output.trimEnd())
            if (out.timedOut) {
                if (isNotEmpty()) append("\n\n")
                append("Timed out after ${timeout / 1000}s. A first import can be slow; check for partial files before retrying, or raise timeout_ms (max 1800s).")
            } else if (out.exitCode != 0) {
                if (isNotEmpty()) append("\n\n")
                append("REA exited with code ${out.exitCode}. Run rea_info for status/doctor, or rea_exec with args=\"--help\" for usage. " +
                    "If an engine is missing, the user can retry setup in Settings → Reverse engineering (finished downloads are kept).")
            }
            if (isEmpty()) append("(no output)")
        }
        ToolResult(text, out.timedOut || out.exitCode != 0)
    }
}

/** Reports whether REA is installed, switched on, affected by a running setup, plus its doctor report. */
class ReaInfoTool(private val rev: ReverseEng) : Tool {
    override val name = "rea_info"
    override val kind = ToolKind.Read
    override val description = "Status of the REA reverse-engineering integration: whether it is installed and switched on, " +
        "setup progress or the last failure, installed engine versions, and the latest doctor report. Read-only; use before rea_exec."
    override val schema = schema()
    override fun target(args: JSONObject) = "REA"
    override fun summary(args: JSONObject) = "Checked REA status"
    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult =
        ToolResult(rev.reaStatusText())
}

/** Runs Craft Anything inside Ubuntu Linux with clean-room defaults and mutation subcommands blocked. */
class CraftExecTool(private val rev: ReverseEng) : Tool {
    override val name = "craft_exec"
    override val kind = ToolKind.Execute
    override val description = "Run the Craft Anything CLI inside Ubuntu Linux on the phone to study how a website, app, game, binary, " +
        "APK, Electron/JavaScript app or firmware works, or to compare your own rebuild against the original. " +
        "Pass the program arguments in `args` (everything after `craft-anything-cli`); use \"--help\" to list commands. " +
        "Clean-room mode is the default — add `--deep` only when the user says they own or may examine the software. " +
        "Mutating commands (`rebuild`, `setup`, `mcp`, `*_change`) are blocked: edit your own project with the workspace tools instead. " +
        "Craft Anything is early alpha; only use it on software the user owns or is authorized to examine, and never to bypass DRM, logins or anti-cheat. " +
        "Load the craft-anything skill before the first call. Needs Craft Anything installed and enabled in Settings → Reverse engineering. " +
        "Check status and doctor report with craft_info."
    override val schema = schema(
        p("args", "string", "Arguments for craft-anything-cli (everything after the program name); use \"--help\" to list commands"),
        p("timeout_ms", "integer", "Optional timeout in milliseconds (5000–1800000, default 300000)"),
        required = listOf("args"),
    )
    override fun target(args: JSONObject) = args.optString("args").trim()
    override fun summary(args: JSONObject) = "Craft ${target(args).take(80)}".trim()

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
        val cliArgs = args.optString("args").trim()
        if (cliArgs.isEmpty()) return@withContext ToolResult("Pass arguments for craft-anything-cli in `args` (for example \"--help\").", true)
        craftBlockedCommand(cliArgs)?.let { blocked ->
            return@withContext ToolResult(
                "Blocked: Craft Anything's `$blocked` command cannot be run by the agent. " +
                    "Mutating commands (`rebuild`, `setup`, `mcp`, `*_change`) are reserved for the user in Settings → Reverse engineering. " +
                    "Write and build your own implementation with the normal file/edit tools, and use craft_exec only for study commands.",
                true,
            )
        }
        rev.craftBlockReason()?.let { return@withContext ToolResult(it, true) }
        val timeout = LinuxCliRunner.timeout(args)
        val out = LinuxCliRunner.run("craft", "craft-anything-cli", cliArgs, timeout, "/root/work", "/root/work/craft_out")
        val text = buildString {
            if (out.output.isNotBlank()) append(out.output.trimEnd())
            if (out.timedOut) {
                if (isNotEmpty()) append("\n\n")
                append("Timed out after ${timeout / 1000}s. Craft Anything is early alpha and some analyses are slow; " +
                    "check for partial results before retrying, or raise timeout_ms (max 1800s).")
            } else if (out.exitCode != 0) {
                if (isNotEmpty()) append("\n\n")
                append("Craft Anything exited with code ${out.exitCode}. Run craft_info for the doctor report, or craft_exec with args=\"--help\" for usage. " +
                    "If it keeps failing, retry setup in Settings → Reverse engineering (finished downloads are kept).")
            }
            if (isEmpty()) append("(no output)")
        }
        ToolResult(text, out.timedOut || out.exitCode != 0)
    }
}

/** Reports whether Craft Anything is installed, switched on, affected by a running setup, plus version and doctor. */
class CraftInfoTool(private val rev: ReverseEng) : Tool {
    override val name = "craft_info"
    override val kind = ToolKind.Read
    override val description = "Status of the Craft Anything integration: installed or not, switched on, setup progress or last failure, " +
        "release version, shared Ghidra availability for Deep mode and the latest doctor report. Read-only; use before craft_exec."
    override val schema = schema()
    override fun target(args: JSONObject) = "Craft Anything"
    override fun summary(args: JSONObject) = "Checked Craft Anything status"
    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult =
        ToolResult(rev.craftStatusText())
}

/** First non-flag token of a Craft Anything argument string when it is a blocked mutation subcommand. */
internal fun craftBlockedCommand(args: String): String? {
    val token = args.trim().split(Regex("\\s+")).firstOrNull { it.isNotEmpty() && !it.startsWith("-") } ?: return null
    val name = token.trim('"', '\'', '`').lowercase()
    return if (name in setOf("rebuild", "setup", "mcp") || name.endsWith("_change")) name else null
}
