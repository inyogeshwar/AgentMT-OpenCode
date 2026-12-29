package com.inyogeshwar.agentmt.core.linux

import android.content.Context
import com.inyogeshwar.agentmt.data.prefs.AppSettings
import com.inyogeshwar.agentmt.data.prefs.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Result of a setup script's progress markers (`@@STEP`, `@@WARN`, `@@FAIL`, `@@RETRY`, `@@DONE`). */
data class SetupProgress(
    val running: Boolean = false,
    val step: Int = 0,
    val total: Int = 0,
    val label: String = "",
    val warnings: List<String> = emptyList(),
    val failure: String? = null,
    val retry: Int? = null,
    val done: Boolean = false,
)

/** Parser for the line protocol the REA and Craft Anything setup scripts write to disk. */
object SetupMarkers {
    fun parse(text: String): SetupProgress {
        var step = 0; var total = 0; var label = ""
        val warnings = ArrayList<String>()
        var failure: String? = null; var retry: Int? = null; var done = false
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("@@STEP ") -> {
                    val rest = line.removePrefix("@@STEP ").trim()
                    val frac = rest.substringBefore(' ')
                    val num = frac.substringBefore('/').toIntOrNull()
                    val tot = frac.substringAfter('/', "").toIntOrNull()
                    if (num != null && tot != null && tot > 0) {
                        step = num; total = tot; label = rest.substringAfter(' ', "").trim()
                    }
                }
                line.startsWith("@@WARN ") -> warnings += line.removePrefix("@@WARN ").trim()
                line.startsWith("@@FAIL") -> failure = line.removePrefix("@@FAIL").trim().ifEmpty { "Setup failed." }
                line.startsWith("@@RETRY ") -> retry = line.removePrefix("@@RETRY ").trim().toIntOrNull()
                line == "@@DONE" -> done = true
            }
        }
        return SetupProgress(step = step, total = total, label = label, warnings = warnings.takeLast(8),
            failure = failure, retry = retry, done = done)
    }
}

/**
 * Owns the optional REA and Craft Anything integrations:
 * - checks whether each CLI is installed and switched on in settings;
 * - launches setup/update/remove as serialized [LinuxJobs] jobs inside Ubuntu Linux (installing Ubuntu first if needed);
 * - reads the small readiness/doctor/progress files the setup scripts write under `/var/lib/agentmt`;
 * - turns that state into agent status reports, prompt notes and run-tool block reasons.
 */
