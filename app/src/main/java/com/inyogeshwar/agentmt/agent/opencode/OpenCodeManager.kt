package com.inyogeshwar.agentmt.agent.opencode

import android.content.Context
import com.inyogeshwar.agentmt.agent.ApprovalAnswer
import com.inyogeshwar.agentmt.agent.LiveTurn
import com.inyogeshwar.agentmt.agent.OpenCodeTurnHandler
import com.inyogeshwar.agentmt.agent.PendingApproval
import com.inyogeshwar.agentmt.agent.skills.SkillStore
import com.inyogeshwar.agentmt.agent.tools.ToolKind
import com.inyogeshwar.agentmt.core.linux.Distro
import com.inyogeshwar.agentmt.core.linux.LinuxEnv
import com.inyogeshwar.agentmt.core.linux.LinuxJobs
import com.inyogeshwar.agentmt.core.linux.NativeEnv
import com.inyogeshwar.agentmt.data.db.AgentDb
import com.inyogeshwar.agentmt.data.db.MessageEntity
import com.inyogeshwar.agentmt.data.prefs.ApprovalMode
import com.inyogeshwar.agentmt.data.prefs.SettingsStore
import com.inyogeshwar.agentmt.data.secure.SecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed interface OpenCodeStatus {
    data object NotInstalled : OpenCodeStatus
    data class Installing(val detail: String) : OpenCodeStatus
    data object Stopped : OpenCodeStatus
    data object Starting : OpenCodeStatus
    data class Running(val port: Int, val version: String = "") : OpenCodeStatus
    data class Error(val message: String) : OpenCodeStatus
}

/**
 * Installs and runs OpenCode CLI (`opencode serve`) inside Ubuntu Linux (or Native Linux fallback),
 * syncs AgentMT providers/keys/skills/MCP to `opencode.json` + `auth.json`, and bridges turns over HTTP/SSE.
 */
