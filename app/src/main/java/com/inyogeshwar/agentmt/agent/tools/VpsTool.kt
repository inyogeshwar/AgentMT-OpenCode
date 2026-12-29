package com.inyogeshwar.agentmt.agent.tools

import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.data.prefs.AppSettings
import com.inyogeshwar.agentmt.data.secure.SecretVault
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

data class VpsHostConfig(
    val id: String,
    val name: String,
    val group: String,
    val host: String,
    val port: Int,
    val user: String,
    val keyAuth: Boolean,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("group", group)
        .put("host", host)
        .put("port", port)
        .put("user", user)
        .put("keyAuth", keyAuth)

    companion object {
        fun fromJson(o: JSONObject): VpsHostConfig? {
            val host = o.optString("host").trim()
            if (host.isBlank()) return null
            val id = o.optString("id").trim().ifBlank { host }
            return VpsHostConfig(
                id = id,
                name = o.optString("name").trim().ifBlank { host },
                group = o.optString("group").trim().ifBlank { "General" },
                host = host,
                port = o.optInt("port", 22).coerceIn(1, 65535),
                user = o.optString("user").trim().ifBlank { "root" },
                keyAuth = o.optBoolean("keyAuth", true),
            )
        }
    }
}

data class ParsedSsh(val host: String, val user: String? = null, val port: Int? = null)

/** Pulls host, user and port out of a pasted `ssh …` command or `user@host[:port]` string. */
object SshLink {
    private val PUBLIC_KEY_PREFIXES = listOf("ssh-ed25519", "ssh-rsa", "ssh-dss", "ecdsa-sha2-", "sk-ssh-", "sk-ecdsa-")

    fun looksLikePublicKey(raw: String): Boolean {
        val t = raw.trim().lowercase()
        return PUBLIC_KEY_PREFIXES.any { t.startsWith(it) } || t.contains("ssh-ed25519 ") || t.contains("ssh-rsa ")
    }

    fun parse(raw: String): ParsedSsh? {
        val t = raw.trim().trim('"', '\'', '`').trim()
        if (t.isEmpty() || looksLikePublicKey(t)) return null
        val tokens = t.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        var user: String? = null
        var port: Int? = null
        var target: String? = null
        val sshIdx = tokens.indexOfFirst { it.equals("ssh", ignoreCase = true) }
        if (sshIdx >= 0) {
            var i = sshIdx + 1
            while (i < tokens.size) {
                val tok = tokens[i]
                when {
                    (tok == "-p" || tok == "--port") && i + 1 < tokens.size -> { port = tokens[i + 1].toIntOrNull(); i += 2; continue }
                    tok.startsWith("-p") && tok.length > 2 && tok.drop(2).all { it.isDigit() } -> { port = tok.drop(2).toIntOrNull() }
                    (tok == "-l" || tok == "--user") && i + 1 < tokens.size -> { user = tokens[i + 1]; i += 2; continue }
                    tok in SSH_OPTS_WITH_ARG -> { i += 2; continue }
                    tok.startsWith("-") -> {}
                    target == null -> target = tok
                }
                i++
            }
        } else {
            target = tokens.firstOrNull { !it.startsWith("-") } ?: return null
        }
        var rest = target ?: return null
        rest = rest.removePrefix("ssh://").substringBefore('/')
        val at = rest.lastIndexOf('@')
        if (at > 0) {
            if (user.isNullOrBlank()) user = rest.substring(0, at)
            rest = rest.substring(at + 1)
        }
        if (rest.startsWith("[")) {
            val close = rest.indexOf(']')
            if (close > 0) {
                val tail = rest.substring(close + 1)
                if (tail.startsWith(":")) tail.drop(1).toIntOrNull()?.let { port = it }
                rest = rest.substring(1, close)
            }
        } else if (rest.count { it == ':' } == 1) {
            val h = rest.substringBefore(':'); val p = rest.substringAfter(':')
            if (p.isNotEmpty() && p.all { it.isDigit() }) { port = p.toIntOrNull(); rest = h }
        }
        val host = rest.trim().trimEnd('.', ':')
        if (host.isEmpty() || host.any { it.isWhitespace() }) return null
        if (!host.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' || it == ':' }) return null
        if (host.startsWith("-")) return null
        return ParsedSsh(host, user?.trim()?.takeIf { it.isNotBlank() }, port?.takeIf { it in 1..65535 })
    }

    private val SSH_OPTS_WITH_ARG = setOf("-i", "-o", "-J", "-F", "-L", "-R", "-D", "-c", "-m", "-b", "-E", "-e", "-I", "-O", "-Q", "-S", "-W", "-w")
}

object VpsHosts {
    fun all(s: AppSettings, vault: SecretVault): List<VpsHostConfig> {
        val out = ArrayList<VpsHostConfig>()
        runCatching {
            val arr = JSONArray(s.vpsHosts)
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { VpsHostConfig.fromJson(it) }?.let { out += it }
            }
        }
        if (out.isEmpty() && s.vpsHost.trim().isNotBlank()) {
            val secret = vault.get("vps")?.trim().orEmpty()
            if (secret.isNotBlank()) {
                out += VpsHostConfig(
                    id = "legacy",
                    name = s.vpsHost.trim(),
                    group = "General",
                    host = s.vpsHost.trim(),
                    port = s.vpsPort.coerceIn(1, 65535),
                    user = s.vpsUser.trim().ifBlank { "root" },
                    keyAuth = s.vpsKeyAuth,
                )
            }
        }
        return out
    }

