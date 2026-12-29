package com.inyogeshwar.agentmt.app

import android.content.Context
import android.os.Environment
import com.inyogeshwar.agentmt.agent.AgentEngine
import com.inyogeshwar.agentmt.agent.plugins.CommandStore
import com.inyogeshwar.agentmt.agent.plugins.PluginManager
import com.inyogeshwar.agentmt.agent.routing.ModelRouter
import com.inyogeshwar.agentmt.agent.skills.GitHubFetcher
import com.inyogeshwar.agentmt.agent.skills.SkillStore
import com.inyogeshwar.agentmt.data.backup.WorkspaceBackup
import com.inyogeshwar.agentmt.data.db.TagEntity
import com.inyogeshwar.agentmt.data.projects.ProjectClone
import com.inyogeshwar.agentmt.data.db.TagLinkEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.inyogeshwar.agentmt.data.db.AppDatabase
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import com.inyogeshwar.agentmt.data.db.SessionEntity
import com.inyogeshwar.agentmt.data.prefs.SettingsStore
import com.inyogeshwar.agentmt.data.secure.SecretVault
import java.io.File
import java.util.UUID

/** Manual dependency container (see DECISIONS.md, D-004). */
class AppContainer(val context: Context) : com.inyogeshwar.agentmt.feature.providers.ProviderHost {
    override val db = AppDatabase.build(context)
    override val vault = SecretVault(context)
    val mcpOAuth = com.inyogeshwar.agentmt.agent.mcp.McpOAuth(context, vault)
    override val settings = SettingsStore(context)
    val skills = SkillStore(context)
    val commands = CommandStore(context)
    val router = ModelRouter(db, vault, settings)
    val engine = AgentEngine(db, vault, settings, skills, router)
    val github = GitHubFetcher { vault.get("github") }
    val plugins = PluginManager(context, db, github)
    val backup = WorkspaceBackup(context, db, vault, settings) { privateProjectsDir }
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Chat session requested by tapping a notification (e.g. scheduled task result or approval). */
    val pendingOpenSession = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val terminals = com.inyogeshwar.agentmt.feature.terminal.TerminalManager(context)
    val linuxJobs = com.inyogeshwar.agentmt.core.linux.LinuxJobs(context)
    val openCode = com.inyogeshwar.agentmt.agent.opencode.OpenCodeManager(context, db, vault, settings, skills, linuxJobs)
    val toolStore = com.inyogeshwar.agentmt.core.linux.ToolStore(context)
    val reverseEng = com.inyogeshwar.agentmt.core.linux.ReverseEng(context, linuxJobs, settings)
    val browserCredentials = com.inyogeshwar.agentmt.feature.browser.BrowserCredentialStore(context, vault)
    val browser = com.inyogeshwar.agentmt.feature.browser.BrowserController(
        context,
        com.inyogeshwar.agentmt.feature.browser.UserScriptStore(context),
        settings,
        browserCredentials,
    )
    val extensions = com.inyogeshwar.agentmt.feature.browser.ExtensionStore(context)
    val extensionRuntime = com.inyogeshwar.agentmt.feature.browser.ExtensionRuntime(context, extensions, browser)
    val pc = com.inyogeshwar.agentmt.core.pc.PcLink(context, vault)
    private val voice by lazy { com.inyogeshwar.agentmt.core.DoneVoice(context) }

    /** pc_* file tools, only while a PC is connected and in use. */
    private val pcToolList: List<com.inyogeshwar.agentmt.agent.tools.Tool> = listOf(com.inyogeshwar.agentmt.agent.tools.PcReadFileTool(),
        com.inyogeshwar.agentmt.agent.tools.PcWriteFileTool(), com.inyogeshwar.agentmt.agent.tools.PcListDirTool())

