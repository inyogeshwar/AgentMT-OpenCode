package com.inyogeshwar.agentmt.core.linux

import android.content.Context
import android.os.Build
import com.inyogeshwar.agentmt.BuildConfig
import com.inyogeshwar.agentmt.agent.llm.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.zip.ZipInputStream

/**
 * "AgentMT Linux": Termux's own aarch64 packages running natively (no proot), relocated to this app's prefix
 * (D-048/D-049). The bootstrap zip is downloaded at runtime from Termux's GitHub releases, never bundled.
 * Needs targetSdk 28 (full flavor) so binaries in app storage may be executed.
 */
object NativeEnv {
    sealed interface State {
        data object Unsupported : State
        data object NotInstalled : State
        data class Installing(val step: String, val progress: Float?, val detail: String = "") : State
        data class Ready(val bootstrap: String) : State
        data class Failed(val message: String) : State
    }

    /** Verified 2026-12-08 with curl (33,106,174 bytes). Used when the GitHub API can't be reached. */
    const val PINNED_TAG = "bootstrap-2026.12.06-r1+apt.android-7"
    const val PINNED_URL = "https://github.com/termux/termux-packages/releases/download/bootstrap-2026.12.06-r1%2Bapt.android-7/bootstrap-aarch64.zip"
    const val PINNED_SHA256 = "ec8a753279a52b2499a60eaf9845aba34c1e079726ebd5eab0ce6287312b94ba"
    private const val RELEASES_API = "https://api.github.com/repos/termux/termux-packages/releases?per_page=40"

    private var app: Context? = null
    private val _state = MutableStateFlow<State>(State.NotInstalled)
    val state: StateFlow<State> = _state

    fun init(context: Context) { app = context.applicationContext; refresh() }

    /** /data/data/in.agentmt/files: the path every relocated binary has compiled in. */
    val dataFiles: File get() = File("/data/data/${BuildConfig.APPLICATION_ID}/files")
    val prefix: File get() = File(dataFiles, "usr")
    val home: File get() = File(dataFiles, "home")
    private val staging: File get() = File(dataFiles, "usr-staging")
    private val readyFile: File get() = File(prefix, "var/lib/agentmt/native-ready")

    /** Full flavor, arm64, targetSdk <= 28 and the app's files dir really is /data/data/<id>/files (not a secondary user). */
    val supported: Boolean get() = BuildConfig.NATIVE_LINUX && runCatching {
        val c = app ?: return@runCatching false
        Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a" && c.applicationInfo.targetSdkVersion <= 28 &&
            c.filesDir.canonicalPath == dataFiles.canonicalPath
    }.getOrDefault(false)

    val installed: Boolean get() = runCatching { readyFile.exists() && File(prefix, "bin/bash").exists() }.getOrDefault(false)
    val ready: Boolean get() = state.value is State.Ready

    fun refresh() {
        _state.value = when {
            !supported -> State.Unsupported
            installed -> {
                Thread { runCatching { ensureAndroidBridge() } }.start()
                State.Ready(runCatching { readyFile.readText().trim() }.getOrDefault(""))
            }
            else -> State.NotInstalled
        }
    }

    /** Installs agentmt-open/install/share/clipboard/notify/toast directly into native $PREFIX/bin. */
    fun ensureAndroidBridge() {
        val bin = File(prefix, "bin")
        if (!bin.isDirectory) return
        val stamp = File(prefix, "var/lib/agentmt/bridge-ver")
        val targetVersion = "${AndroidBridge.VERSION}:${AndroidBridge.dir.path}"
        if (stamp.isFile && runCatching { stamp.readText() }.getOrNull() == targetVersion && File(bin, "agentmt-install").exists()) return
        AndroidBridge.dir.mkdirs()
        AndroidBridge.scripts(AndroidBridge.dir.path).forEach { (name, body) ->
            File(bin, name).apply { writeText(body); chmod(this, "700".toInt(8)) }
        }
        stamp.parentFile?.mkdirs()
        runCatching { stamp.writeText(targetVersion) }
    }

    /** Environment for every native process (pure, unit-tested). */
    fun buildEnv(prefix: String, home: String, android: Map<String, String> = emptyMap(), cwd: String? = null): Map<String, String> {
        val env = LinkedHashMap<String, String>()
        // Android's runtime variables let `am`, `pm` and app_process based tools work.
        listOf("ANDROID_ROOT", "ANDROID_DATA", "ANDROID_ART_ROOT", "ANDROID_I18N_ROOT", "ANDROID_TZDATA_ROOT", "ANDROID_RUNTIME_ROOT",
            "BOOTCLASSPATH", "DEX2OATBOOTCLASSPATH", "SYSTEMSERVERCLASSPATH", "EXTERNAL_STORAGE", "ANDROID_STORAGE", "ANDROID_ASSETS")
            .forEach { k -> android[k]?.let { env[k] = it } }
        env["PREFIX"] = prefix
        env["TERMUX__PREFIX"] = prefix
        env["HOME"] = home
        env["TMPDIR"] = "$prefix/tmp"
        env["PATH"] = "$prefix/bin"
        env["LD_PRELOAD"] = "$prefix/lib/libtermux-exec.so"
        env["LANG"] = "en_US.UTF-8"
        env["TERM"] = "xterm-256color"
        env["SHELL"] = "$prefix/bin/bash"
        env["COLORTERM"] = "truecolor"
        if (cwd != null) env["PWD"] = cwd
        return env
    }