    fun resolve(s: AppSettings, vault: SecretVault, query: String?): VpsHostConfig? {
        val list = all(s, vault)
        if (list.isEmpty()) return null
        if (query.isNullOrBlank()) {
            return list.firstOrNull { it.id == s.vpsDefaultId } ?: list.first()
        }
        val q = query.trim()
        return list.firstOrNull {
            it.id.equals(q, true) || it.name.equals(q, true) || it.host.equals(q, true)
        } ?: list.firstOrNull { it.id == s.vpsDefaultId } ?: list.first()
    }

    fun secretFor(cfg: VpsHostConfig, vault: SecretVault): String {
        if (cfg.id == "legacy") return vault.get("vps")?.trim().orEmpty()
        return vault.get("vps:${cfg.id}")?.trim()?.takeIf { it.isNotBlank() }
            ?: vault.get("vps")?.trim().orEmpty()
    }

    fun openSession(cfg: VpsHostConfig, secret: String): Session {
        val jsch = JSch()
        if (cfg.keyAuth) jsch.addIdentity(cfg.id, secret.toByteArray(), null, null)
        return jsch.getSession(cfg.user, cfg.host, cfg.port).apply {
            setConfig("StrictHostKeyChecking", "no")
            if (!cfg.keyAuth) setPassword(secret)
            connect(20_000)
        }
    }

    fun execBlocking(cfg: VpsHostConfig, secret: String, command: String, timeoutSeconds: Long = 60L): Triple<Int, String, String> {
        val session = openSession(cfg, secret)
        return try {
            val ch = session.openChannel("exec") as ChannelExec
            ch.setCommand(command)
            val out = ByteArrayOutputStream()
            val err = ByteArrayOutputStream()
            ch.setOutputStream(out)
            ch.setErrStream(err)
            ch.connect()
            val limit = timeoutSeconds.coerceIn(1L, 600L)
            val deadline = System.currentTimeMillis() + limit * 1000L
            while (!ch.isClosed && System.currentTimeMillis() < deadline) Thread.sleep(80)
            val closed = ch.isClosed
            val code = if (closed) ch.exitStatus else -1
            if (!closed) ch.disconnect()
            val rawOut = out.toString("UTF-8")
            val outText = if (closed) rawOut else (if (rawOut.isBlank()) "" else rawOut.trimEnd() + "\n") + "[timed out after ${limit}s]"
            Triple(code, outText, err.toString("UTF-8"))
        } finally {
            session.disconnect()
        }
    }
}

