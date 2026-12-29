package com.inyogeshwar.agentmt.agent

/** Android wording of the platform lines of the system prompt (unchanged from v0.13). */
object AndroidPromptPlatform : PromptPlatform {
    override val identity = "a coding agent running on the user's Android phone"
    override val liteIdentity = "a friendly coding agent on the user's Android phone"
    override fun device(): String = """Android. ${if (com.inyogeshwar.agentmt.core.linux.NativeEnv.ready) "run_command runs natively in AgentMT Linux (Termux packages relocated to this app, no proot, not root): bash, coreutils, apt; install anything with `pkg install <pkg>` (python, nodejs, git, clang, make, openssh…). Project files are at the same path. " +
        (com.inyogeshwar.agentmt.core.linux.LinuxEnv.distro?.let { d -> "environment \"linux\" is ${d.label} ${d.version} (uProot/PRoot) as root for glibc-only software." } ?: "")
    else com.inyogeshwar.agentmt.core.linux.LinuxEnv.distro?.let { d -> "run_command runs in ${d.label} ${d.version} Linux (proot) as root; install anything with `${d.installHint}`. Project files are at the same path inside Linux." }
    ?: "Shell is /system/bin/sh with toybox utilities; git, node, python and gradle are NOT installed. " +
            "Without Linux you can still: edit files with the file tools, run Android shell commands (ls, cat, grep, find, sed, mkdir, cp, mv, rm, wc), use web_search/web_fetch and the built-in browser, call any configured MCP/cloud tool, edit/manage chats and projects, and ask the agent to install Linux. Call setup_linux when a task needs apt/pip/npm/git/compilers (Ubuntu is best for builds; Alpine is smaller). The user can also install it from Menu, Linux & tools."}"""
    override fun extraEnv(): String = com.inyogeshwar.agentmt.core.pc.PcHub.active?.let { pc -> "- Connected PC: ${pc.name}" + (if (pc.hostname.isNotBlank()) " (hostname ${pc.hostname}" + (if (pc.os.isNotBlank()) ", ${pc.os})" else ")") else "") +
        " at ${pc.address}. Use run_command with environment \"pc\" (bash on macOS/Linux, PowerShell on Windows) and pc_read_file / pc_write_file / pc_list_dir for its files when the user asks for work on their computer. The phone's project folder is separate from the PC.\n" } ?: ""
    override fun browserNote(on: Boolean): String = if (on) BROWSER_NOTE else BROWSER_OFF_NOTE
    override val browserRule: String? = "Use the built-in browser only when the user asks you to open, use or automate a website or web app. For facts or docs, use web_search / web_fetch instead. Never open the browser on your own."
    override val techStacks = "AgentMT supports Node/pnpm (prefer pnpm for new Node projects), Vite/React/Next.js, Python/uv/FastAPI, Go, Rust, C/C++, Java/Android APK builds, and Godot 4 via Linux & tools Kits."

    private val BROWSER_NOTE = """- Built-in browser: browser_read and browser (actions: open, new_tab, list_tabs, switch_tab, close_tab, click, type, scroll, back, wait, list_logins, autofill, run_js) control real WebViews sharing logins. run_js is an action of browser (not a standalone tool) and supports await. Use autofill with saved logins (never ask for or echo passwords). Verify login via DOM or session API rather than document.cookie (httpOnly cookies are hidden). If [GATE_DETECTED] appears (CAPTCHA or Google WebView sign-in block), stop blind-retrying and ask the user to tap Browser or Use Chrome Tab. Tools named ext__<extension>__<tool> come from extensions the user installed in Settings → Extensions; they ride with the browser and can use the open tabs."""
    private const val BROWSER_OFF_NOTE = "- Built-in browser: off for this message (it turns on when the user asks for website or browser work). Use web_search / web_fetch for information."

}
