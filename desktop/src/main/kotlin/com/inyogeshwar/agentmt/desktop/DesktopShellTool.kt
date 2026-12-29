package com.inyogeshwar.agentmt.desktop

import com.inyogeshwar.agentmt.agent.tools.BackgroundProcs
import com.inyogeshwar.agentmt.agent.tools.Tool
import com.inyogeshwar.agentmt.agent.tools.ToolContext
import com.inyogeshwar.agentmt.agent.tools.ToolKind
import com.inyogeshwar.agentmt.agent.tools.ToolResult
import com.inyogeshwar.agentmt.agent.tools.p
import com.inyogeshwar.agentmt.agent.tools.runProcess
import com.inyogeshwar.agentmt.agent.tools.schema
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** run_command on desktop: bash (zsh/sh fallback) on macOS and Linux, PowerShell on Windows, in the project folder. */
class DesktopShellTool : Tool {
    override val name = "run_command"
    override val kind = ToolKind.Execute
    override val description = "Run a shell command on this computer (${Platform.label}) with ${Platform.shellName}. " +
        "It starts in the project folder (or cwd, relative to it) and runs as the user, so it can use every installed program " +
        "(git, node, python, compilers…). Output is capped. Use background=true for dev servers and watchers, then background_process."
    override val schema = schema(
        p("command", "string", if (Platform.isWindows) "PowerShell command line" else "bash command line"),
        p("timeout_seconds", "integer", "Max run time, default 120, max 1800"),
        p("cwd", "string", "Working directory relative to the project root (default: the root)"),
        p("background", "boolean", "Start and return after a few seconds without waiting (dev servers, watchers)"),
        required = listOf("command"),
    )
    override fun target(args: JSONObject) = args.optString("command")
    override fun summary(args: JSONObject) = "Ran ${target(args).take(80)}"
    override fun preview(args: JSONObject, ctx: ToolContext) = (if (Platform.isWindows) "PS> " else "$ ") + args.optString("command")

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
        val command = args.optString("command").trim()
        if (command.isEmpty()) return@withContext ToolResult("command is required", true)
        val timeout = args.optLong("timeout_seconds", 120).coerceIn(1, 1800)
        val root = ctx.ws.root.canonicalFile
        val dir = args.optString("cwd").trim().takeIf { it.isNotEmpty() }?.let { File(root, it).canonicalFile } ?: root
        if (!dir.path.startsWith(root.path)) return@withContext ToolResult("cwd must stay inside the project folder", true)
        if (!dir.isDirectory) return@withContext ToolResult("No such folder: ${dir.path}", true)
        val pb = Platform.shell(dir, command)
        if (args.optBoolean("background", false)) {
            val bg = BackgroundProcs.start(command, pb)
            delay(4000)
            return@withContext ToolResult("Started background process #${bg.id} (${if (bg.proc.isAlive) "running" else "exited ${bg.proc.exitValue()}"}).\n" +
                "First output:\n" + BackgroundProcs.tail(bg.id, 3000).ifBlank { "(none yet)" } +
                "\nUse background_process (output / stop) to manage it.")
        }
        try { runProcess(name, command, pb, timeout, ctx) }
        catch (e: java.io.IOException) { ToolResult("Could not start ${Platform.shellName}: ${e.message ?: e.javaClass.simpleName}", true) }
    }
}