/** Control the user's VPS hosts over SSH/SFTP with credentials stored only in the local vault. */
class VpsTool(private val c: AppContainer) : Tool {
    override val name = "vps"
    override val kind = ToolKind.Execute
    override val description = "Run commands, test connectivity, or transfer files on saved VPS servers over SSH/SFTP. " +
        "Configure hosts in Settings → Remote servers (SSH). Actions: list_hosts, test, exec, upload, download."
    override val schema = schema(
        p("action", "string", "list_hosts | test | exec | upload | download"),
        p("host", "string", "Saved VPS name, ID or hostname (optional; defaults to primary VPS)"),
        p("command", "string", "Command for exec"),
        p("local_path", "string", "Project-relative file for upload/download"),
        p("remote_path", "string", "Absolute path on the VPS"),
        p("timeout_seconds", "integer", "Default 60"),
        required = listOf("action"))
    override fun target(args: JSONObject) = when (args.optString("action")) {
        "upload" -> args.optString("local_path")
        "download" -> args.optString("remote_path")
        "list_hosts", "test" -> args.optString("host").ifBlank { "default" }
        else -> args.optString("command")
    }
    override fun summary(args: JSONObject) = "VPS ${args.optString("action")}: ${target(args).take(60)}"

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
        val st = c.settings.state.value
        val action = args.optString("action", "exec")
        if (action == "list_hosts") {
            val all = VpsHosts.all(st, c.vault)
            if (all.isEmpty()) return@withContext ToolResult("No VPS hosts configured. Add one in Settings → Remote servers (SSH).")
            val text = "Configured VPS hosts (${all.size}):\n" + all.joinToString("\n") { h ->
                val mark = if (h.id == st.vpsDefaultId || (st.vpsDefaultId.isBlank() && h == all.first())) "* " else "  "
                "${mark}[${h.id}] ${h.name} (${h.group}) — ${h.user}@${h.host}:${h.port} (${if (h.keyAuth) "key" else "password"})"
            }
            return@withContext ToolResult(text)
        }

        val cfg = VpsHosts.resolve(st, c.vault, args.optString("host").takeIf { it.isNotBlank() })
            ?: return@withContext ToolResult("No VPS configured. Add one in Settings → Remote servers (SSH).", true)
        val secret = VpsHosts.secretFor(cfg, c.vault)
        if (secret.isBlank()) {
            return@withContext ToolResult("No SSH key/password saved for '${cfg.name}'. Edit it in Settings → Remote servers (SSH).", true)
        }

        try {
            when (action) {
                "test" -> {
                    val (code, out, err) = VpsHosts.execBlocking(cfg, secret, "uname -a && uptime", 15L)
                    ToolResult("Connected to ${cfg.name} (${cfg.user}@${cfg.host}:${cfg.port}, exit $code):\n${out.trim()}" +
                        if (err.isNotBlank()) "\n${err.trim()}" else "")
                }
                "upload" -> {
                    val s = VpsHosts.openSession(cfg, secret)
                    try {
                        val f = ctx.ws.resolve(args.optString("local_path"))
                        if (!f.isFile) return@withContext ToolResult("File not found: ${args.optString("local_path")}", true)
                        val ch = s.openChannel("sftp") as ChannelSftp
                        ch.connect()
                        val remote = args.optString("remote_path")
                        remote.substringBeforeLast('/').takeIf { it.isNotBlank() }?.let { runCatching { ch.mkdir(it) } }
                        ch.put(f.inputStream(), remote)
                        ch.disconnect()
                        ToolResult("Uploaded ${ctx.ws.rel(f)} → ${cfg.name}:$remote")
                    } finally {
                        s.disconnect()
                    }
                }
                "download" -> {
                    val s = VpsHosts.openSession(cfg, secret)
                    try {
                        val f = ctx.ws.resolve(args.optString("local_path"))
                        f.parentFile?.mkdirs()
                        val ch = s.openChannel("sftp") as ChannelSftp
                        ch.connect()
                        ch.get(args.optString("remote_path"), f.outputStream())
                        ch.disconnect()
                        ToolResult("Downloaded ${cfg.name}:${args.optString("remote_path")} → ${ctx.ws.rel(f)} (${f.length() / 1024} KB)")
                    } finally {
                        s.disconnect()
                    }
                }
                else -> {
                    val cmd = args.optString("command").trim()
                    if (cmd.isBlank()) return@withContext ToolResult("command is required", true)
                    val (code, out, err) = VpsHosts.execBlocking(cfg, secret, cmd, args.optLong("timeout_seconds", 60))
                    val result = out.take(18_000) +
                        (if (err.isNotBlank()) "\n[stderr]\n" + err.take(6000) else "") +
                        "\n[exit $code]"
                    ToolResult(result, isError = code != 0)
                }
            }
        } catch (e: Exception) {
            ToolResult("VPS $action failed (${cfg.name}): ${e.message ?: e.javaClass.simpleName}", true)
        }
    }
}
