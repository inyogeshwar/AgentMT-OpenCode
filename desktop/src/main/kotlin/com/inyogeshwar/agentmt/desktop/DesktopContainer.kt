package com.inyogeshwar.agentmt.desktop

import com.inyogeshwar.agentmt.agent.AgentEngine
import com.inyogeshwar.agentmt.agent.GenericPromptPlatform
import com.inyogeshwar.agentmt.agent.ProviderCatalog
import com.inyogeshwar.agentmt.agent.SystemPrompt
import com.inyogeshwar.agentmt.agent.attachments.Attachment
import com.inyogeshwar.agentmt.agent.attachments.AttachmentCodec
import com.inyogeshwar.agentmt.agent.llm.Part
import com.inyogeshwar.agentmt.agent.mcp.StdioMcp
import com.inyogeshwar.agentmt.agent.routing.ModelRouter
import com.inyogeshwar.agentmt.agent.skills.SkillStore
import com.inyogeshwar.agentmt.agent.tools.BackgroundProcs
import com.inyogeshwar.agentmt.agent.tools.BackgroundProcessTool
import com.inyogeshwar.agentmt.agent.tools.DiagnosticsTool
import com.inyogeshwar.agentmt.agent.tools.EditFileTool
import com.inyogeshwar.agentmt.agent.tools.GlobTool
import com.inyogeshwar.agentmt.agent.tools.GrepTool
import com.inyogeshwar.agentmt.agent.tools.ListDirTool
import com.inyogeshwar.agentmt.agent.tools.PatchTool
import com.inyogeshwar.agentmt.agent.tools.QuestionTool
import com.inyogeshwar.agentmt.agent.tools.ReadFileTool
import com.inyogeshwar.agentmt.agent.tools.SkillTool
import com.inyogeshwar.agentmt.agent.tools.SubagentTool
import com.inyogeshwar.agentmt.agent.tools.TodoTool
import com.inyogeshwar.agentmt.agent.tools.WebFetchTool
import com.inyogeshwar.agentmt.agent.tools.WebSearchTool
import com.inyogeshwar.agentmt.agent.tools.WriteFileTool
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import com.inyogeshwar.agentmt.data.db.SessionEntity
import com.inyogeshwar.agentmt.feature.providers.ProviderHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID

/** Wires the shared agent core to desktop storage, the local shell and local MCP servers. */
class DesktopContainer(val dataDir: File = Platform.dataDir) : ProviderHost {
    override val db: DesktopDatabase = DesktopDatabase.open(File(dataDir, "agentmt.db"))
    override val vault = FileSecretStore(dataDir)
    override val settings = JsonSettings(File(dataDir, "settings.json"))
    val skills = SkillStore({ dataDir }, ResourceSkills)
    val router = ModelRouter(db, vault, settings)
    val engine: AgentEngine
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val projectsDir: File get() = File(dataDir, "projects").apply { mkdirs() }
    val attachmentsDir: File get() = File(dataDir, "attachments").apply { mkdirs() }

    init {
        ProviderCatalog.init { ResourceSkills.catalog() }
        com.inyogeshwar.agentmt.diag.AppLog.vault = vault // Troubleshoot log masks vault values too
        SystemPrompt.platform = DesktopPromptPlatform
        engine = AgentEngine(db, vault, settings, skills, router)
        engine.builtinTools = listOf(
            ListDirTool(), ReadFileTool(), GlobTool(), GrepTool(), WriteFileTool(), EditFileTool(), PatchTool(),
            DiagnosticsTool(), DesktopShellTool(), WebFetchTool(vault), WebSearchTool(engine.webSearch),
            SkillTool(), TodoTool(), QuestionTool(), BackgroundProcessTool(),
        )
        engine.extraTools = listOf(SubagentTool { runSubagent(it) })
        engine.materialize = { list, binary -> materialize(list, binary) }
        engine.envNote = { _, _ ->
            settings.state.value.userName.trim().takeIf { it.isNotBlank() }?.let { "\n# User\nThe user's name is $it. Address them by name.\n" } ?: ""
        }
        StdioMcp.launcher = { command -> Platform.shell(File(System.getProperty("user.home") ?: "."), command) }
        Runtime.getRuntime().addShutdownHook(Thread { runCatching { StdioMcp.stopAll(); BackgroundProcs.stopAll() } })
    }