class OpenCodeManager(
    private val context: Context,
    private val db: AgentDb,
    private val vault: SecretStore,
    private val settings: SettingsStore,
    private val skills: SkillStore,
    private val jobs: LinuxJobs,
) : OpenCodeTurnHandler {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OpenCodeClient()
    private val password = UUID.randomUUID().toString().replace("-", "").take(24)
    private val authHeader = client.basicAuth(password)

    private val _status = MutableStateFlow<OpenCodeStatus>(OpenCodeStatus.Stopped)
    val status: StateFlow<OpenCodeStatus> = _status.asStateFlow()

    private val _logs = MutableStateFlow("")
    val logs: StateFlow<String> = _logs.asStateFlow()

    private val _liveModels = MutableStateFlow<List<OpenCodeProviderModel>>(emptyList())
    val liveModels: StateFlow<List<OpenCodeProviderModel>> = _liveModels.asStateFlow()

    @Volatile private var process: Process? = null
    @Volatile private var serverIsV2: Boolean = true
    private val sessionMap = ConcurrentHashMap<String, String>() // AgentMT sessionId -> OpenCode sessionId

    private fun baseUrl(): String = "http://127.0.0.1:${settings.state.value.openCodePort}"

    private fun useUbuntu(): Boolean = LinuxEnv.ready || !NativeEnv.ready

    private fun linuxHomeDir(): File = if (LinuxEnv.ready) LinuxEnv.hostPath("/root") else NativeEnv.home

    private fun appendLog(line: String) {
        val next = (_logs.value + "\n" + line).trim().takeLast(12_000)
        _logs.value = next
    }

    fun isInstalled(): Boolean {
        val home = linuxHomeDir()
        val candidates = if (LinuxEnv.ready) {
            listOf(
                File(home, ".opencode/bin/opencode"),
                LinuxEnv.hostPath("/usr/local/bin/opencode"),
                LinuxEnv.hostPath("/usr/bin/opencode"),
                LinuxEnv.hostPath("/usr/local/lib/node_modules/opencode-ai/bin/opencode"),
                LinuxEnv.hostPath("/usr/lib/node_modules/opencode-ai/bin/opencode"),
            )
        } else {
            listOf(
                File(home, ".opencode/bin/opencode"),
                File(NativeEnv.prefix, "bin/opencode"),
            )
        }
        return candidates.any { it.exists() }
    }

    fun refreshStatus() {
        scope.launch {
            val h = client.health(baseUrl(), authHeader)
            if (h.healthy) {
                serverIsV2 = h.isV2
                _status.value = OpenCodeStatus.Running(settings.state.value.openCodePort, h.version)
                scope.launch {
                    _liveModels.value = client.listModels(baseUrl(), authHeader, isV2 = h.isV2)
                }
                return@launch
            }
            _status.value = if (isInstalled()) OpenCodeStatus.Stopped else OpenCodeStatus.NotInstalled
        }
    }

    fun installOrUpdate(enableAfter: Boolean = true) {
        scope.launch {
            if (!LinuxEnv.ready && !NativeEnv.ready) {
                _status.value = OpenCodeStatus.Installing("Installing Ubuntu Linux first…")
                LinuxEnv.install(Distro.Ubuntu)
                if (!LinuxEnv.ready) {
                    _status.value = OpenCodeStatus.Error("Ubuntu Linux setup failed. Install Ubuntu in Linux terminal & tools first.")
                    return@launch
                }
            }
            _status.value = OpenCodeStatus.Installing("Installing OpenCode CLI…")
            val script = """
                set -e
                export DEBIAN_FRONTEND=noninteractive
                if command -v apt-get >/dev/null 2>&1; then
                  apt-get update && apt-get install -y curl ca-certificates git nodejs npm || true
                fi
                echo "Trying official OpenCode installer..."
                if curl -fsSL https://opencode.ai/v2/install | bash; then
                  echo "Installed via opencode.ai/v2/install"
                elif curl -fsSL https://opencode.ai/install | bash; then
                  echo "Installed via opencode.ai/install"
                else
                  echo "Falling back to npm install..."
                  npm install -g opencode-ai@latest || npm install -g @opencode/cli@latest
                fi
                export PATH="${'$'}HOME/.opencode/bin:/usr/local/bin:${'$'}PATH"
                which opencode && opencode --version || true
            """.trimIndent()
            jobs.run("Install OpenCode CLI", script) { code ->
                if (code == 0 && isInstalled()) {
                    if (enableAfter) {
                        settings.update { it.copy(agentEngineMode = "opencode") }
                    }
                    _status.value = OpenCodeStatus.Stopped
                    startServer()
                } else {
                    _status.value = OpenCodeStatus.Error("OpenCode CLI install failed (exit $code). Check job log in Linux terminal & tools.")
                }
            }
        }
    }

    /** Writes AgentMT's providers, API keys, MCP servers and enabled skills into OpenCode's config/auth files. */
    suspend fun syncConfig() = withContext(Dispatchers.IO) {
        val home = linuxHomeDir().apply { mkdirs() }
        val cfgDir = File(home, ".config/opencode").apply { mkdirs() }
        val dataDir = File(home, ".local/share/opencode").apply { mkdirs() }

        val authRoot = JSONObject()
        val providersObj = JSONObject()
        val providers = db.providers().list().filter { it.enabled }
        val keysToConnect = ArrayList<Pair<String, String>>()

        for (p in providers) {
            val rawKey = vault.get(p.id)?.trim().orEmpty()
            val mappedId = when (p.id.lowercase()) {
                "gemini" -> "google"
                else -> p.id
            }
            if (rawKey.isNotBlank()) {
                authRoot.put(mappedId, JSONObject().put("type", "api").put("key", rawKey))
                keysToConnect += mappedId to rawKey
            }
            val modelsJson = JSONObject()
            p.models.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { m ->
                modelsJson.put(m, JSONObject().put("name", m).put("modelID", m))
            }
            val settingsObj = JSONObject().apply {
                if (p.baseUrl.isNotBlank()) put("baseURL", p.baseUrl.trimEnd('/'))
                if (rawKey.isNotBlank()) put("apiKey", rawKey)
            }
            val pkg = when {
                p.kind == "anthropic" -> "@opencode/ai/providers/anthropic"
                p.id == "gemini" || p.id == "google" -> "@opencode/ai/providers/google"
                p.id == "openai" -> "@opencode/ai/providers/openai"
                p.id == "openrouter" -> "@opencode/ai/providers/openrouter"
                p.id == "xai" || p.id == "grok" -> "@opencode/ai/providers/xai"
                else -> "@opencode/ai/providers/openai-compatible"
            }
            if (p.id != "opencode") {
                providersObj.put(
                    mappedId,
                    JSONObject()
                        .put("package", pkg)
                        .put("name", p.name)
                        .put("settings", settingsObj)
                        .apply { if (modelsJson.length() > 0) put("models", modelsJson) }
                )
            }
        }

        val mcpServersObj = JSONObject()
        db.mcp().enabled().forEach { srv ->
            if (srv.url.startsWith("http", ignoreCase = true)) {
                val headers = JSONObject()
                vault.get("mcp:${srv.id}")?.takeIf { it.isNotBlank() }?.let { headers.put("Authorization", "Bearer $it") }
                mcpServersObj.put(
                    srv.name.replace(Regex("[^A-Za-z0-9_-]"), "_"),
                    JSONObject().put("type", "remote").put("url", srv.url)
                        .apply { if (headers.length() > 0) put("headers", headers) }
                )
            }
        }

        val permRules = JSONArray().apply {
            when (settings.state.value.approvalMode) {
                ApprovalMode.AutoAll -> {
                    put(JSONObject().put("action", "*").put("resource", "*").put("effect", "allow"))
                }
                ApprovalMode.AutoEdits -> {
                    put(JSONObject().put("action", "edit").put("resource", "*").put("effect", "allow"))
                    put(JSONObject().put("action", "write").put("resource", "*").put("effect", "allow"))
                    put(JSONObject().put("action", "shell").put("resource", "*").put("effect", "ask"))
                    put(JSONObject().put("action", "bash").put("resource", "*").put("effect", "ask"))
                }
                else -> {
                    put(JSONObject().put("action", "*").put("resource", "*").put("effect", "ask"))
                }
            }
        }

        val opencodeJson = JSONObject().apply {
            put("\$schema", "https://opencode.ai/config.json")
            if (providersObj.length() > 0) put("providers", providersObj)
            if (mcpServersObj.length() > 0) put("mcp", JSONObject().put("servers", mcpServersObj))
            put("permissions", permRules)
        }

        File(cfgDir, "opencode.json").writeText(opencodeJson.toString(2))
        File(dataDir, "auth.json").writeText(authRoot.toString(2))

        // If v2 server is already running, push credentials to runtime integration store too
        if (process?.isAlive == true && serverIsV2 && keysToConnect.isNotEmpty()) {
            val base = baseUrl()
            for ((pid, key) in keysToConnect) {
                client.connectIntegrationKey(base, authHeader, pid, key)
            }
        }

        // Sync enabled AgentMT skills into ~/.config/opencode/skills/
        val skillsRoot = File(cfgDir, "skills").apply { mkdirs() }
        val disabled = settings.state.value.disabledSkills
        skills.all().filter { it.name !in disabled }.forEach { sk ->
            runCatching {
                val slug = sk.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val d = File(skillsRoot, slug).apply { mkdirs() }
                File(d, "SKILL.md").writeText(skills.content(sk))
            }
        }
    }

    suspend fun ensureRunning(): Boolean {
        val h = client.health(baseUrl(), authHeader)
        if (h.healthy) {
            serverIsV2 = h.isV2
            return true
        }
        return startServerSync()
    }

    fun startServer() {
        scope.launch { startServerSync() }
    }

    private suspend fun startServerSync(): Boolean = withContext(Dispatchers.IO) {
        if (!isInstalled()) {
            _status.value = OpenCodeStatus.NotInstalled
            return@withContext false
        }
        _status.value = OpenCodeStatus.Starting
        runCatching { syncConfig() }
        stopProcessOnly()

        val port = settings.state.value.openCodePort
        val homeDir = linuxHomeDir()
        val launchCmd = """
            export PATH="${'$'}HOME/.opencode/bin:/usr/local/bin:/usr/bin:/bin:${'$'}PATH"
            export OPENCODE_SERVER_PASSWORD="$password"
            export OPENCODE_PASSWORD="$password"
            pkill -f "opencode serve" >/dev/null 2>&1 || true
            BIN=${'$'}(command -v opencode || echo "${'$'}HOME/.opencode/bin/opencode")
            exec "${'$'}BIN" serve --hostname 127.0.0.1 --port $port
        """.trimIndent()

        val pb = if (useUbuntu()) {
            LinuxEnv.process(homeDir, launchCmd)
        } else {
            NativeEnv.process(homeDir, launchCmd)
        }.redirectErrorStream(true)

        val proc = runCatching { pb.start() }.getOrElse { e ->
            _status.value = OpenCodeStatus.Error("Failed to start OpenCode: ${e.message}")
            return@withContext false
        }
        process = proc
        scope.launch(Dispatchers.IO) {
            runCatching {
                proc.inputStream.bufferedReader().forEachLine { line ->
                    appendLog(line)
                }
            }
        }

        // Wait up to 20s for /global/health
        repeat(40) {
            if (!proc.isAlive) {
                _status.value = OpenCodeStatus.Error("OpenCode server exited early. Check logs.")
                return@withContext false
            }
            val h = client.health(baseUrl(), authHeader)
            if (h.healthy) {
                serverIsV2 = h.isV2
                _status.value = OpenCodeStatus.Running(port, h.version)
                scope.launch {
                    runCatching { syncConfig() }
                    _liveModels.value = client.listModels(baseUrl(), authHeader, isV2 = h.isV2)
                }
                return@withContext true
            }
            delay(500)
        }
        _status.value = OpenCodeStatus.Error("OpenCode server did not become healthy in time.")
        false
    }

    fun stopServer() {
        scope.launch {
            stopProcessOnly()
            _status.value = if (isInstalled()) OpenCodeStatus.Stopped else OpenCodeStatus.NotInstalled
        }
    }

    private fun stopProcessOnly() {
        runCatching { process?.destroyForcibly() }
        process = null
    }

    override fun abort(sessionId: String) {
        val ocId = sessionMap[sessionId] ?: return
        scope.launch { client.abortSession(baseUrl(), authHeader, ocId, isV2 = serverIsV2) }
    }

    override suspend fun runTurn(
        sessionId: String,
        runId: String,
        projectPath: String,
        userText: String,
        providerId: String?,
        modelId: String?,
        plan: Boolean,
        effort: String,
        updateLive: ((LiveTurn) -> LiveTurn) -> Unit,
        requestApproval: suspend (PendingApproval) -> ApprovalAnswer,
        checkStopped: () -> Unit,
    ) {
        checkStopped()
        if (!ensureRunning()) {
            val st = _status.value
            val msg = (st as? OpenCodeStatus.Error)?.message
                ?: "OpenCode CLI is not installed or running. Open Settings → OpenCode CLI agent."
            error(msg)
        }
        syncConfig()
        val base = baseUrl()
        val isV2 = serverIsV2
        val agentMode = if (plan) "plan" else "build"

        // Map AgentMT provider/model ids to OpenCode providerID / modelID
        val ocPid = when {
            modelId?.startsWith("opencode/") == true -> "opencode"
            providerId == "gemini" -> "google"
            else -> providerId
        }
        val ocMid = if (ocPid == "opencode" && modelId?.startsWith("opencode/") == true) {
            modelId.removePrefix("opencode/")
        } else modelId

        val ocSid = sessionMap[sessionId] ?: client.createSession(
            baseUrl = base,
            auth = authHeader,
            directory = projectPath,
            title = "AgentMT Open",
            providerId = ocPid,
            modelId = ocMid,
            agentMode = agentMode,
            isV2 = isV2,
        ).also {
            sessionMap[sessionId] = it
        }

        val textMap = LinkedHashMap<String, String>()
        val reasonMap = LinkedHashMap<String, String>()
        val savedTools = HashSet<String>()
        var lastModel = modelId
        var inTok = 0L; var outTok = 0L; var cachedTok = 0L

        // Listen to SSE events while prompt executes asynchronously
        var done = false
        var turnError: String? = null
        val sseJob = scope.launch {
            client.streamEvents(base, authHeader, projectPath, isV2 = isV2).collect { ev ->
                when (ev) {
                    is OpenCodeEvent.TextDelta -> if (ev.sessionId.isBlank() || ev.sessionId == ocSid) {
                        textMap[ev.partId] = (textMap[ev.partId] ?: "") + ev.delta
                        val combined = textMap.values.joinToString("\n\n")
                        updateLive { it.copy(streamingText = combined, activeTool = null) }
                    }
                    is OpenCodeEvent.TextPart -> if (ev.sessionId.isBlank() || ev.sessionId == ocSid) {
                        textMap[ev.partId] = ev.fullText
                        val combined = textMap.values.joinToString("\n\n")
                        updateLive { it.copy(streamingText = combined, activeTool = null) }
                    }
                    is OpenCodeEvent.ReasoningDelta -> if (ev.sessionId.isBlank() || ev.sessionId == ocSid) {
                        reasonMap[ev.partId] = (reasonMap[ev.partId] ?: "") + ev.delta
                        updateLive { it.copy(reasoning = reasonMap.values.joinToString("\n\n")) }
                    }
                    is OpenCodeEvent.ReasoningPart -> if (ev.sessionId.isBlank() || ev.sessionId == ocSid) {
                        reasonMap[ev.partId] = ev.fullText
                        updateLive { it.copy(reasoning = reasonMap.values.joinToString("\n\n")) }
                    }
                    is OpenCodeEvent.ToolPart -> if (ev.sessionId.isBlank() || ev.sessionId == ocSid) {
                        val mappedName = mapToolName(ev.tool)
                        if (ev.status == "pending" || ev.status == "running") {
                            updateLive { it.copy(activeTool = mappedName) }
                        } else if ((ev.status == "completed" || ev.status == "error") && savedTools.add(ev.callId)) {
                            updateLive { it.copy(activeTool = null) }
                            val st = if (ev.status == "completed") "ok" else "error"
                            db.messages().insert(
                                MessageEntity(
                                    sessionId = sessionId,
                                    role = "tool",
                                    text = ev.output.orEmpty(),
                                    toolCallId = ev.callId,
                                    toolName = mappedName,
                                    toolArgs = ev.inputJson,
                                    status = st,
                                    runId = runId,
                                    createdAt = System.currentTimeMillis(),
                                )
                            )
                        }
                    }
                    is OpenCodeEvent.PermissionAsked -> if (ev.sessionId.isBlank() || ev.sessionId == ocSid) {
                        val kind = when {
                            ev.tool.contains("bash", true) -> ToolKind.Execute
                            ev.tool.contains("edit", true) || ev.tool.contains("write", true) -> ToolKind.Write
                            else -> ToolKind.Read
                        }
                        val ans = requestApproval(
                            PendingApproval(
                                id = ev.permissionId,
                                toolName = mapToolName(ev.tool),
                                kind = kind,
                                summary = ev.title,
                                target = ev.pattern,
                                preview = ev.pattern,
                            )
                        )
                        val reply = when (ans) {
                            ApprovalAnswer.Once -> "once"
                            ApprovalAnswer.Always -> "always"
                            ApprovalAnswer.Deny -> "reject"
                        }
                        runCatching { client.replyPermission(base, authHeader, ocSid, ev.permissionId, reply, projectPath, isV2 = isV2) }
                    }
                    is OpenCodeEvent.UsageUpdate -> if (ev.sessionId.isBlank() || ev.sessionId == ocSid) {
                        inTok = ev.input; outTok = ev.output; cachedTok = ev.cached
                        ev.modelId?.let { lastModel = it }
                    }
                    is OpenCodeEvent.SessionIdle -> if (ev.sessionId == ocSid) {
                        done = true
                    }
                    is OpenCodeEvent.SessionError -> if (ev.sessionId.isBlank() || ev.sessionId == ocSid) {
                        turnError = ev.message
                        done = true
                    }
                }
            }
        }

        try {
            // Brief yield so SSE connection opens before prompt fires
            delay(150)
            client.sendPromptAsync(
                baseUrl = base,
                auth = authHeader,
                ocSessionId = ocSid,
                directory = projectPath,
                text = userText,
                providerId = ocPid,
                modelId = ocMid,
                agentMode = agentMode,
                variant = effort,
                isV2 = isV2,
            )
            while (!done) {
                checkStopped()
                delay(150)
            }
            turnError?.let { error(it) }
            val finalText = textMap.values.joinToString("\n\n").trim()
            if (finalText.isNotEmpty()) {
                db.messages().insert(
                    MessageEntity(
                        sessionId = sessionId,
                        role = "assistant",
                        text = finalText,
                        runId = runId,
                        createdAt = System.currentTimeMillis(),
                        routeNote = "opencode · ${lastModel ?: ocMid ?: "auto"}",
                        inputTokens = inTok,
                        outputTokens = outTok,
                        cachedTokens = cachedTok,
                        model = lastModel ?: ocMid,
                    )
                )
            }
        } finally {
            sseJob.cancel()
        }
    }

    private fun mapToolName(ocTool: String): String = when (ocTool.lowercase()) {
        "read" -> "read_file"
        "write" -> "write_file"
        "edit" -> "edit_file"
        "bash" -> "run_command"
        "list" -> "list_dir"
        "glob" -> "glob"
        "grep" -> "grep"
        "webfetch" -> "web_fetch"
        "websearch" -> "web_search"
        "skill" -> "load_skill"
        "todowrite" -> "update_todos"
        else -> ocTool
    }
}