    init {
        com.inyogeshwar.agentmt.core.linux.LinuxEnv.init(context)
        com.inyogeshwar.agentmt.core.linux.NativeEnv.init(context)
        com.inyogeshwar.agentmt.core.termux.TermuxBridge.init(context)
        com.inyogeshwar.agentmt.core.termux.TermuxBridge.enabled = { com.inyogeshwar.agentmt.BuildConfig.FULL }
        com.inyogeshwar.agentmt.core.pc.PcHub.link = pc
        runCatching { com.inyogeshwar.agentmt.core.linux.AndroidBridge.init(context) }
        com.inyogeshwar.agentmt.agent.tools.BrowserHub.controller = browser
        com.inyogeshwar.agentmt.agent.SystemPrompt.platform = com.inyogeshwar.agentmt.agent.AndroidPromptPlatform
        engine.builtinTools = listOf(
            com.inyogeshwar.agentmt.agent.tools.ListDirTool(), com.inyogeshwar.agentmt.agent.tools.ReadFileTool(),
            com.inyogeshwar.agentmt.agent.tools.GlobTool(), com.inyogeshwar.agentmt.agent.tools.GrepTool(),
            com.inyogeshwar.agentmt.agent.tools.WriteFileTool(), com.inyogeshwar.agentmt.agent.tools.EditFileTool(),
            com.inyogeshwar.agentmt.agent.tools.PatchTool(), com.inyogeshwar.agentmt.agent.tools.DiagnosticsTool(),
            com.inyogeshwar.agentmt.agent.tools.ShellTool(), com.inyogeshwar.agentmt.agent.tools.SetupLinuxTool(),
            com.inyogeshwar.agentmt.agent.tools.WebFetchTool(vault), com.inyogeshwar.agentmt.agent.tools.WebSearchTool(engine.webSearch),
            com.inyogeshwar.agentmt.agent.tools.SkillTool(), com.inyogeshwar.agentmt.agent.tools.TodoTool(),
            com.inyogeshwar.agentmt.agent.tools.QuestionTool(),
            com.inyogeshwar.agentmt.agent.tools.BrowserReadTool(), com.inyogeshwar.agentmt.agent.tools.BrowserTool(),
            com.inyogeshwar.agentmt.agent.tools.BackgroundProcessTool(),
        )
        engine.dynamicTools = {
            val pc = if (com.inyogeshwar.agentmt.core.pc.PcHub.active != null) pcToolList else emptyList()
            pc + extensionTools()
        }
        com.inyogeshwar.agentmt.diag.AppLog.vault = vault
        migrateLegacyTokens(vault)
        com.inyogeshwar.agentmt.diag.AppLog.info("app", "AgentMT started")
        engine.openCodeHandler = openCode
        openCode.refreshStatus()
        if (settings.state.value.agentEngineMode == "opencode" && settings.state.value.openCodeAutoStart && openCode.isInstalled()) {
            openCode.startServer()
        }
        engine.onBusy = { com.inyogeshwar.agentmt.agent.AgentService.start(context) }
        engine.onIdle = { com.inyogeshwar.agentmt.agent.AgentService.stop(context) }
        engine.onRunningCountChanged = { com.inyogeshwar.agentmt.agent.AgentService.syncSessions(context) }
        engine.onTurnDone = {
            if (settings.state.value.voiceDone) kotlinx.coroutines.withContext(Dispatchers.Main) { runCatching { voice.speak() } }
        }
        engine.materialize = { list, binary -> com.inyogeshwar.agentmt.agent.attachments.Attachments.materialize(context, list, binary) }
        com.inyogeshwar.agentmt.agent.mcp.StdioMcp.launcher = { command ->
            val native = com.inyogeshwar.agentmt.core.linux.NativeEnv
            val linux = com.inyogeshwar.agentmt.core.linux.LinuxEnv
            when {
                native.ready -> {
                    val cwd = native.home.takeIf { it.isDirectory } ?: context.filesDir
                    native.process(cwd, command)
                }
                linux.ready -> {
                    val cwd = java.io.File(linux.hostPath("/root").path.let { if (java.io.File(it).isDirectory) it else "/" })
                    linux.process(cwd, command)
                }
                else -> throw com.inyogeshwar.agentmt.agent.mcp.McpException("Install Linux first (Menu → Linux) to run local MCP servers")
            }
        }
        plugins.userScripts = browser.scripts
        plugins.extensions = extensions
        browser.extensionStore = extensions
        com.inyogeshwar.agentmt.feature.browser.ChromeExtInstaller.extensionStore = extensions
        extensions.onStopped = { id -> extensionRuntime.stop(id) }
        extensions.onChanged = { list -> browser.refreshAdBlocker(list) }
        browser.refreshAdBlocker(extensions.extensions.value)
        appScope.launch { plugins.syncAllEnabled() }
        skills.toolSkillDirs = { toolStore.skillDirs() }
        val baseTools = listOf(
            com.inyogeshwar.agentmt.agent.tools.InstalledToolsTool(toolStore),
            com.inyogeshwar.agentmt.agent.tools.InstallTool(toolStore),
            com.inyogeshwar.agentmt.agent.tools.GitHubAuthTool { configureGh() },
            com.inyogeshwar.agentmt.agent.tools.BrowserExtensionTool(browser.scripts),
            com.inyogeshwar.agentmt.agent.tools.SubagentTool { runSubagent(it) },
            com.inyogeshwar.agentmt.agent.tools.ImageGenTool(vault, db, settings),
            com.inyogeshwar.agentmt.agent.tools.VpsTool(this),
            com.inyogeshwar.agentmt.agent.tools.ReaExecTool(reverseEng),
            com.inyogeshwar.agentmt.agent.tools.ReaInfoTool(reverseEng),
            com.inyogeshwar.agentmt.agent.tools.CraftExecTool(reverseEng),
            com.inyogeshwar.agentmt.agent.tools.CraftInfoTool(reverseEng),
        )
        engine.extraTools = baseTools
        appScope.launch {
            settings.state.collect { st ->
                val cfgs = com.inyogeshwar.agentmt.agent.tools.Instabox.all(st, vault)
                val extra = ArrayList<com.inyogeshwar.agentmt.agent.tools.Tool>()
                if (cfgs.isNotEmpty()) {
                    val resolve = { name: String? -> com.inyogeshwar.agentmt.agent.tools.Instabox.resolve(settings.state.value, vault, name) }
                    extra += listOf(
                        com.inyogeshwar.agentmt.agent.tools.InstaboxExecTool(resolve),
                        com.inyogeshwar.agentmt.agent.tools.InstaboxFetchTool(resolve),
                        com.inyogeshwar.agentmt.agent.tools.InstaboxSendTool(resolve),
                    )
                }
                engine.extraTools = baseTools + extra
            }
        }
        engine.oauthToken = { url -> if (url.startsWith("http")) runCatching { mcpOAuth.accessToken(url) }.getOrNull() else null }
        engine.browserAlways = { settings.state.value.browserAlways }
        engine.envNote = { browserOn, phone -> toolStore.promptNote() +
            reverseEng.promptNote(settings.state.value) +
            (settings.state.value.let { st ->
                val imgPid = st.imageGenProviderId.ifBlank { "gemini" }
                val imgModel = st.imageGenModel.ifBlank { com.inyogeshwar.agentmt.agent.tools.ImageGenTool.DEFAULT_GEMINI_MODEL }
                "\n# Image generation\nConfigured image backend: $imgPid / $imgModel. Use generate_image when asked for an image.\n"
            }) +
            (settings.state.value.userName.trim().takeIf { it.isNotBlank() }?.let { "\n# User\nThe user's name is $it. Address them by name.\n" } ?: "") +
            (if (browserOn && browserCredentials.logins.value.isNotEmpty())
                "\n# Browser Saved Logins\nThe user has ${browserCredentials.logins.value.size} encrypted login(s) saved on-device. Use browser action=list_logins to see domains/IDs and action=autofill to sign in blindly without ever seeing or asking for passwords.\n" else "") +
            (if (vault.has("github")) "\n# GitHub\nA GitHub PAT is saved. Call github_auth once to configure the gh CLI, then use run_command with gh repo / gh issue / gh pr commands to manage repositories.\n" else "") +
            (com.inyogeshwar.agentmt.agent.tools.VpsHosts.all(settings.state.value, vault).let { list ->
                if (list.isEmpty()) "" else
                    "\n# VPS Servers (SSH/SFTP)\nSaved hosts: " + list.joinToString(", ") { "${it.name} (${it.user}@${it.host}:${it.port})" } +
                    ". Use vps tool with host=<name> for exec, upload, download, test, or list_hosts.\n"
            }) +
            (com.inyogeshwar.agentmt.agent.tools.Instabox.all(settings.state.value, vault).let { list ->
                if (list.isEmpty()) "" else
                    "\n# Instabox (optional cloud)\nConfigured machines: " + list.joinToString(", ") { it.label } +
                    ". Use instabox_exec / instabox_send / instabox_fetch with connection=<name> to pick one; omit it for the default machine. Opt-in: use only when local tools are too slow or the user asks.\n"
            }) +
            (if (com.inyogeshwar.agentmt.core.linux.NativeEnv.ready) "\n# AgentMT Linux\nrun_command uses AgentMT Linux by default: Termux's packages run natively (no proot), so they are fast but this is not glibc. Install with `pkg install <pkg>`; apt works too. \$PREFIX=${com.inyogeshwar.agentmt.core.linux.NativeEnv.prefix.path}, \$HOME=${com.inyogeshwar.agentmt.core.linux.NativeEnv.home.path}. Long-running servers: run_command with background=true.\n" else "") +
            (if (com.inyogeshwar.agentmt.core.linux.NativeEnv.ready || com.inyogeshwar.agentmt.core.linux.LinuxEnv.ready)
                "\n# Android from Linux\nInside Linux these commands reach the user's phone directly: `agentmt-install <file.apk>` (automatically launches Android's package installer once permission is granted — use this right away whenever you build or download an APK and want to install it), `agentmt-open <url|file>` (open in a phone app), `agentmt-share <file|text>`, `agentmt-clipboard-get`, `agentmt-clipboard-set <text>`, `agentmt-notify <title>`, `agentmt-toast <text>`. Long-running servers: `run_command` with `background=true`, then open `http://localhost:PORT` with the `browser` tool.\n"
            else if (phone)
                "\n# Android\nInstall AgentMT Linux (Settings → Linux & terminal) to use `agentmt-install <file.apk>`, `agentmt-open`, `agentmt-share`, and clipboard/notification commands.\n"
            else "") }
        appScope.launch { db.plugins().observeAll().collect { refreshPluginDirs() } }
        appScope.launch { runCatching { migrateProjects() } }
    }

