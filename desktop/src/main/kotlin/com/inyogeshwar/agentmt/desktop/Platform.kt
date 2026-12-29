package com.inyogeshwar.agentmt.desktop

import java.io.File

/** What the desktop app needs to know about the machine it runs on. */
object Platform {
    private val osName = (System.getProperty("os.name") ?: "").lowercase()
    val isWindows = osName.contains("win")
    val isMac = osName.contains("mac") || osName.contains("darwin")
    val isLinux = !isWindows && !isMac

    val label: String = when {
        isWindows -> "Windows"
        isMac -> "macOS"
        else -> "Linux"
    } + (System.getProperty("os.version")?.let { " $it" } ?: "") + " (${System.getProperty("os.arch") ?: "?"})"

    /**
     * Per-user app-data folder: %APPDATA%\AgentMT on Windows, ~/Library/Application Support/AgentMT on macOS,
     * $XDG_DATA_HOME/AgentMT (default ~/.local/share/AgentMT) on Linux. AGENTMT_HOME overrides it (tests, portable use).
     */
    val dataDir: File by lazy {
        val home = System.getProperty("user.home") ?: "."
        val dir = System.getenv("AGENTMT_HOME")?.takeIf { it.isNotBlank() }?.let(::File) ?: when {
            isWindows -> File(System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: "$home\\AppData\\Roaming", "AgentMT")
            isMac -> File(home, "Library/Application Support/AgentMT")
            else -> File(System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "AgentMT")
        }
        dir.apply { mkdirs() }
    }

    /** Name of the shell run_command uses, for the prompt and the UI. */
    val shellName: String = if (isWindows) "PowerShell" else if (isMac) "zsh/bash" else "bash"

    /** A process that runs [command] in the machine's shell inside [dir]. */
    fun shell(dir: File, command: String): ProcessBuilder {
        val cmd = when {
            isWindows -> listOf(powershell(), "-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", command)
            else -> listOf(posixShell(), "-lc", command)
        }
        return ProcessBuilder(cmd).directory(dir).also { pb ->
            pb.environment()["AGENTMT"] = "1"
            if (!isWindows) pb.environment().putIfAbsent("TERM", "dumb")
        }
    }

    private fun powershell(): String =
        listOf("pwsh.exe", "powershell.exe").firstOrNull { exe -> onPath(exe) } ?: "powershell.exe"

    private fun posixShell(): String = when {
        File("/bin/bash").canExecute() -> "/bin/bash"
        File("/usr/bin/bash").canExecute() -> "/usr/bin/bash"
        File("/bin/zsh").canExecute() -> "/bin/zsh"
        else -> "/bin/sh"
    }

    private fun onPath(exe: String): Boolean =
        (System.getenv("PATH") ?: "").split(File.pathSeparatorChar).any { File(it, exe).isFile }
}
