package com.inyogeshwar.agentmt.agent.tools

import com.inyogeshwar.agentmt.agent.llm.Http
import com.inyogeshwar.agentmt.agent.llm.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Runs a command in one of several environments: "native" (AgentMT Linux: Termux packages, no proot), "linux"
 * (proot Ubuntu/Alpine), "termux" (the user's Termux app via RUN_COMMAND), "android" (/system/bin/sh) or "pc"
 * (the connected PC through the AgentMT PC companion).
 */
class ShellTool : Tool {
    override val name = "run_command"
    override val kind = ToolKind.Execute
    override val description: String get() {
        val native = com.inyogeshwar.agentmt.core.linux.NativeEnv.ready
        val d = com.inyogeshwar.agentmt.core.linux.LinuxEnv.distro
        val pc = com.inyogeshwar.agentmt.core.pc.PcHub.active
        val envs = buildList {
            if (native) add("\"native\" = AgentMT Linux (default): Termux packages running natively, fast, no root; install with `pkg install <pkg>` (python nodejs git clang make openssh…)")
            if (d != null) add("\"linux\" = ${d.label} ${d.version} (uProot/PRoot) as root (${d.shell})" + (if (!native) " (default)" else "") + "; install with `${d.installHint}`" +
                (if (d.pkg == "apt") ", pip needs --break-system-packages" else ""))
            if (com.inyogeshwar.agentmt.core.termux.TermuxBridge.active) add("\"termux\" = the user's own Termux app (sees shared storage and its home only)")
            add("\"android\" = Android's sh with toybox (ls, cat, grep, find, sed…)" + if (!native && d == null) " (default)" else "")
            if (pc != null) add("\"pc\" = the user's computer ${pc.name} (${pc.os.ifBlank { "PC" }}); paths and cwd are on the PC")
        }
        return "Run a shell command. Environments: " + envs.joinToString("; ") + ". Local environments start in the project folder. " +
            "Check installed_tools first and use a program that is already installed; install only if it is missing." +
            (if (!native && d == null) " No git/node/python on the phone yet: the user can install AgentMT Linux from Menu, Linux & tools." else "") + " Output is capped."
    }
    override val schema = schema(p("command", "string", "The command line"),
        p("timeout_seconds", "integer", "Max run time, default 60, max 600"),
        p("environment", "string", "native, linux, termux, android or pc. Omit for the default."),
        p("cwd", "string", "Only for environment pc: working directory on the PC (default: the companion's root/home)"),
        p("background", "boolean", "Start and return after a few seconds without waiting (dev servers, watchers). Manage it with background_process. Not for termux/pc."),
        required = listOf("command"))
    override fun target(args: JSONObject) = args.optString("command")
    override fun environment(args: JSONObject): String = when (
        pickEnv(args.optString("environment", ""), com.inyogeshwar.agentmt.core.linux.NativeEnv.ready, com.inyogeshwar.agentmt.core.linux.LinuxEnv.ready)
    ) {
        "pc" -> "pc"
        "native", "linux" -> "linux"
        else -> "phone"
    }
    override fun summary(args: JSONObject) = "Ran ${target(args).take(80)}" + args.optString("environment").takeIf { it == "pc" }?.let { " on PC" }.orEmpty()
    override fun preview(args: JSONObject, ctx: ToolContext) = (if (args.optString("environment") == "pc")
        "[${com.inyogeshwar.agentmt.core.pc.PcHub.active?.name ?: "PC"}] " else "") + "$ " + args.optString("command")

    companion object {
        /** Which environment a call runs in. Pure so it can be unit-tested. */
        fun pickEnv(requested: String, nativeReady: Boolean, prootReady: Boolean): String = when (requested.trim().lowercase()) {
            "" -> if (nativeReady) "native" else if (prootReady) "linux" else "android"
            "linux", "proot" -> if (prootReady) "linux" else if (nativeReady) "native" else "android"
            else -> requested.trim().lowercase()
        }
    }

    override suspend fun run(args: JSONObject, ctx: ToolContext) = withContext(Dispatchers.IO) {
        val timeout = args.optLong("timeout_seconds", 60).coerceIn(1, 600)
        val command = args.optString("command")
        val env = pickEnv(args.optString("environment", ""), com.inyogeshwar.agentmt.core.linux.NativeEnv.ready,
            com.inyogeshwar.agentmt.core.linux.LinuxEnv.ready)
        when (env) {
            "pc" -> {
                val link = com.inyogeshwar.agentmt.core.pc.PcHub.link
                val pc = com.inyogeshwar.agentmt.core.pc.PcHub.active
                    ?: return@withContext ToolResult("No PC is connected. The user can pair one in Settings → Connect to PC.", true)
                val r = try { link!!.exec(pc, command, args.optString("cwd").ifBlank { null }, timeout.toInt()) }
                    catch (e: Exception) { return@withContext ToolResult("PC ${pc.name} (${pc.address}) failed: ${e.message ?: e.javaClass.simpleName}", true) }
                val text = buildString {
                    if (r.stdout.isNotEmpty()) append(r.stdout.take(30_000).trimEnd()).append('\n')
                    if (r.stderr.isNotEmpty()) append("[stderr]\n").append(r.stderr.take(10_000).trimEnd()).append('\n')
                    if (isEmpty()) append("(no output)\n")
                    append("[exit ${if (r.timedOut) "timeout after ${timeout}s" else r.exitCode} on ${pc.name}]")
                }
                return@withContext ToolResult(text, isError = r.timedOut || r.exitCode != 0)
            }
            "termux" -> {
                val tb = com.inyogeshwar.agentmt.core.termux.TermuxBridge
                if (!tb.ready()) return@withContext ToolResult("Termux is not installed or AgentMT has no RUN_COMMAND permission. Use environment native or android.", true)
                val dir = ctx.ws.root.path.takeIf { tb.canSee(it) }
                val r = (try { tb.run(command, dir, timeout * 1000) } catch (e: Exception) { return@withContext ToolResult("Termux: ${e.message}", true) })
                    ?: return@withContext ToolResult("Timed out after ${timeout}s (the command keeps running inside Termux).", true)
                return@withContext ToolResult(r.text().take(40_000), isError = !r.ok)
            }
            "native" -> if (!com.inyogeshwar.agentmt.core.linux.NativeEnv.ready)
                return@withContext ToolResult("AgentMT Linux is not installed. Install it in Menu → Linux & tools, or use environment android.", true)
            "android" -> {}
            "linux" -> {}
            else -> return@withContext ToolResult("Unknown environment \"$env\". Use native, linux, termux, android or pc.", true)
        }
        val pb = when (env) {
            "native" -> com.inyogeshwar.agentmt.core.linux.NativeEnv.process(ctx.ws.root, command)
            "linux" -> com.inyogeshwar.agentmt.core.linux.LinuxEnv.process(ctx.ws.root, command)
            else -> ProcessBuilder("/system/bin/sh", "-c", command).directory(ctx.ws.root)
        }
        if (args.optBoolean("background", false)) {
            val bg = BackgroundProcs.start(command, pb, cwd = ctx.ws.root.path, projectName = ctx.ws.root.name)
            kotlinx.coroutines.delay(4000)
            val tail = BackgroundProcs.tail(bg.id, 3000)
            val port = BackgroundProcs.detectPort(command, tail)
            val portNote = if (port != null) " on http://localhost:$port" else ""
            return@withContext ToolResult("Started background process #${bg.id} in ${ctx.ws.root.name}$portNote (${if (bg.proc.isAlive) "running" else "exited ${bg.proc.exitValue()}"}).\n" +
                "First output:\n" + tail.ifBlank { "(none yet)" } +
                "\nUse background_process (output / stop) to manage it.")
        }
        runProcess(name, args.optString("command"), pb, timeout, ctx)
    }
}

/** Installs the built-in Linux userland so commands, git, Node and Python work without leaving the chat. */
class SetupLinuxTool : Tool {
    override val name = "setup_linux"
    override val kind = ToolKind.Execute
    override val description: String get() {
        val supported = com.inyogeshwar.agentmt.core.linux.LinuxEnv.supported
        if (com.inyogeshwar.agentmt.core.linux.NativeEnv.ready) return "AgentMT Linux (native) is already installed and run_command uses it; install packages with `pkg install`. " +
            "Call this only if a task needs glibc software: it installs proot Ubuntu 24.04 (or Alpine), used with run_command environment \"linux\"."
        if (!supported) return "This device cannot run the built-in Linux environment. Use run_command with environment \"android\" instead."
        val ready = com.inyogeshwar.agentmt.core.linux.LinuxEnv.distro
        if (ready != null) return "Linux is already installed (${ready.label} ${ready.version}). Use run_command without installing it again."
        return "Install a real Linux userland (Ubuntu 24.04, 29 MB download, or Alpine) inside the app. " +
            "Do this when a task needs git, Node, Python, a compiler or Linux packages; it takes a few minutes. " +
            "Then run_command uses Linux automatically. Ubuntu is the best default for builds."
    }
    override val schema = schema(
        p("distro", "string", "ubuntu (default, best for builds) or alpine (small, fast)"),
        required = emptyList())
    override fun target(args: JSONObject) = args.optString("distro", "ubuntu").ifBlank { "ubuntu" }
    override fun summary(args: JSONObject) = "Installing ${target(args).replaceFirstChar { it.uppercase() }} Linux"
    override fun preview(args: JSONObject, ctx: ToolContext) = "Download and install ${target(args)} Linux inside the app"

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult {
        val linux = com.inyogeshwar.agentmt.core.linux.LinuxEnv
        if (!linux.supported) return ToolResult("This device cannot run the built-in Linux environment (arm64 is required). " +
            "Use run_command with environment \"android\" instead.", true)
        val requested = com.inyogeshwar.agentmt.core.linux.Distro.entries
            .firstOrNull { it.id == target(args).lowercase() } ?: com.inyogeshwar.agentmt.core.linux.Distro.Ubuntu
        linux.distro?.let { active ->
            if (linux.installed(requested) && active == requested) {
                return ToolResult("Linux is already installed and active: ${active.label} ${active.version}. Use run_command directly.")
            }
        }
        linux.install(requested)
        val state = linux.state.value
        return when (state) {
            is com.inyogeshwar.agentmt.core.linux.LinuxEnv.State.Ready ->
                ToolResult("Installed ${state.distro.label} ${state.distro.version}. run_command now uses Linux; check installed_tools before installing packages.")
            is com.inyogeshwar.agentmt.core.linux.LinuxEnv.State.Failed ->
                ToolResult("Linux install failed: ${state.message}. Check the user's network, then try again.", true)
            else -> ToolResult("Linux install did not finish (${state.javaClass.simpleName}). Try again.", true)
        }
    }
}