    /**
     * v0.14 project sessions: the old scratch "Playground" becomes "General", and chats whose project row is gone
     * (they were hidden by the drawer's JOIN) move into it, so every chat lives in exactly one project.
     */
    suspend fun migrateProjects() {
        val general = defaultProject()
        db.sessions().adoptOrphans(general.id)
    }

    /**
     * Clones [url] (a GitHub repo URL or owner/repo) into a new private project folder and opens it.
     * Uses git in AgentMT Linux when available (keeps history); otherwise downloads the default branch as a zip
     * (with the saved GitHub token for private repos). [progress] gets short status lines.
     */
    suspend fun cloneRepo(url: String, progress: (String) -> Unit = {}): ProjectEntity = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val spec = ProjectClone.parse(url) ?: error("That doesn't look like a GitHub repository URL.")
        var dir = File(privateProjectsDir, spec.repo); var i = 2
        while (dir.exists()) dir = File(privateProjectsDir, "${spec.repo}-${i++}")
        val token = vault.get("github")?.trim()?.takeIf { it.isNotEmpty() }
        val native = com.inyogeshwar.agentmt.core.linux.NativeEnv
        val linux = com.inyogeshwar.agentmt.core.linux.LinuxEnv
        var cloned = false
        if (native.ready || linux.ready) {
            progress("Cloning with git…")
            val cmd = "command -v git >/dev/null 2>&1 && git clone --depth 50 '${spec.httpsUrl}' '${dir.name}' 2>&1"
            val pb = if (native.ready) native.process(privateProjectsDir, cmd) else linux.process(privateProjectsDir, cmd)
            runCatching {
                val proc = pb.redirectErrorStream(true).start()
                proc.inputStream.bufferedReader().useLines { lines -> lines.forEach { progress(it.take(120)) } }
                cloned = proc.waitFor() == 0 && File(dir, ".git").isDirectory
            }
        }
        if (!cloned) {
            dir.deleteRecursively()
            progress("Downloading ${spec.owner}/${spec.repo}…")
            val req = okhttp3.Request.Builder().url("https://api.github.com/repos/${spec.owner}/${spec.repo}/zipball")
                .header("User-Agent", "AgentMT").header("Accept", "application/vnd.github+json")
                .apply { token?.let { header("Authorization", "Bearer $it") } }.build()
            com.inyogeshwar.agentmt.agent.llm.Http.client.newCall(req).execute().use { r ->
                if (r.code == 404) error("Repository not found. For a private repo, save a GitHub token in Settings → Extensions → GitHub.")
                if (!r.isSuccessful) error("GitHub answered ${r.code}.")
                progress("Unpacking…")
                ProjectClone.unzipStripRoot(r.body!!.byteStream(), dir)
            }
        }
        openProject(dir.path, spec.repo)
    }

    /** Tools declared by installed, enabled extensions; empty when none are installed. */
    fun extensionTools(): List<com.inyogeshwar.agentmt.agent.tools.Tool> =
        extensions.enabledTools().map { (ext, tool) ->
            com.inyogeshwar.agentmt.agent.tools.ExtensionTool(
                extensionSlug = ext.id,
                extensionName = ext.name,
                toolName = tool.name,
                toolDescription = tool.description,
                toolSchema = tool.inputSchema,
                call = { args -> extensionRuntime.callTool(ext, tool.name, args) },
            )
        }

    /** Runs a child agent session to completion and returns its final text. */
    suspend fun runSubagent(prompt: String): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val sid = newSession(defaultProject().id)
        engine.send(sid, prompt)
        kotlinx.coroutines.withTimeoutOrNull(20 * 60_000L) {
            engine.live.first { it[sid]?.running == true }
            engine.live.first { it[sid]?.running == false }
        } ?: return@withContext "Subagent timed out."
        db.messages().list(sid).lastOrNull { it.role == "assistant" && it.text.isNotBlank() }?.text?.take(4000)
            ?: "(no answer)"
    }

    /** Writes the saved GitHub PAT into Native and/or proot Linux gh config (0600) and verifies it. */
    suspend fun configureGh(): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val token = vault.get("github")?.trim()
        if (token.isNullOrEmpty()) return@withContext "No GitHub token saved. Ask the user to add one in Settings → GitHub token."
        val native = com.inyogeshwar.agentmt.core.linux.NativeEnv
        val linux = com.inyogeshwar.agentmt.core.linux.LinuxEnv
        if (!native.ready && !linux.ready)
            return@withContext "Install Linux first (Menu → Linux & tools)."
        val login = runCatching {
            val req = okhttp3.Request.Builder().url("https://api.github.com/user")
                .header("Authorization", "Bearer $token").header("Accept", "application/vnd.github+json")
                .header("User-Agent", "AgentMT").build()
            com.inyogeshwar.agentmt.agent.llm.Http.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                org.json.JSONObject(r.body?.string().orEmpty()).optString("login")
            }
        }.getOrNull().orEmpty()
        if (login.isEmpty()) return@withContext "GitHub rejected the saved token. Ask the user to check it in Settings."
        val yaml = "github.com:\n    oauth_token: $token\n    user: $login\n    git_protocol: https\n"
        val targets = buildList {
            if (native.ready) add(java.io.File(native.home, ".config/gh/hosts.yml"))
            if (linux.ready) add(linux.hostPath("/root/.config/gh/hosts.yml"))
        }
        var written = 0
        for (f in targets) {
            runCatching {
                f.parentFile?.mkdirs()
                f.writeText(yaml)
                runCatching { android.system.Os.chmod(f.path, 384) }
                written++
            }.onFailure {
                if (written == 0 && targets.size == 1) {
                    return@withContext "Could not write gh config: ${it.message ?: it.javaClass.simpleName}"
                }
            }
        }
        if (written == 0) return@withContext "Could not write gh config to Linux home."
        val checkPb = if (native.ready) {
            val cwd = native.home.takeIf { it.isDirectory } ?: context.filesDir
            native.process(cwd, "gh auth status 2>&1 | head -6")
        } else {
            val f = linux.hostPath("/root/.config/gh/hosts.yml")
            linux.process(f.parentFile ?: f.absoluteFile.parentFile ?: java.io.File("/"), "gh auth status 2>&1 | head -6")
        }
        val out = runCatching {
            val check = checkPb.redirectErrorStream(true).start()
            val text = check.inputStream.bufferedReader().use { it.readText() }.take(800)
            check.waitFor()
            text
        }.getOrElse { "gh check failed: ${it.message ?: it.javaClass.simpleName}" }
        "GitHub CLI configured as $login. $out"
    }

    suspend fun refreshPluginDirs() {
        val dirs = plugins.enabledDirs()
        skills.pluginDirs = dirs; commands.pluginDirs = dirs
    }

    suspend fun addTag(name: String, kind: String, ref: String) {
        val tag = normalizeTag(name) ?: return
        db.tags().insertTag(TagEntity(tag, TAG_COLORS[(tag.hashCode() and 0x7fffffff) % TAG_COLORS.size], System.currentTimeMillis()))
        db.tags().link(TagLinkEntity(tag, kind, ref))
    }

    suspend fun removeTag(name: String, kind: String, ref: String) = db.tags().unlink(TagLinkEntity(name, kind, ref))

    /** App-private projects need no storage permission. */
    val privateProjectsDir: File get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "projects").apply { mkdirs() }

    fun hasAllFilesAccess(): Boolean = com.inyogeshwar.agentmt.BuildConfig.FULL &&
        if (android.os.Build.VERSION.SDK_INT >= 30) runCatching { Environment.isExternalStorageManager() }.getOrDefault(false) else true

    suspend fun openProject(path: String, name: String? = null): ProjectEntity {
        val now = System.currentTimeMillis()
        val existing = db.projects().byPath(path)
        val p = existing?.copy(lastOpenedAt = now) ?: ProjectEntity(UUID.randomUUID().toString(), name ?: File(path).name.ifEmpty { "Project" }, path, now, now)
        db.projects().upsert(p)
        return p
    }

    suspend fun createPrivateProject(name: String): ProjectEntity {
        val slug = name.trim().replace(Regex("[^A-Za-z0-9._ -]"), "").replace(' ', '-').ifEmpty { "project" }
        var dir = File(privateProjectsDir, slug); var i = 2
        while (dir.exists()) dir = File(privateProjectsDir, "$slug-${i++}")
        dir.mkdirs()
        return openProject(dir.path, name.trim().ifEmpty { dir.name })
    }

    /** The default "General" project used when the user starts chatting without picking a folder (folder name kept for old installs). */
    suspend fun defaultProject(): ProjectEntity {
        val dir = File(privateProjectsDir, "playground").apply { mkdirs() }
        val existing = db.projects().byPath(dir.path)
        if (existing != null && existing.name == "Playground") db.projects().rename(existing.id, "General")
        return openProject(dir.path, "General")
    }

    suspend fun newSession(projectId: String, providerId: String? = null, modelId: String? = null): String {
        val s = settings.state.value
        val id = UUID.randomUUID().toString(); val now = System.currentTimeMillis()
        db.sessions().upsert(SessionEntity(id, projectId, "New chat", providerId ?: s.defaultProviderId, modelId ?: s.defaultModelId, now, now,
            profileId = if (providerId == null) s.defaultProfileId else null))
        return id
    }

    suspend fun newTask(
        projectId: String, title: String, instructions: String, tags: List<String>,
        providerId: String?, modelId: String?, profileId: String?, skills: String,
    ): String {
        val s = settings.state.value
        val id = UUID.randomUUID().toString(); val now = System.currentTimeMillis()
        db.sessions().upsert(SessionEntity(id, projectId, title.trim().ifEmpty { "Untitled task" },
            providerId ?: s.defaultProviderId, modelId ?: s.defaultModelId, now, now, kind = "task", status = "active",
            instructions = instructions.trim(), profileId = profileId, skills = skills))
        tags.forEach { addTag(it, "session", id) }
        return id
    }
}