    fun attachmentFile(a: Attachment) = File(dataDir, a.path)

    /** Copies a file the user picked into app data so the chat keeps it. */
    fun importAttachment(src: File): Attachment {
        val ext = src.extension.lowercase()
        val mime = java.nio.file.Files.probeContentType(src.toPath()) ?: when (ext) {
            "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "gif" -> "image/gif"; "webp" -> "image/webp"; "pdf" -> "application/pdf"
            else -> "application/octet-stream"
        }
        require(src.length() <= AttachmentCodec.MAX_FILE) { "${src.name} is larger than 25 MB" }
        val rel = "attachments/" + UUID.randomUUID().toString().take(8) + "-" + src.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val out = File(dataDir, rel); out.parentFile?.mkdirs()
        src.copyTo(out, overwrite = true)
        return Attachment(src.name, mime, rel, out.length(), AttachmentCodec.kindOf(src.name, mime))
    }

    private fun materialize(list: List<Attachment>, binary: Boolean): Pair<String, List<Part>> =
        AttachmentCodec.materialize(list, binary, ::attachmentFile) { f ->
            runCatching {
                val mime = when (f.extension.lowercase()) { "png" -> "image/png"; "gif" -> "image/gif"; "webp" -> "image/webp"; else -> "image/jpeg" }
                Part.Image(mime, java.util.Base64.getEncoder().encodeToString(f.readBytes()))
            }.getOrNull()
        }

    suspend fun openProject(path: String, name: String? = null): ProjectEntity {
        val now = System.currentTimeMillis()
        val existing = db.projects().byPath(path)
        val p = existing?.copy(lastOpenedAt = now) ?: ProjectEntity(UUID.randomUUID().toString(), name ?: File(path).name.ifEmpty { "Project" }, path, now, now)
        db.projects().upsert(p)
        return p
    }

    /** The scratch project used until the user opens a folder. */
    suspend fun defaultProject(): ProjectEntity = openProject(File(projectsDir, "playground").apply { mkdirs() }.path, "Playground")

    suspend fun newSession(projectId: String): String {
        val s = settings.state.value
        val id = UUID.randomUUID().toString(); val now = System.currentTimeMillis()
        db.sessions().upsert(SessionEntity(id, projectId, "New chat", s.defaultProviderId, s.defaultModelId, now, now,
            profileId = s.defaultProfileId))
        return id
    }

    /** Runs a child agent session to completion and returns its final text. */
    suspend fun runSubagent(prompt: String): String = withContext(Dispatchers.IO) {
        val sid = newSession(defaultProject().id)
        engine.send(sid, prompt)
        withTimeoutOrNull(20 * 60_000L) {
            engine.live.first { it[sid]?.running == true }
            engine.live.first { it[sid]?.running == false }
        } ?: return@withContext "Subagent timed out."
        db.messages().list(sid).lastOrNull { it.role == "assistant" && it.text.isNotBlank() }?.text?.take(4000) ?: "(no answer)"
    }
}

object DesktopPromptPlatform : GenericPromptPlatform(Platform.label) {
    override val identity = "a coding agent running on the user's computer (AgentMT for desktop)"
    override fun device() = "Device: ${Platform.label}. run_command runs in the computer's own shell (${Platform.shellName}) " +
        "in the project folder, as the user. Use the commands, package managers and toolchains already installed on this computer; " +
        "the installed_tools / install_tool / setup_linux tools of the phone app do not exist here." +
        (if (Platform.isWindows) " Write PowerShell syntax (e.g. Get-ChildItem, \$env:VAR, `;` between commands)." else "")
    override val techStacks = "whatever is installed on this computer (check with run_command, e.g. `node -v`, `python3 --version`, `git --version`)."
}