    fun env(cwd: File? = null): Map<String, String> = buildEnv(prefix.path, home.path, System.getenv(), cwd?.path)

    /** A ProcessBuilder running [command] with bash -lc in [cwd] with a clean native environment. */
    fun process(cwd: File, command: String): ProcessBuilder {
        val dir = cwd.takeIf { it.isDirectory } ?: home.apply { mkdirs() }
        return ProcessBuilder(File(prefix, "bin/bash").path, "-lc", command).directory(dir).also {
            it.environment().clear(); it.environment().putAll(env(dir))
        }
    }

    /** Disk used by the prefix and home, in bytes (symlinks counted as 0). */
    fun sizeOnDisk(): Long {
        var total = 0L
        listOf(prefix, home).filter { it.exists() }.forEach { root ->
            runCatching { Files.walk(root.toPath()).use { s -> s.forEach { p ->
                if (Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) total += runCatching { Files.size(p) }.getOrDefault(0L)
            } } }
        }
        return total
    }

    /** Picks the newest apt bootstrap for aarch64 from Termux's releases; falls back to [PINNED_URL]. */
    fun latestBootstrap(): Pair<String, String> = runCatching {
        Http.client.newCall(Request.Builder().url(RELEASES_API).header("Accept", "application/vnd.github+json")
            .header("User-Agent", "AgentMT").build()).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            pickBootstrap(r.body!!.string()) ?: error("no bootstrap release")
        }
    }.getOrElse { PINNED_TAG to PINNED_URL }

    /** From the GitHub releases JSON, the first "bootstrap-*+apt.android-7" release with bootstrap-aarch64.zip. */
    fun pickBootstrap(json: String): Pair<String, String>? {
        val a = JSONArray(json)
        for (i in 0 until a.length()) {
            val rel = a.getJSONObject(i)
            val tag = rel.optString("tag_name")
            if (!tag.startsWith("bootstrap-") || !tag.endsWith("+apt.android-7") || rel.optBoolean("draft")) continue
            val assets = rel.optJSONArray("assets") ?: continue
            for (j in 0 until assets.length()) {
                val asset = assets.getJSONObject(j)
                if (asset.optString("name") == "bootstrap-aarch64.zip") return tag to asset.optString("browser_download_url")
            }
        }
        return null
    }

    suspend fun install(): Boolean = withContext(Dispatchers.IO) {
        val c = app ?: return@withContext false
        if (!supported) { refresh(); return@withContext false }
        runCatching {
            _state.value = State.Installing("Finding the latest Termux bootstrap", null)
            val (tag, url) = latestBootstrap()
            val zip = File(c.cacheDir, "bootstrap-aarch64.zip")
            download(url, zip, tag)
            if (url == PINNED_URL) {
                val sha = java.security.MessageDigest.getInstance("SHA-256").let { md ->
                    zip.inputStream().use { input -> val b = ByteArray(1 shl 16); while (true) { val n = input.read(b); if (n < 0) break; md.update(b, 0, n) } }
                    md.digest().joinToString("") { "%02x".format(it) }
                }
                if (sha != PINNED_SHA256) { zip.delete(); error("Download was corrupted (checksum mismatch)") }
            }

            _state.value = State.Installing("Extracting", null)
            staging.deleteRecursively(); staging.mkdirs()
            var symlinks = ""
            var count = 0
            ZipInputStream(zip.inputStream().buffered(1 shl 16)).use { zin ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    val name = e.name
                    if (name == "SYMLINKS.txt") { symlinks = zin.readBytes().toString(Charsets.UTF_8); continue }
                    val out = File(staging, name)
                    require(out.canonicalPath.startsWith(staging.canonicalPath)) { "Bad zip entry $name" }
                    if (e.isDirectory) out.mkdirs() else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zin.copyTo(it, 1 shl 16) }
                        if (++count % 100 == 0) _state.value = State.Installing("Extracting", null, "$count files")
                    }
                }
            }
            zip.delete()
            _state.value = State.Installing("Creating links", null)
            Relocator.createSymlinks(staging, Relocator.parseSymlinks(symlinks))

            _state.value = State.Installing("Relocating to ${BuildConfig.APPLICATION_ID}", 0f)
            Relocator.relocateTree(staging) { done, total -> _state.value = State.Installing("Relocating to ${BuildConfig.APPLICATION_ID}", done.toFloat() / total, "$done / $total files") }
            setPermissions(staging)
            writeAgentMtFiles(staging, prefix.path)

            _state.value = State.Installing("Finishing", null)
            val old = File(dataFiles, "usr-old")
            old.deleteRecursively()
            if (prefix.exists() && !prefix.renameTo(old)) error("Could not move the old installation away")
            if (!staging.renameTo(prefix)) error("Could not move the new installation into place")
            old.deleteRecursively()
            home.mkdirs(); File(prefix, "tmp").mkdirs()

            _state.value = State.Installing("Configuring packages (second stage)", null)
            val second = File(prefix, "etc/termux/termux-bootstrap/second-stage/termux-bootstrap-second-stage.sh")
            val log = if (second.exists()) runCatching {
                val p = ProcessBuilder(File(prefix, "bin/bash").path, second.path).directory(home).redirectErrorStream(true)
                    .also { it.environment().clear(); it.environment().putAll(env(home)) }.start()
                val text = p.inputStream.bufferedReader().readText(); p.waitFor(); "exit ${p.exitValue()}: " + text.takeLast(400)
            }.getOrElse { "could not run: ${it.message}" } else "none"
            File(c.filesDir, "native-second-stage.log").writeText(log)

            readyFile.parentFile?.mkdirs(); readyFile.writeText(tag)
            ensureAndroidBridge()
            refresh()
            true
        }.getOrElse {
            staging.deleteRecursively()
            _state.value = State.Failed(it.message ?: it.javaClass.simpleName)
            false
        }
    }

    private fun download(url: String, out: File, tag: String) {
        Http.client.newCall(Request.Builder().url(url).header("User-Agent", "AgentMT").build()).execute().use { r ->
            if (!r.isSuccessful) error("Download failed (HTTP ${r.code})")
            val body = r.body ?: error("Empty download")
            val total = body.contentLength().takeIf { it > 0 }
            val started = System.currentTimeMillis()
            body.byteStream().use { input -> out.outputStream().use { o ->
                val buf = ByteArray(1 shl 16); var done = 0L; var last = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    o.write(buf, 0, n); done += n
                    val now = System.currentTimeMillis()
                    if (now - last > 250) {
                        last = now
                        val secs = ((now - started) / 1000.0).coerceAtLeast(0.1)
                        _state.value = State.Installing("Downloading ${tag.removePrefix("bootstrap-").substringBefore('+')}",
                            total?.let { done.toFloat() / it }, "%.1f MB · %.1f MB/s".format(done / 1_048_576.0, done / 1_048_576.0 / secs))
                    }
                }
            } }
        }
    }

    private fun setPermissions(root: File) {
        val base = root.toPath()
        Files.walk(base).use { s -> s.forEach { p ->
            if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) return@forEach
            val rel = base.relativize(p).toString().replace('\\', '/')
            if (Relocator.isExecutable(rel)) chmod(p.toFile(), "700".toInt(8))
        } }
    }

    private fun chmod(f: File, mode: Int) {
        runCatching { android.system.Os.chmod(f.path, mode) }.onFailure { f.setExecutable(true, true); f.setReadable(true, true) }
    }

    /** apt hook, its config and a small profile snippet. [finalPrefix] is the path the files will live at. */
    fun writeAgentMtFiles(root: File, finalPrefix: String) {
        File(root, "etc/apt/apt.conf.d").mkdirs()
        File(root, "etc/apt/apt.conf.d/${RelocateDebsScript.APT_CONF}").writeText(RelocateDebsScript.aptConf(finalPrefix))
        File(root, "libexec").mkdirs()
        File(root, "libexec/${RelocateDebsScript.NAME}").apply { writeText(RelocateDebsScript.script(finalPrefix)); chmod(this, "700".toInt(8)) }
        File(root, "etc/profile.d").mkdirs()
        File(root, "etc/profile.d/zz-agentmt.sh").writeText("# AgentMT\nexport PS1='\\[\\e[1;32m\\]agentmt\\[\\e[0m\\]:\\[\\e[1;34m\\]\\w\\[\\e[0m\\]\\$ '\n")
        File(root, "tmp").mkdirs()
    }

    fun remove() {
        prefix.deleteRecursively(); staging.deleteRecursively(); File(dataFiles, "usr-old").deleteRecursively()
        refresh()
    }

    /** Script for a "pkg install" job. */
    fun pkgInstallScript(pkgs: String): String {
        val clean = pkgs.split(Regex("\\s+")).filter { it.matches(Regex("[A-Za-z0-9][A-Za-z0-9.+_:-]*")) }.joinToString(" ")
        return "set -e\nexport DEBIAN_FRONTEND=noninteractive\napt-get update\napt-get install -y -o Dpkg::Options::=--force-confnew $clean\n"
    }
}