/** Converts a SAF tree URI on primary storage to a filesystem path (requires All files access to use). */
fun treeUriToPath(uri: android.net.Uri): String? {
    val docId = runCatching { android.provider.DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
    val parts = docId.split(":", limit = 2)
    val base = when (parts[0]) {
        "primary" -> Environment.getExternalStorageDirectory().path
        "home" -> Environment.getExternalStorageDirectory().path + "/Documents"
        else -> "/storage/${parts[0]}"
    }
    return if (parts.size > 1 && parts[1].isNotEmpty()) "$base/${parts[1]}" else base
}

fun normalizeTag(raw: String): String? = raw.trim().removePrefix("#").lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-').take(32).ifEmpty { null }

/** Muted, distinguishable tag colours that read on both themes. */
val TAG_COLORS = listOf(0xFF60A5FA, 0xFF34D399, 0xFFF59E0B, 0xFFF472B6, 0xFFA78BFA, 0xFF22D3EE, 0xFFF87171, 0xFFA3E635).map { it.toInt() }

/**
 * Migrates duplicate legacy connector tokens into their single canonical vault keys:
 * - "mcp:github" -> "github" (shared by git, gh CLI, plugins and GitHub MCP)
 * - "stitch" -> "mcp:stitch:headers" (X-Goog-Api-Key used by Stitch MCP preset)
 */
fun migrateLegacyTokens(vault: com.inyogeshwar.agentmt.data.secure.SecretStore) {
    val oldGh = vault.get("mcp:github")?.trim()
    if (!oldGh.isNullOrEmpty()) {
        if (vault.get("github").isNullOrBlank()) vault.put("github", oldGh)
        vault.remove("mcp:github")
    }
    val oldStitch = vault.get("stitch")?.trim()
    if (!oldStitch.isNullOrEmpty()) {
        if (vault.get("mcp:stitch:headers").isNullOrBlank()) {
            vault.put("mcp:stitch:headers", org.json.JSONObject().put("X-Goog-Api-Key", oldStitch).toString())
        }
        vault.remove("stitch")
    }
}