class ReverseEng(
    private val context: Context,
    private val jobs: LinuxJobs,
    private val settings: SettingsStore,
) {
    data class Snapshot(
        val reaReady: List<String> = emptyList(),
        val reaDoctor: String = "",
        val reaProgress: SetupProgress = SetupProgress(),
        val craftReady: List<String> = emptyList(),
        val craftDoctor: String = "",
        val craftProgress: SetupProgress = SetupProgress(),
        val preparing: String? = null,
        val notice: String? = null,
        val busy: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    @Volatile private var preparing: String? = null
    @Volatile private var notice: String? = null

    init {
        scope.launch { jobs.jobs.collect { refresh() } }
        scope.launch { LinuxEnv.state.collect { refresh() } }
        refresh()
    }

    private fun guestFile(name: String) = LinuxEnv.hostPath("/var/lib/agentmt/$name")

    private fun readGuest(name: String, linuxReady: Boolean): String = if (!linuxReady) "" else runCatching {
        val f = guestFile(name)
        if (f.isFile && f.length() <= 512 * 1024) f.readText() else ""
    }.getOrDefault("")

    private fun clearGuest(name: String) {
        runCatching { if (LinuxEnv.ready) guestFile(name).delete() }
    }

    private fun progressFor(job: LinuxJobs.Job?, file: String, removingLabel: String, linuxReady: Boolean): SetupProgress {
        if (job == null) return SetupProgress()
        val parsed = SetupMarkers.parse(readGuest(file, linuxReady))
        if (job.running) {
            val removing = job.title.endsWith(" remove")
            return parsed.copy(
                running = true,
                step = if (removing) 0 else parsed.step,
                total = if (removing) 0 else parsed.total,
                label = if (removing) removingLabel else parsed.label,
                failure = null,
                done = false,
            )
        }
        val exit = job.exitCode
        val failure = parsed.failure ?: if (exit != null && exit != 0) "Setup stopped (exit $exit). See the setup log and tap Retry." else null
        return parsed.copy(running = false, failure = failure, done = parsed.done || exit == 0)
    }

    /** Re-reads readiness/doctor/progress files and the current job list. Safe to call from any thread. */
    @Synchronized
    fun refresh() {
        runCatching {
            val allJobs = jobs.jobs.value
            val linuxReady = runCatching { LinuxEnv.ready }.getOrDefault(false)
            val reaJob = allJobs.lastOrNull { it.title.startsWith("REA ") }
            val craftJob = allJobs.lastOrNull { it.title.startsWith("Craft ") }
            val busyJob = allJobs.firstOrNull { it.running }
            val installingLinux = runCatching { LinuxEnv.state.value is LinuxEnv.State.Installing }.getOrDefault(false)
            _snapshot.value = Snapshot(
                reaReady = readGuest("rea_ready", linuxReady).lines().map { it.trim() }.filter { it.isNotEmpty() },
                reaDoctor = readGuest("rea_doctor.json", linuxReady),
                reaProgress = progressFor(reaJob, "rea_progress", "Removing REA…", linuxReady),
                craftReady = readGuest("craft_ready", linuxReady).lines().map { it.trim() }.filter { it.isNotEmpty() },
                craftDoctor = readGuest("craft_doctor.txt", linuxReady),
                craftProgress = progressFor(craftJob, "craft_progress", "Removing Craft Anything…", linuxReady),
                preparing = preparing,
                notice = notice,
                busy = busyJob?.title ?: if (installingLinux) "Linux install" else null,
            )
        }
    }

    private fun asset(name: String): String = context.assets.open(name).bufferedReader().use { it.readText() }

    private fun busyText(title: String) =
        "Another setup ($title) is running right now. Wait for it to finish (they share the package manager), then try again."

    private fun canStart(): Boolean {
        if (!LinuxEnv.supported) {
            notice = "REA and Craft Anything need the full build on a 64-bit ARM phone with Ubuntu Linux."
            refresh(); return false
        }
        if (preparing != null) {
            notice = busyText(preparing ?: "another setup")
            refresh(); return false
        }
        val running = jobs.jobs.value.firstOrNull { it.running }
        val installingLinux = runCatching { LinuxEnv.state.value is LinuxEnv.State.Installing }.getOrDefault(false)
        if (running != null || installingLinux) {
            notice = busyText(running?.title ?: "Linux install")
            refresh(); return false
        }
        return true
    }

    /** Makes sure Ubuntu is installed and active. Returns an error message or null. */
    private suspend fun ensureUbuntu(): String? {
        if (LinuxEnv.ready && LinuxEnv.distro == Distro.Ubuntu) return null
        if (!LinuxEnv.installed(Distro.Ubuntu)) {
            LinuxEnv.install(Distro.Ubuntu)
            if (LinuxEnv.distro != Distro.Ubuntu && !LinuxEnv.ready) {
                if (LinuxEnv.installed(Distro.Ubuntu)) LinuxEnv.setActive(Distro.Ubuntu)
            }
            if (LinuxEnv.distro != Distro.Ubuntu) {
                val err = (LinuxEnv.state.value as? LinuxEnv.State.Failed)?.message
                return "Could not install Ubuntu Linux" + (if (!err.isNullOrBlank()) ": $err" else ".")
            }
        } else {
            LinuxEnv.setActive(Distro.Ubuntu)
        }
        return if (LinuxEnv.distro == Distro.Ubuntu) null else "Ubuntu Linux is not ready."
    }

    private fun startSetup(kind: String, mode: String) {
        if (!canStart()) return
        notice = null
        val label = if (kind == "rea") "Preparing Ubuntu Linux for REA…" else "Preparing Ubuntu Linux for Craft Anything…"
        preparing = label
        refresh()
        scope.launch {
            var error: String? = null
            try {
                ensureUbuntu()?.let { error = it; return@launch }
                val s = settings.state.value
                if (kind == "rea") {
                    clearGuest("rea_ready"); clearGuest("rea_progress"); clearGuest("rea_doctor.json"); clearGuest("rea_doctor.err")
                    val script = asset("reverse/rea_setup.sh")
                        .replace("@MODE@", mode)
                        .replace("@JADX@", if (s.reaJadx) "1" else "0")
                        .replace("@GHIDRA@", if (s.reaGhidra) "1" else "0")
                        .replace("@EXTRAS@", if (s.reaExtras) "1" else "0")
                    jobs.run(if (mode == "update") "REA update" else "REA setup", script) { code ->
                        if (code == 0 && mode == "setup") settings.update { it.copy(reaEnabled = true) }
                        refresh()
                    }
                } else {
                    clearGuest("craft_ready"); clearGuest("craft_progress"); clearGuest("craft_doctor.txt")
                    val script = asset("reverse/craft_setup.sh").replace("@MODE@", mode)
                    jobs.run(if (mode == "update") "Craft update" else "Craft setup", script) { code ->
                        if (code == 0 && mode == "setup") settings.update { it.copy(craftEnabled = true) }
                        refresh()
                    }
                }
            } catch (e: Throwable) {
                error = "Could not start setup: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                preparing = null
                if (error != null) notice = error
                refresh()
            }
        }
    }

    fun installRea() { startSetup("rea", "setup") }
    fun updateRea() { startSetup("rea", "update") }
    fun installCraft() { startSetup("craft", "setup") }
    fun updateCraft() { startSetup("craft", "update") }

    fun dismissNotice() { notice = null; refresh() }

    fun removeRea() {
        if (!canStart()) return
        notice = null
        clearGuest("rea_ready"); clearGuest("rea_progress"); clearGuest("rea_doctor.json"); clearGuest("rea_doctor.err")
        val script = """
rm -rf /opt/rea-npm /opt/rea-android /opt/ghidra /opt/ghidra_*_PUBLIC /opt/agentmt-ghidra-unpack /opt/rizin \
  /usr/local/bin/rea /usr/local/bin/rizin /usr/local/bin/rz-bin /usr/local/bin/rz-asm /usr/local/bin/rz-hash /usr/local/bin/rz-diff /usr/local/bin/rz-find \
  /var/lib/agentmt/rea.env /var/lib/agentmt/rea_ready /var/lib/agentmt/rea_progress /var/lib/agentmt/rea_doctor.json \
  /var/lib/agentmt/rea_doctor.err /var/lib/agentmt/ghidra_build.log /root/work/rea_out
echo "REA removed."
""".trimIndent()
        settings.update { it.copy(reaEnabled = false, reaJadx = true, reaGhidra = true, reaExtras = false) }
        jobs.run("REA remove", script) { refresh() }
        refresh()
    }

    fun removeCraft() {
        if (!canStart()) return
        notice = null
        clearGuest("craft_ready"); clearGuest("craft_progress"); clearGuest("craft_doctor.txt")
        val script = """
rm -rf /opt/craft-anything /opt/craft-anything-* /usr/local/bin/craft-anything-cli \
  /var/lib/agentmt/craft_ready /var/lib/agentmt/craft_progress /var/lib/agentmt/craft_doctor.txt /root/work/craft_out
echo "Craft Anything removed."
""".trimIndent()
        settings.update { it.copy(craftEnabled = false) }
        jobs.run("Craft remove", script) { refresh() }
        refresh()
    }

    /** Why the agent may not run `rea <args>` right now (null when allowed). */
    fun reaBlockReason(): String? {
        refresh()
        val snap = _snapshot.value
        if (snap.reaProgress.running) return "REA setup is still running (${progressSummary(snap.reaProgress)}). Wait for it to finish, then try again."
        if (snap.reaReady.isEmpty()) {
            val fail = snap.reaProgress.failure
            return "REA is not set up. Do not retry. Tell the user to open Settings → Reverse engineering → REA, switch it on and tap Install (one time)." +
                (if (fail != null) " Last setup problem: $fail" else "")
        }
        if (!settings.state.value.reaEnabled) return "REA is installed but switched off. Ask the user to switch it on in Settings → Reverse engineering → REA."
        if (!runCatching { LinuxEnv.ready }.getOrDefault(false)) return "Linux is not ready. Ask the user to check Settings → Linux & terminal."
        return null
    }

    /** Why the agent may not run `craft-anything-cli <args>` right now (null when allowed). */
    fun craftBlockReason(): String? {
        refresh()
        val snap = _snapshot.value
        if (snap.craftProgress.running) return "Craft Anything setup is still running (${progressSummary(snap.craftProgress)}). Wait for it to finish, then try again."
        if (snap.craftReady.isEmpty()) {
            val fail = snap.craftProgress.failure
            return "Craft Anything is not set up. Do not retry. Tell the user to open Settings → Reverse engineering, switch on Craft Anything and tap Install (one time)." +
                (if (fail != null) " Last setup problem: $fail" else "")
        }
        if (!settings.state.value.craftEnabled) return "Craft Anything is installed but switched off. Ask the user to switch it on in Settings → Reverse engineering."
        if (!runCatching { LinuxEnv.ready }.getOrDefault(false)) return "Linux is not ready. Ask the user to check Settings → Linux & terminal."
        return null
    }

    fun reaStatusText(): String {
        refresh()
        val s = settings.state.value
        val snap = _snapshot.value
        val p = snap.reaProgress
        return when {
            p.running -> "REA setup is running: ${progressSummary(p)}. Wait for it to finish before running REA."
            snap.reaReady.isEmpty() -> "REA is not set up." +
                (p.failure?.let { " Last setup problem: $it" } ?: "") +
                "\nTell the user: open Settings → Reverse engineering → REA, switch it on and tap Install (one time). After that you can run it yourself."
            !s.reaEnabled -> "REA is installed (${readyValue(snap.reaReady, "rea")}) but switched off. " +
                "Ask the user to switch it on in Settings → Reverse engineering → REA."
            else -> buildString {
                append("REA is ready (${readyValue(snap.reaReady, "rea")}).")
                append("\nVersions and engines:\n")
                snap.reaReady.forEach { append("- ").append(it).append('\n') }
                append("\nLast doctor report (truncated):\n")
                val doc = snap.reaDoctor.ifBlank { "(no doctor report yet)" }
                append(doc.take(1800))
                if (doc.length > 1800) append("\n…")
            }
        }
    }

    fun craftStatusText(): String {
        refresh()
        val s = settings.state.value
        val snap = _snapshot.value
        val p = snap.craftProgress
        return when {
            p.running -> "Craft Anything setup is running: ${progressSummary(p)}. Wait for it to finish before running Craft Anything."
            snap.craftReady.isEmpty() -> "Craft Anything is not set up." +
                (p.failure?.let { " Last setup problem: $it" } ?: "") +
                "\nTell the user: open Settings → Reverse engineering, switch on Craft Anything and tap Install (one time)."
            !s.craftEnabled -> "Craft Anything is installed (${readyValue(snap.craftReady, "craft-anything")}) but switched off. " +
                "Ask the user to switch it on in Settings → Reverse engineering."
            else -> buildString {
                append("Craft Anything is ready (${readyValue(snap.craftReady, "craft-anything")}).")
                append("\nVersions and engines:\n")
                snap.craftReady.forEach { append("- ").append(it).append('\n') }
                append("\nLast doctor report (truncated):\n")
                val doc = snap.craftDoctor.ifBlank { "(no doctor report yet)" }
                append(doc.take(1800))
                if (doc.length > 1800) append("\n…")
            }
        }
    }

    /** Prompt sections describing REA/Craft availability and ownership rules. */
    fun promptNote(s: AppSettings): String = buildString {
        // Use the cached snapshot: refreshing here would read every readiness/doctor/progress file on the turn's hot path.
        val snap = _snapshot.value
        val reaReady = snap.reaReady.isNotEmpty()
        append("\n# Reverse engineering (REA)\n")
        when {
            reaReady && s.reaEnabled ->
                append("REA is installed and ready on this phone. Run it only through `rea_exec` (status/doctor: `rea_info`), never through run_command. " +
                    "Call `rea_info` once to confirm engines, and load the reverse-engineering skill before the first `rea_exec` call for the workflow. " +
                    "It inspects APKs, native binaries, JavaScript/Electron apps, .NET assemblies, firmware, websites and network captures offline and returns evidence with limitations. " +
                    "Analyze only software the user owns or is authorized to examine; never download an app or APK from the internet to inspect it.\n")
            reaReady ->
                append("REA is installed but switched off. If the user asks for reverse engineering, ask them to turn it on in Settings → Reverse engineering.\n")
            snap.reaProgress.running ->
                append("REA is being set up right now. Wait for setup to finish; do not call rea_exec yet.\n")
            else ->
                append("REA is not set up. If the user asks to reverse engineer, decompile or inspect an app, APK or binary, ask them to open Settings → Reverse engineering, switch on REA and tap Install (one time). Until then rea_exec will refuse to run. " +
                    "Never analyze software the user does not own or may not examine, and never fetch an APK from the internet to reverse engineer it.\n")
        }
        val craftReady = snap.craftReady.isNotEmpty()
        append("\n# Craft Anything\n")
        when {
            craftReady && s.craftEnabled ->
                append("Craft Anything is installed and ready. Use `craft_exec` (status: `craft_info`) to study how websites, apps, games, binaries, Android/APK, Electron/JavaScript and firmware work, and to check your own rebuild against the original. " +
                    "Call `craft_info` once and load the craft-anything skill before the first `craft_exec` call. Clean-room mode is the default; add `--deep` only when the user says they own or may examine the software. " +
                    "Build your own project with the normal edit tools; never run `rebuild`, `setup`, `mcp` or `*_change` through craft_exec. Treat Craft Anything as early alpha: only owned or authorized software, and never bypass DRM, logins or anti-cheat.\n")
            craftReady ->
                append("Craft Anything is installed but switched off. If the user asks for it, ask them to turn it on in Settings → Reverse engineering.\n")
            snap.craftProgress.running ->
                append("Craft Anything is being set up right now. Wait for setup to finish; do not call craft_exec yet.\n")
            else ->
                append("Craft Anything is not set up. If the user asks for it, ask them to open Settings → Reverse engineering, switch on Craft Anything and tap Install (one time). " +
                    "You can still do website/app study work when REA is ready.\n")
        }
    }

    companion object {
        fun readyValue(lines: List<String>, key: String): String =
            lines.firstOrNull { it.startsWith("$key:") }?.removePrefix("$key:")?.trim().orEmpty()

        fun progressSummary(p: SetupProgress): String = when {
            p.total > 0 -> "step ${p.step}/${p.total}" + (if (p.label.isNotBlank()) " — ${p.label}" else "")
            p.label.isNotBlank() -> p.label
            else -> "starting"
        }
    }
}
