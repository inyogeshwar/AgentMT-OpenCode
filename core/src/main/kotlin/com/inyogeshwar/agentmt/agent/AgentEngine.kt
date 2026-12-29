package com.inyogeshwar.agentmt.agent

import com.inyogeshwar.agentmt.agent.attachments.Attachment
import com.inyogeshwar.agentmt.agent.attachments.AttachmentCodec
import com.inyogeshwar.agentmt.agent.llm.ChatMsg
import com.inyogeshwar.agentmt.agent.llm.Part
import com.inyogeshwar.agentmt.agent.routing.MidStreamException
import com.inyogeshwar.agentmt.agent.routing.ModelRouter
import com.inyogeshwar.agentmt.agent.tools.TodoTool
import com.inyogeshwar.agentmt.agent.llm.LlmEvent
import com.inyogeshwar.agentmt.agent.llm.LlmRequest
import com.inyogeshwar.agentmt.agent.llm.ToolCall
import com.inyogeshwar.agentmt.agent.mcp.McpClient
import com.inyogeshwar.agentmt.agent.skills.SkillStore
import com.inyogeshwar.agentmt.agent.tools.EditFileTool
import com.inyogeshwar.agentmt.agent.tools.GlobTool
import com.inyogeshwar.agentmt.agent.tools.GrepTool
import com.inyogeshwar.agentmt.agent.tools.ListDirTool
import com.inyogeshwar.agentmt.agent.tools.McpTool
import com.inyogeshwar.agentmt.agent.tools.ReadFileTool
import com.inyogeshwar.agentmt.agent.tools.SkillTool
import com.inyogeshwar.agentmt.agent.tools.Tool
import com.inyogeshwar.agentmt.agent.tools.ToolContext
import com.inyogeshwar.agentmt.agent.tools.ToolKind
import com.inyogeshwar.agentmt.agent.tools.WebFetchTool
import com.inyogeshwar.agentmt.agent.tools.Workspace
import com.inyogeshwar.agentmt.agent.tools.WriteFileTool
import com.inyogeshwar.agentmt.data.db.AgentDb
import com.inyogeshwar.agentmt.data.db.MessageEntity
import com.inyogeshwar.agentmt.data.db.RuleEntity
import com.inyogeshwar.agentmt.data.db.RunEntity
import com.inyogeshwar.agentmt.data.prefs.SettingsSource
import com.inyogeshwar.agentmt.data.secure.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class PendingApproval(
    val id: String,
    val toolName: String,
    val kind: ToolKind,
    val summary: String,
    val target: String,
    val preview: String?,
)

/** A question from the ask_user tool, waiting for the user's answer. */
data class PendingQuestion(
    val id: String,
    val question: String,
    val options: List<String>,
)

/** In-memory state of a session's current turn. Everything durable is in Room. */
data class LiveTurn(
    val running: Boolean = false,
    val streamingText: String = "",
    val reasoning: String = "",
    val activeTool: String? = null,
    val liveTool: com.inyogeshwar.agentmt.agent.tools.LiveToolState? = null,
    val approval: PendingApproval? = null,
    val question: PendingQuestion? = null,
    val error: String? = null,
    val runId: String? = null,
    val step: Int = 0,
    /** Short routing notice, e.g. "OpenRouter · Main rate limited → trying Backup". */
    val notice: String? = null,
    /** One-line result for an action the user ran themselves (for example /undo), shown until the next turn. */
    val banner: String? = null,
    /** Which provider/key/model is answering now. */
    val servedBy: String? = null,
)

enum class ApprovalAnswer { Once, Always, Deny }

/** Optional external turn handler used when OpenCode CLI (`opencode serve`) engine mode is enabled. */
interface OpenCodeTurnHandler {
    suspend fun runTurn(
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
    )
    fun abort(sessionId: String)
}

/** Keys found in the user's last message and moved to the vault; shown as a small banner with Undo. */
data class SecretNotice(val sessionId: String, val saved: List<com.inyogeshwar.agentmt.agent.secrets.SecretGuard.Saved>, val at: Long = System.currentTimeMillis()) {
    val label: String get() = if (saved.size == 1) "${saved[0].label} saved to vault as ${saved[0].placeholder}" else "${saved.size} keys saved to vault"
}

class AgentEngine(
    private val db: AgentDb,
    private val vault: SecretStore,
    private val settings: SettingsSource,
    private val skills: SkillStore,
    val router: ModelRouter,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = HashMap<String, Job>()
    private val turnIds = ConcurrentHashMap<String, String>()
    private val stoppedTurns = ConcurrentHashMap.newKeySet<String>()
    private val waiters = HashMap<String, CompletableDeferred<ApprovalAnswer>>()
    private val questionWaiters = HashMap<String, CompletableDeferred<String?>>()

    /** Per-chat file checkpoints for /undo and /redo, newest last. Bounded so long chats do not grow memory. */
    private val undoStacks = HashMap<String, ArrayDeque<EditCheckpoint>>()
    private val redoStacks = HashMap<String, ArrayDeque<EditCheckpoint>>()
    private val editLock = Any()

    private fun recordUndo(sessionId: String, checkpoint: EditCheckpoint) {
        if (checkpoint.files.isEmpty()) return
        synchronized(editLock) {
            val stack = undoStacks.getOrPut(sessionId) { ArrayDeque() }
            stack.addLast(checkpoint)
            while (stack.size > MAX_UNDO) stack.removeFirst()
            redoStacks.remove(sessionId)
        }
    }

    private fun applyEdit(
        sessionId: String,
        from: HashMap<String, ArrayDeque<EditCheckpoint>>,
        to: HashMap<String, ArrayDeque<EditCheckpoint>>,
        verb: String,
    ): String {
        val cp = synchronized(editLock) { from[sessionId]?.removeLastOrNull() } ?: return "Nothing to $verb."
        val current = cp.files.map { b ->
            val f = File(b.path)
            FileBackup(b.path, f.isFile, if (f.isFile) runCatching { f.readBytes() }.getOrNull() else null)
        }
        return try {
            cp.files.asReversed().forEach { it.restore() }
            synchronized(editLock) { to.getOrPut(sessionId) { ArrayDeque() }.addLast(EditCheckpoint(cp.label, System.currentTimeMillis(), current)) }
            val n = cp.files.size
            "$verb complete: restored $n file${if (n == 1) "" else "s"} from the turn starting “${cp.label}”."
        } catch (e: Exception) {
            synchronized(editLock) { from.getOrPut(sessionId) { ArrayDeque() }.addLast(cp) }
            "$verb failed: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /** Reverts the files changed by this chat's most recent editing turn. */
    fun undoLastChange(sessionId: String): String {
        val base = applyEdit(sessionId, undoStacks, redoStacks, "Undo")
        val msg = if (base.startsWith("Undo complete:")) {
            "$base Note: changes made by run_command are not restored by Undo."
        } else base
        set(sessionId) { it.copy(banner = msg) }
        return msg
    }

    /** Re-applies the edit that the last /undo reverted. */
    fun redoLastChange(sessionId: String): String {
        val msg = applyEdit(sessionId, redoStacks, undoStacks, "Redo")
        set(sessionId) { it.copy(banner = msg) }
        return msg
    }

    /** Computes a preview of what rewinding to [messageId] will remove/restore before modifying anything. */
    suspend fun previewRewind(sessionId: String, messageId: Long): RewindPreview {
        val count = db.messages().list(sessionId).count { it.id >= messageId }
        val backups = synchronized(editLock) {
            planFileRewind(undoStacks[sessionId]?.toList().orEmpty(), messageId)
        }
        val restore = backups.values.filter { it.existed }.map { it.path }.sorted()
        val delete = backups.values.filter { !it.existed }.map { it.path }.sorted()
        return RewindPreview(
            targetMessageId = messageId,
            messagesToRemove = count,
            filesToRestore = restore,
            filesToDelete = delete,
            hasFileCheckpoints = backups.isNotEmpty(),
        )
    }

    /** Rewinds chat messages from [messageId] onward and optionally restores edit-tool file checkpoints. */
    suspend fun rewindTo(sessionId: String, messageId: Long, restoreFiles: Boolean): String {
        if (isRunning(sessionId)) return "Stop the running task before rewinding."
        val removedCount = db.messages().list(sessionId).count { it.id >= messageId }
        if (removedCount == 0) return "Nothing to rewind."
        val backups = synchronized(editLock) {
            if (!restoreFiles) emptyMap()
            else planFileRewind(undoStacks[sessionId]?.toList().orEmpty(), messageId)
        }
        var restored = 0
        if (restoreFiles && backups.isNotEmpty()) {
            try {
                backups.values.forEach { it.restore(); restored++ }
            } catch (e: Exception) {
                val msg = "Rewind failed while restoring files: ${e.message ?: e.javaClass.simpleName}"
                set(sessionId) { it.copy(banner = msg) }
                return msg
            }
        }
        db.messages().deleteFrom(sessionId, messageId)
        synchronized(editLock) {
            undoStacks[sessionId]?.removeAll { it.messageId >= messageId && it.messageId > 0L }
            redoStacks.remove(sessionId)
        }
        val fileNote = when {
            restoreFiles && restored > 0 -> " Restored $restored file${if (restored == 1) "" else "s"} (run_command changes are not tracked)."
            !restoreFiles && backups.isEmpty() -> " Chat only (run_command changes are not tracked)."
            else -> " Files left as-is."
        }
        val msg = "Rewound $removedCount message${if (removedCount == 1) "" else "s"}.$fileNote"
        set(sessionId) { it.copy(banner = msg, error = null) }
        return msg
    }

    private val _live = MutableStateFlow<Map<String, LiveTurn>>(emptyMap())
    val live: StateFlow<Map<String, LiveTurn>> = _live.asStateFlow()

    private val _secretNotice = MutableStateFlow<SecretNotice?>(null)
    /** The latest "Key saved to vault" banner, or null. */
    val secretNotice: StateFlow<SecretNotice?> = _secretNotice.asStateFlow()
    fun dismissSecretNotice() { _secretNotice.value = null }

    /** Moves pasted keys into the vault; the stored and sent text only carries placeholders. */
    private fun guard(sessionId: String, text: String): String {
        if (!settings.state.value.secretGuard) return text
        val p = runCatching { com.inyogeshwar.agentmt.agent.secrets.SecretGuard.protect(text, vault) }.getOrNull() ?: return text
        if (p.saved.isNotEmpty()) { _secretNotice.value = SecretNotice(sessionId, p.saved); com.inyogeshwar.agentmt.diag.AppLog.info("vault", "Saved ${p.saved.joinToString { it.placeholder }} from a chat message") }
        return p.text
    }

    /**
     * Undo for the banner: it was not a secret. The raw value goes back into the stored message (so later turns carry it)
     * and the new vault entries are removed.
     */
    fun undoSecretNotice() {
        val n = _secretNotice.value ?: return
        _secretNotice.value = null
        scope.launch {
            val rows = db.messages().list(n.sessionId).filter { it.role == "user" && n.saved.any { s -> it.text.contains(s.placeholder) } }
            rows.forEach { r -> db.messages().updateText(n.sessionId, r.id, n.saved.fold(r.text) { t, s -> t.replace(s.placeholder, s.value) }) }
            com.inyogeshwar.agentmt.agent.secrets.SecretGuard.undo("", n.saved, vault)
        }
    }

    val webSearch = com.inyogeshwar.agentmt.agent.tools.WebSearch(vault) { settings.state.value.webSearchProvider }

    /**
     * Built-in tools offered to the model, in this order. Defaults to the portable set; each app replaces it with its own
     * (Android adds run_command, setup_linux and the browser tools; desktop adds its run_command).
     */
    @Volatile var builtinTools: List<Tool> = coreTools(null)

    /** The portable tools, with [shell] (an app's run_command) slotted in after diagnostics. */
    fun coreTools(shell: Tool?): List<Tool> = listOfNotNull(
        ListDirTool(), ReadFileTool(), GlobTool(), GrepTool(), WriteFileTool(), EditFileTool(), com.inyogeshwar.agentmt.agent.tools.PatchTool(),
        com.inyogeshwar.agentmt.agent.tools.DiagnosticsTool(), shell, WebFetchTool(vault),
        com.inyogeshwar.agentmt.agent.tools.WebSearchTool(webSearch), com.inyogeshwar.agentmt.agent.tools.SkillTool(), com.inyogeshwar.agentmt.agent.tools.TodoTool(),
        com.inyogeshwar.agentmt.agent.tools.QuestionTool(), com.inyogeshwar.agentmt.agent.tools.BackgroundProcessTool(),
    )

    /** Tools that come and go at run time (Android: pc_* tools while a PC is connected). */
    var dynamicTools: () -> List<Tool> = { emptyList() }

    /** Called when a turn starts (Android: start the foreground service). */
    var onBusy: () -> Unit = {}

    /** Called when no turn is running any more (Android: stop the foreground service). */
    var onIdle: () -> Unit = {}

    /** Called when the number of running sessions changes (Android: updates the foreground notification). */
    var onRunningCountChanged: (Int) -> Unit = {}

    /** Called after a turn finishes normally without auto-continue (Android: the "done" voice when enabled). */
    var onTurnDone: suspend () -> Unit = {}

    /** Turns stored attachments into prompt text and image/PDF parts; [binary] false = names only for older turns. */
    var materialize: (List<Attachment>, Boolean) -> Pair<String, List<Part>> = { _, _ -> "" to emptyList() }

    /** The setting, but never more than 75% of the smallest known context window among the candidate models. */
    private fun compactLimitTokens(setting: Int, candidates: List<com.inyogeshwar.agentmt.agent.routing.Candidate>): Long {
        val windows = candidates.mapNotNull { c -> ProviderCatalog.model(c.model)?.context?.takeIf { it > 0 } }
        val cap = windows.minOrNull()?.let { (it * 0.75).toLong() }
        return if (cap != null) minOf(setting.toLong(), cap) else setting.toLong()
    }

    /** Tools that need app services (set by AppContainer). */
    var extraTools: List<Tool> = emptyList()

    /** Extra system-prompt sections (build kit, installed tools), set by AppContainer. Args: browser tools on, phone/Android bridge relevant. */
    var envNote: (browser: Boolean, phone: Boolean) -> String = { _, _ -> "" }

    /** True when the user turned on "browser always available" (otherwise browser tools are offered on request only). */
    var browserAlways: () -> Boolean = { false }

    /** MCP tool lists, cached per server so a turn doesn't wait on every server's tools/list. */
    private class McpCacheEntry(val key: String, val tools: List<Tool>, val at: Long)
    private class McpFailEntry(val key: String, val at: Long)
    private val mcpCache = ConcurrentHashMap<String, McpCacheEntry>()
    private val mcpFailCache = ConcurrentHashMap<String, McpFailEntry>()

    /**
     * Opens the TLS connection to the session's provider ahead of time (while the user is typing), so the first
     * token of the next answer doesn't wait for DNS + TCP + TLS. Safe to call often; does nothing when warm.
     */
    fun prewarm(sessionId: String?, providerId: String?) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val pid = providerId ?: sessionId?.let { db.sessions().get(it) }?.providerId ?: settings.state.value.defaultProviderId ?: return@launch
                val p = db.providers().get(pid) ?: return@launch
                com.inyogeshwar.agentmt.agent.llm.Http.prewarm(p.baseUrl)
            }
        }
    }

    /** Resolves an OAuth access token for an MCP server URL (set by AppContainer). Manual tokens still win. */
    var oauthToken: suspend (String) -> String? = { null }

    /** Optional OpenCode CLI (`opencode serve`) handler set by AppContainer on Android. */
    @Volatile var openCodeHandler: OpenCodeTurnHandler? = null

    init {
        scope.launch { db.runs().cancelOrphans(System.currentTimeMillis()); router.migrateLegacyKeys() }
    }

    private fun set(sessionId: String, f: (LiveTurn) -> LiveTurn) =
        _live.update { it + (sessionId to f(it[sessionId] ?: LiveTurn())) }

    fun isRunning(sessionId: String) = _live.value[sessionId]?.running == true
    fun anyRunning() = _live.value.values.any { it.running }
    fun runningCount(): Int = _live.value.values.count { it.running }
    fun clearError(sessionId: String) = set(sessionId) { it.copy(error = null) }
    fun clearNotice(sessionId: String) = set(sessionId) { it.copy(notice = null) }
    fun clearBanner(sessionId: String) = set(sessionId) { it.copy(banner = null) }

    /** [plan] = read-only "plan" agent (like opencode's Tab toggle): no edits, no commands, no MCP calls. */
    fun send(sessionId: String, text: String, attachments: List<Attachment> = emptyList(), plan: Boolean = false) {
        autoCounts.remove(sessionId)
        val t = guard(sessionId, text.trim())
        if (t.isBlank() && attachments.isEmpty()) return
        // If a run is already going, the new message steers it (like opencode) instead of being ignored.
        if (isRunning(sessionId)) { steer(sessionId, t, attachments, plan); return }
        startTurn(sessionId, t, attachments, plan, insertUser = true)
    }

    /** Starts a run. When [insertUser] is false the user's message is already stored (a steered message). */
    private fun startTurn(sessionId: String, text: String, attachments: List<Attachment>, plan: Boolean, insertUser: Boolean) {
        val turnId = UUID.randomUUID().toString()
        turnIds[sessionId] = turnId
        stoppedTurns.remove(turnId)
        set(sessionId) { it.copy(running = true, banner = null, notice = null) }
        onBusy()
        onRunningCountChanged(runningCount())
        jobs[sessionId] = scope.launch { runTurn(sessionId, text, attachments, plan, insertUser, turnId) }
    }

    private fun checkStop(turnId: String) {
        if (stoppedTurns.contains(turnId)) throw CancellationException("Stopped by user")
    }

    /**
     * The user sent another message while a run is in progress (steering, like opencode). The message is stored
     * immediately so it shows in the chat; the running loop re-reads the transcript at every step, so the model
     * picks it up as soon as the current step (and any tool call) finishes. If the run had already finished in the
     * meantime, the message becomes a fresh turn instead of being dropped.
     */
    private fun steer(sessionId: String, text: String, attachments: List<Attachment>, plan: Boolean) {
        autoCounts.remove(sessionId)
        scope.launch {
            val now = System.currentTimeMillis()
            db.messages().insert(MessageEntity(sessionId = sessionId, role = "user", text = text, createdAt = now,
                attachmentsJson = AttachmentCodec.encode(attachments)))
            db.sessions().touch(sessionId, now)
            set(sessionId) { it.copy(notice = "Added to the running task — the agent will pick it up at the next step.") }
            if (!isRunning(sessionId)) startTurn(sessionId, text, attachments, plan, insertUser = false)
        }
    }

    /**
     * Keeps every earlier step (tool results, partial answers) and asks the current model to pick up where the last run stopped.
     * Used after an error, a limit, or a model switch, instead of resending the last message from scratch.
     */
    fun resume(sessionId: String, plan: Boolean = false) = send(sessionId, CONTINUE_TEXT, plan = plan)

    fun stop(sessionId: String) {
        turnIds[sessionId]?.let { stoppedTurns.add(it) }
        waiters.remove(_live.value[sessionId]?.approval?.id)?.complete(ApprovalAnswer.Deny)
        questionWaiters.remove(_live.value[sessionId]?.question?.id)?.complete(null)
        set(sessionId) { it.copy(running = false, approval = null, question = null, activeTool = null, liveTool = null, banner = null, notice = STOPPED_NOTICE) }
        onRunningCountChanged(runningCount())
        openCodeHandler?.abort(sessionId)
        jobs[sessionId]?.cancel()
    }

    /** Stops every currently running session cleanly. */
    fun stopAll() {
        val ids = (_live.value.entries.filter { it.value.running }.map { it.key } + jobs.keys).distinct()
        ids.forEach { stop(it) }
    }

    fun answer(sessionId: String, answer: ApprovalAnswer) {
        val a = _live.value[sessionId]?.approval ?: return
        waiters.remove(a.id)?.complete(answer)
        set(sessionId) { it.copy(approval = null) }
    }

    /** Completes the pending ask_user question. */
    fun answerQuestion(sessionId: String, text: String) {
        val q = _live.value[sessionId]?.question ?: return
        questionWaiters.remove(q.id)?.complete(text.trim())
        set(sessionId) { it.copy(question = null) }
    }

    private fun stepLimit(s: com.inyogeshwar.agentmt.data.prefs.AppSettings): Int =
        if (s.maxSteps <= 0) Int.MAX_VALUE else s.maxSteps

    /**
     * Reads the before-state of every project file a write tool may touch. Unknown paths are ignored; absolute paths
     * outside [ws] are refused by [Workspace.resolve] and skipped. Files already captured this turn are not re-read.
     */
    private fun captureBefore(ws: Workspace, tool: Tool, args: JSONObject, already: Map<String, FileBackup>): List<Pair<String, FileBackup>> {
        if (tool.kind != com.inyogeshwar.agentmt.agent.tools.ToolKind.Write) return emptyList()
        val candidates: List<String> = when (tool.name) {
            "write_file", "edit_file" -> listOf(args.optString("path"))
            "instabox_fetch" -> listOf(args.optString("local_path"))
            "patch" -> runCatching {
                com.inyogeshwar.agentmt.agent.tools.Patch.parse(args.optString("patchText")).flatMap { op ->
                    listOfNotNull(op.path, (op as? com.inyogeshwar.agentmt.agent.tools.Patch.Op.Update)?.moveTo)
                }
            }.getOrDefault(emptyList())
            // Remote-side writes do not change project files.
            "pc_write_file", "instabox_send" -> emptyList()
            else -> listOf(args.optString("path").takeIf { it.isNotBlank() }.orEmpty())
        }
        val out = LinkedHashMap<String, FileBackup>()
        for (rel in candidates) {
            if (rel.isBlank()) continue
            val f = runCatching { ws.resolve(rel) }.getOrNull() ?: continue
            val key = runCatching { ws.rel(f) }.getOrNull() ?: continue
            if (key == "." || key == ".git" || key.startsWith(".git/") || key.startsWith(".git\\")) continue
            if (key in already || key in out || f.isDirectory) continue
            if (!f.isFile && f.exists()) continue
            out[key] = FileBackup(f.path, f.isFile, if (f.isFile) runCatching { f.readBytes() }.getOrNull() else null)
        }
        return out.map { it.key to it.value }
    }

    private suspend fun runTurn(sessionId: String, userText: String, attachments: List<Attachment>, plan: Boolean = false, insertUser: Boolean = true, turnId: String = "") {
        checkStop(turnId)
        val now = System.currentTimeMillis()
        val session = db.sessions().get(sessionId) ?: return finishLive(sessionId, "Session not found", turnId)
        val project = db.projects().get(session.projectId) ?: return finishLive(sessionId, "Project not found", turnId)
        val runId = UUID.randomUUID().toString()
        // A steered message is already stored, so we only insert for a normal send.
        var userMessageId = 0L
        if (insertUser) {
            val firstTurn = db.messages().list(sessionId).none { it.role == "user" }
            userMessageId = db.messages().insert(MessageEntity(sessionId = sessionId, role = "user", text = userText, runId = runId, createdAt = now,
                attachmentsJson = AttachmentCodec.encode(attachments)))
            if (firstTurn && session.kind != "task") db.sessions().rename(sessionId, titleFrom(userText.ifBlank { attachments.firstOrNull()?.name ?: "Files" }), now)
            else db.sessions().touch(sessionId, now)
        } else {
            userMessageId = db.messages().list(sessionId).lastOrNull { it.role == "user" }?.id ?: 0L
        }

        val s = settings.state.value
        val candidates = router.candidatesFor(session)
        var run = RunEntity(runId, sessionId, project.id, userText.ifBlank { "Attached files" }.take(80), "running", now, model = candidates.firstOrNull()?.model)
        db.runs().upsert(run)
        com.inyogeshwar.agentmt.diag.AppLog.info("agent", "Run started in ${project.name} · ${candidates.firstOrNull()?.model ?: "no model"}")
        set(sessionId) { it.copy(runId = runId) }

        if (s.agentEngineMode == "opencode" && openCodeHandler != null) {
            turnIds[sessionId] = turnId
            runCatching {
                openCodeHandler!!.runTurn(
                    sessionId = sessionId,
                    runId = runId,
                    projectPath = project.path,
                    userText = userText,
                    providerId = session.providerId ?: s.defaultProviderId,
                    modelId = session.modelId ?: s.defaultModelId,
                    plan = plan,
                    effort = s.effort,
                    updateLive = { f -> set(sessionId, f) },
                    requestApproval = { pending ->
                        val ans = CompletableDeferred<ApprovalAnswer>()
                        waiters[pending.id] = ans
                        set(sessionId) { it.copy(approval = pending) }
                        try { ans.await() } finally { waiters.remove(pending.id) }
                    },
                    checkStopped = { checkStop(turnId) },
                )
            }.onSuccess {
                db.runs().upsert(run.copy(status = "succeeded", endedAt = System.currentTimeMillis()))
                runCatching { onTurnDone() }
                finishLive(sessionId, null, turnId)
            }.onFailure { e ->
                if (e is CancellationException) {
                    withContext(NonCancellable) {
                        val partial = _live.value[sessionId]?.streamingText.orEmpty()
                        if (partial.isNotBlank()) db.messages().insert(
                            MessageEntity(sessionId = sessionId, role = "assistant", runId = runId,
                                text = "$partial\n\n_(stopped)_", createdAt = System.currentTimeMillis())
                        )
                        db.runs().upsert(run.copy(status = "cancelled", endedAt = System.currentTimeMillis()))
                        finishLive(sessionId, null, turnId, notice = STOPPED_NOTICE)
                    }
                } else {
                    val msg = com.inyogeshwar.agentmt.data.secure.Secrets.redact(e.message, vault) ?: e.javaClass.simpleName
                    db.runs().upsert(run.copy(status = "failed", endedAt = System.currentTimeMillis(), error = msg))
                    finishLive(sessionId, msg, turnId)
                }
            }
            return
        }

        if (candidates.isEmpty()) {
            db.runs().upsert(run.copy(status = "failed", endedAt = System.currentTimeMillis(), error = "No model selected"))
            return finishLive(sessionId, "Add a provider and pick a model first. Open Settings → Providers.", turnId)
        }

        val rootDir = File(project.path)
        if (!rootDir.isDirectory || !rootDir.canRead()) {
            db.runs().upsert(run.copy(status = "failed", endedAt = System.currentTimeMillis(), error = "Folder not accessible"))
            return finishLive(sessionId, "Can't open ${project.path}. Grant All files access in Settings → Storage, or pick another folder.", turnId)
        }
        val ws = Workspace(rootDir)
        skills.setProject(ws.root)
        val ctx = ToolContext(
            ws, skills, sessionId,
            onTodos = { json -> db.sessions().setTodos(sessionId, json) },
            onAsk = { question, options ->
                val pending = PendingQuestion(UUID.randomUUID().toString(), question, options)
                val answer = CompletableDeferred<String?>()
                questionWaiters[pending.id] = answer
                set(sessionId) { it.copy(question = pending) }
                try {
                    answer.await()
                } finally {
                    questionWaiters.remove(pending.id)
                    set(sessionId) { it.copy(question = null) }
                }
            },
            onProgress = { lt -> set(sessionId) { it.copy(liveTool = lt.copy(outputTail = com.inyogeshwar.agentmt.agent.secrets.SecretGuard.mask(lt.outputTail, vault).orEmpty())) } },
        )

        // Everything below is independent; run it together so the request goes out sooner.
        val recentRows = db.messages().recent(sessionId, 40)
        val recentUser = recentRows.filter { it.role == "user" }.takeLast(2).joinToString("\n") { it.text }.ifBlank { userText }
        val usedTools = recentRows.mapNotNull { it.toolName }.toSet()
        val smallTalk = !plan && session.kind != "task" && attachments.isEmpty() && ToolGate.isSmallTalk(userText) &&
            recentRows.none { it.role == "tool" && it.createdAt > now - 10 * 60_000 }
        val (mcpTools, mcpNote) = if (smallTalk) emptyList<Tool>() to null else loadMcpTools(project.id)
        val all = (builtinTools + extraTools + dynamicTools() + mcpTools).let { a -> if (plan) a.filter { it.name in PLAN_TOOLS } else a }
        val keep = if (smallTalk) emptySet() else {
            val gated = ToolGate.select(all.map { it.name }, recentUser, usedTools, browserAlways())
            // Every MCP tool of every connected server is expensive: offer only the servers this turn needs. A handful of
            // MCP tools costs little, so then all stay (the user should not have to name a server to use it).
            if (gated.count { it.startsWith("mcp__") } <= SMALL_MCP_TOOLS) gated.toSet()
            else PromptBudget.filterMcpTools(gated, PromptBudget.mcpServersToKeep(gated, recentUser, usedTools)).toSet()
        }
        val tools = all.filter { it.name in keep }
        val browserOn = tools.any { it.name in ToolGate.BROWSER }
        val byName = all.associateBy { it.name }
        val allowedSkills = session.skills.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val taskNote = if (session.kind == "task") buildString {
            append("\n# Current task\nTitle: ${session.title}\nStatus: ${session.status}\n")
            if (session.instructions.isNotBlank()) append("Task instructions:\n${session.instructions}\n")
            append("Track progress with update_todos: break the work into steps, keep exactly one in_progress, mark steps done as you finish them.")
        } else ""
        val wasPlan = lastPlanMode[sessionId] == true
        lastPlanMode[sessionId] = plan
        val planNote = when {
            plan -> PLAN_ENTER
            wasPlan -> PLAN_LEAVE
            else -> ""
        }
        val custom = if (s.customInstructionsOn) s.customInstructions else ""
        val system = if (smallTalk) SystemPrompt.lite(project.name, custom, s.userName.trim()) else withContext(Dispatchers.IO) {
            // Installed skills stay discoverable (load_skill says they are listed here), as one short line each.
            val skillNote = PromptBudget.skillNote(skills.all().filter { it.name !in s.disabledSkills && (allowedSkills.isEmpty() || it.name in allowedSkills) })
            SystemPrompt.build(ws, project.name, custom,
                skillNote + (mcpNote ?: "") + runCatching { envNote(browserOn, ToolGate.wantsPhone(recentUser)) }.getOrDefault("") + taskNote + planNote, browserOn)
        }
        val routeLog = StringBuilder()
        fun logRoute(line: String) { routeLog.append(java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())).append("  ").append(line).append('\n') }
        val changed = LinkedHashSet<String>()
        val turnBackups = LinkedHashMap<String, FileBackup>()
        var editsCommitted = false
        fun commitEdits() {
            if (editsCommitted || turnBackups.isEmpty()) return
            editsCommitted = true
            val label = titleFrom(userText.ifBlank { "edit" }).ifBlank { "edit" }.take(48)
            recordUndo(sessionId, EditCheckpoint(label, System.currentTimeMillis(), turnBackups.values.toList(), messageId = userMessageId))
        }

        try {
            var step = 0
            var finalPrompt: String? = null
            val recentCalls = ArrayDeque<String>()
            var hitLimit = false
            while (true) {
                checkStop(turnId)
                val finalOnly = finalPrompt != null
                step++
                set(sessionId) { it.copy(step = step, streamingText = "", reasoning = "", activeTool = null, liveTool = null) }
                var rows = db.messages().list(sessionId)
                if (compactIfNeeded(sessionId, rows, candidates, compactLimitTokens(s.compactAtTokens, candidates) * 4L)) {
                    set(sessionId) { it.copy(notice = "Context compacted. Earlier steps were summarized; your chat history stays here.") }
                    rows = db.messages().list(sessionId)
                }
                val history = buildHistory(rows) { m, binary -> materialize(AttachmentCodec.decode(m.attachmentsJson), binary) }.toMutableList()
                finalPrompt?.let { history += ChatMsg("user", it) }
                val needsVision = history.any { it.parts.isNotEmpty() }
                val stepTools = if (finalOnly) emptyList() else tools
                val text = StringBuilder(); var calls: List<ToolCall> = emptyList()
                var stepIn = 0L; var stepOut = 0L; var stepCached = 0L
                var lastEmit = 0L
                val reasoningBuf = StringBuilder(); var lastReasonEmit = 0L
                val served = try { router.stream(candidates, LlmRequest("", system, history, stepTools.map { it.spec() }, reasoning = s.effort), needsVision,
                    onNote = { note -> logRoute(note); set(sessionId) { it.copy(notice = note) } },
                ) { ev ->
                    when (ev) {
                        is LlmEvent.Text -> {
                            text.append(ev.delta)
                            val t = System.currentTimeMillis()
                            if (t - lastEmit > 60) { lastEmit = t; set(sessionId) { it.copy(streamingText = text.toString()) } }
                        }
                        is LlmEvent.Reasoning -> {
                            reasoningBuf.append(ev.delta)
                            if (reasoningBuf.length > 8000) reasoningBuf.delete(0, reasoningBuf.length - 4000)
                            val t = System.currentTimeMillis()
                            if (t - lastReasonEmit > 65) { lastReasonEmit = t; val r = reasoningBuf.takeLast(4000).toString(); set(sessionId) { it.copy(reasoning = r) } }
                        }
                        is LlmEvent.ToolCalls -> calls = ev.calls
                        is LlmEvent.Usage -> { run = run.copy(inputTokens = run.inputTokens + ev.input, outputTokens = run.outputTokens + ev.output); stepIn += ev.input; stepOut += ev.output; stepCached += ev.cached }
                        is LlmEvent.Finish -> Unit
                    }
                } } catch (e: com.inyogeshwar.agentmt.agent.routing.NoRouteException) {
                    val em = e.message.orEmpty()
                    val multimodalErr = text.isEmpty() && needsVision && (
                        em.contains("multimodal", true) ||
                            em.contains("does not support image", true) ||
                            em.contains("image input", true) ||
                            em.contains("vision is not enabled", true) ||
                            em.contains("image_url", true)
                        )
                    if (multimodalErr) {
                        logRoute("model rejected images → stripping image parts and retrying step $step")
                        set(sessionId) { it.copy(notice = "This model doesn't support images — skipped image attachments and replied with text.") }
                        val stripped = history.map { m ->
                            val imgCount = m.parts.count { it is com.inyogeshwar.agentmt.agent.llm.Part.Image }
                            if (imgCount == 0) m else m.copy(
                                text = (m.text + "\n[Note: $imgCount image attachment(s) omitted because this model is text-only. Switch to a vision model to view images.]").trim(),
                                parts = m.parts.filterNot { it is com.inyogeshwar.agentmt.agent.llm.Part.Image },
                            )
                        }
                        router.stream(candidates, LlmRequest("", system, stripped, stepTools.map { it.spec() }, reasoning = s.effort),
                            stripped.any { it.parts.isNotEmpty() }, onNote = { note -> logRoute(note) }) { ev ->
                            when (ev) {
                                is LlmEvent.Text -> {
                                    text.append(ev.delta)
                                    val t = System.currentTimeMillis()
                                    if (t - lastEmit > 50) { lastEmit = t; set(sessionId) { it.copy(streamingText = text.toString()) } }
                                }
                                is LlmEvent.Reasoning -> {
                                    reasoningBuf.append(ev.delta)
                                    if (reasoningBuf.length > 8000) reasoningBuf.delete(0, reasoningBuf.length - 4000)
                                    val t = System.currentTimeMillis()
                                    if (t - lastReasonEmit > 65) { lastReasonEmit = t; val r = reasoningBuf.takeLast(4000).toString(); set(sessionId) { it.copy(reasoning = r) } }
                                }
                                is LlmEvent.ToolCalls -> calls = ev.calls
                                is LlmEvent.Usage -> { run = run.copy(inputTokens = run.inputTokens + ev.input, outputTokens = run.outputTokens + ev.output); stepIn += ev.input; stepOut += ev.output; stepCached += ev.cached }
                                is LlmEvent.Finish -> Unit
                            }
                        }
                    } else if (text.isEmpty() && em.contains("context too long") &&
                        compactIfNeeded(sessionId, db.messages().list(sessionId), candidates, s.compactAtTokens * 2L)) {
                        logRoute("context too long → compacted, retrying step $step")
                        set(sessionId) { it.copy(notice = "Context compacted. Retrying…") }
                        val rows2 = db.messages().list(sessionId)
                        val h2 = buildHistory(rows2) { m, binary -> materialize(AttachmentCodec.decode(m.attachmentsJson), binary) }.toMutableList()
                        finalPrompt?.let { h2 += ChatMsg("user", it) }
                        router.stream(candidates, LlmRequest("", system, h2, stepTools.map { it.spec() }, reasoning = s.effort), h2.any { it.parts.isNotEmpty() },
                            onNote = { note -> logRoute(note) }) { ev ->
                            when (ev) {
                                is LlmEvent.Text -> {
                                    text.append(ev.delta)
                                    val t = System.currentTimeMillis()
                                    if (t - lastEmit > 50) { lastEmit = t; set(sessionId) { it.copy(streamingText = text.toString()) } }
                                }
                                is LlmEvent.Reasoning -> Unit
                                is LlmEvent.ToolCalls -> calls = ev.calls
                                is LlmEvent.Usage -> { run = run.copy(inputTokens = run.inputTokens + ev.input, outputTokens = run.outputTokens + ev.output); stepIn += ev.input; stepOut += ev.output; stepCached += ev.cached }
                                is LlmEvent.Finish -> Unit
                            }
                        }
                    } else throw e
                }
                logRoute("step $step served by ${served.display}")
                set(sessionId) { it.copy(servedBy = served.display) }
                run = run.copy(model = served.model, routeLog = routeLog.toString())
                db.messages().insert(MessageEntity(
                    sessionId = sessionId, role = "assistant", text = text.toString(), runId = runId, routeNote = served.display,
                    inputTokens = stepIn, outputTokens = stepOut, cachedTokens = stepCached, model = served.model,
                    toolCallsJson = if (calls.isEmpty()) null else JSONArray().apply {
                        calls.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("arguments", it.arguments)) }
                    }.toString(),
                    createdAt = System.currentTimeMillis(),
                ))
                set(sessionId) { it.copy(streamingText = "") }
                run = run.copy(steps = step)
                db.runs().upsert(run)
                if (calls.isEmpty() || finalOnly) break

                var loopStopped = false
                for (call in calls) {
                    val tool = byName[call.name]
                    val args = runCatching { JSONObject(call.arguments) }.getOrNull()
                    if (tool == null || args == null) {
                        insertTool(sessionId, runId, call, if (tool == null) "Unknown tool ${call.name}" else "Arguments were not valid JSON", "error")
                        continue
                    }
                    val target = tool.target(args)
                    val env = tool.environment(args)
                    val (decision, _) = PermissionEngine.decide(tool.name, tool.kind, target, settings.state.value.approvalMode, db.rules().list(), env)
                    val allowed = when (decision) {
                        Decision.Allow -> true
                        Decision.Deny -> false
                        Decision.Ask -> {
                            val pa = PendingApproval(UUID.randomUUID().toString(), tool.name, tool.kind, tool.summary(args), target,
                                runCatching { tool.preview(args, ctx) }.getOrNull())
                            val d = CompletableDeferred<ApprovalAnswer>()
                            waiters[pa.id] = d
                            db.runs().upsert(run.copy(status = "waiting"))
                            set(sessionId) { it.copy(approval = pa) }
                            val ans = d.await()
                            set(sessionId) { it.copy(approval = null) }
                            db.runs().upsert(run.copy(status = "running"))
                            if (ans == ApprovalAnswer.Always) db.rules().insert(RuleEntity(
                                tool = tool.name, pattern = PermissionEngine.exact(target), action = "allow",
                                sortOrder = db.rules().maxOrder() + 1, createdAt = System.currentTimeMillis(), env = env))
                            ans != ApprovalAnswer.Deny
                        }
                    }
                    if (!allowed) {
                        insertTool(sessionId, runId, call, "The user denied this ${tool.name} call. Do not retry it; continue another way or ask the user.", "denied")
                        continue
                    }
                    checkStop(turnId)
                    set(sessionId) { it.copy(activeTool = tool.summary(args), liveTool = null) }
                    val beforeEdits = captureBefore(ws, tool, args, turnBackups)
                    val result = try { tool.run(com.inyogeshwar.agentmt.agent.secrets.SecretGuard.resolveArgs(args, vault), ctx) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        com.inyogeshwar.agentmt.agent.tools.ToolResult("Error: ${e.message ?: e.javaClass.simpleName}", true)
                    } finally {
                        set(sessionId) { it.copy(liveTool = null) }
                    }
                    result.changedPath?.let { changed += it }
                    if (!result.isError && result.changedPath != null) beforeEdits.forEach { (p, b) -> turnBackups.putIfAbsent(p, b) }
                    var suffix = ""
                    if (call.name != "update_todos" && call.name != "ask_user") {
                        val fingerprint = call.name + "\u0000" + call.arguments + "\u0000" + result.text.hashCode()
                        recentCalls.addLast(fingerprint)
                        while (recentCalls.size > 30) recentCalls.removeFirst()
                        val window = recentCalls.toList().takeLast(12)
                        val repeats = window.count { it == fingerprint }
                        val loopStop = repeats >= 6 || alternatingCalls(window, 8)
                        val loopWarn = !loopStop && (repeats >= 3 || alternatingCalls(window, 6))
                        suffix = when { loopStop -> LOOP_STOP_NOTE; loopWarn -> LOOP_WARNING; else -> "" }
                        if (loopStop) loopStopped = true
                    }
                    insertTool(sessionId, runId, call, result.text + suffix, if (result.isError) "error" else "ok")
                    result.echo?.let { answer ->
                        db.messages().insert(MessageEntity(sessionId = sessionId, role = "user", text = answer, runId = runId,
                            createdAt = System.currentTimeMillis()))
                    }
                    run = run.copy(toolCalls = run.toolCalls + 1, changedFiles = changed.joinToString("\n"))
                    db.runs().upsert(run)
                }
                if (loopStopped) { finalPrompt = LOOP_STOP_PROMPT; continue }
                if (step >= stepLimit(s)) { hitLimit = true; finalPrompt = MAX_STEPS_PROMPT; continue }
            }
            commitEdits()
            db.runs().upsert(run.copy(status = "succeeded", endedAt = System.currentTimeMillis(), changedFiles = changed.joinToString("\n"), routeLog = routeLog.toString()))
            finishLive(sessionId, null, turnId)
            val auto = s.autoContinue && hitLimit && (autoCounts[sessionId] ?: 0) < 3
            if (auto) {
                val n = (autoCounts[sessionId] ?: 0) + 1
                autoCounts[sessionId] = n
                set(sessionId) { it.copy(notice = "Step limit reached — continuing automatically ($n/3).") }
                startTurn(sessionId, CONTINUE_TEXT, emptyList(), plan, insertUser = false)
            } else {
                autoCounts.remove(sessionId)
                runCatching { onTurnDone() }
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                commitEdits()
                val partial = _live.value[sessionId]?.streamingText.orEmpty()
                if (partial.isNotBlank()) db.messages().insert(MessageEntity(sessionId = sessionId, role = "assistant", runId = runId,
                    text = "${com.inyogeshwar.agentmt.data.secure.Secrets.redact(partial, vault).orEmpty()}\n\n_(stopped)_", createdAt = System.currentTimeMillis()))
                db.runs().upsert(run.copy(status = "cancelled", endedAt = System.currentTimeMillis(), changedFiles = changed.joinToString("\n"), routeLog = routeLog.toString()))
                finishLive(sessionId, null, turnId, notice = STOPPED_NOTICE)
            }
        } catch (e: Exception) {
            if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
                withContext(NonCancellable) {
                    commitEdits()
                    val partial = _live.value[sessionId]?.streamingText.orEmpty()
                    if (partial.isNotBlank()) db.messages().insert(MessageEntity(sessionId = sessionId, role = "assistant", runId = runId,
                        text = "${com.inyogeshwar.agentmt.data.secure.Secrets.redact(partial, vault).orEmpty()}\n\n_(stopped)_", createdAt = System.currentTimeMillis()))
                    db.runs().upsert(run.copy(status = "cancelled", endedAt = System.currentTimeMillis(), changedFiles = changed.joinToString("\n"), routeLog = routeLog.toString()))
                    finishLive(sessionId, null, turnId, notice = STOPPED_NOTICE)
                }
                return
            }
            val msg = when (e) {
                is MidStreamException -> "Stopped mid-stream (${e.failure.label}). Send a message or tap Continue."
                else -> com.inyogeshwar.agentmt.data.secure.Secrets.redact(e.message, vault) ?: e.javaClass.simpleName
            }
            withContext(NonCancellable) {
                commitEdits()
                val partial = _live.value[sessionId]?.streamingText.orEmpty()
                if (partial.isNotBlank()) db.messages().insert(MessageEntity(sessionId = sessionId, role = "assistant", runId = runId,
                    text = "${com.inyogeshwar.agentmt.data.secure.Secrets.redact(partial, vault).orEmpty()}\n\n_(interrupted)_", createdAt = System.currentTimeMillis()))
            }
            logRoute("failed: ${msg.take(200)}")
            com.inyogeshwar.agentmt.diag.AppLog.error("agent", "Run failed: ${msg.take(300)}")
            db.runs().upsert(run.copy(status = "failed", endedAt = System.currentTimeMillis(), error = msg, changedFiles = changed.joinToString("\n"), routeLog = routeLog.toString()))
            finishLive(sessionId, msg, turnId)
        }
    }

    /**
     * When the transcript since the last summary is longer than [budgetChars], asks the model for a summary of the older
     * part and stores it as a "summary" row. Rows stay in the database, so the chat keeps showing everything.
     */
    private suspend fun compactIfNeeded(sessionId: String, rows: List<MessageEntity>, candidates: List<com.inyogeshwar.agentmt.agent.routing.Candidate>, budgetChars: Long): Boolean {
        val cut = compactionCut(rows, budgetChars) ?: return false
        val prev = rows.lastOrNull { it.role == "summary" }
        val from = prev?.toolCallId?.toLongOrNull() ?: Long.MIN_VALUE
        val old = rows.filter { it.role != "summary" && it.id >= from && it.id < cut }
        if (old.isEmpty()) return false
        val transcript = buildString {
            prev?.let { append("Earlier summary:\n").append(it.text).append("\n\n") }
            old.forEach { m -> when (m.role) {
                "user" -> append("USER: ").append(m.text.take(6000)).append('\n')
                "assistant" -> { if (m.text.isNotBlank()) append("ASSISTANT: ").append(m.text.take(4000)).append('\n')
                    m.toolCallsJson?.let { append("TOOL CALLS: ").append(it.take(1500)).append('\n') } }
                "tool" -> append("TOOL ${m.toolName} (${m.status}): ").append(m.text.take(1500)).append('\n')
            } }
        }.takeLast(400_000)
        val out = StringBuilder()
        runCatching {
            router.stream(candidates, LlmRequest("", COMPACT_PROMPT, listOf(ChatMsg("user", transcript)), emptyList(), reasoning = "auto"), false,
                onNote = {}) { ev -> if (ev is LlmEvent.Text) out.append(ev.delta) }
        }.onFailure { return false }
        if (out.isBlank()) return false
        db.messages().insert(MessageEntity(sessionId = sessionId, role = "summary", text = out.toString().trim(), toolCallId = cut.toString(),
            createdAt = System.currentTimeMillis()))
        return true
    }

    /**
     * The user's "Compact" action: summarizes everything but the most recent part of the chat now, whatever its size.
     * Returns false when there is too little to compact or no model answered.
     */
    suspend fun compactNow(sessionId: String): Boolean {
        if (isRunning(sessionId)) return false
        val session = db.sessions().get(sessionId) ?: return false
        val rows = db.messages().list(sessionId)
        val size = sizeSinceSummary(rows)
        if (size < 2_000) return false
        set(sessionId) { it.copy(notice = "Compacting…") }
        val ok = compactIfNeeded(sessionId, rows, router.candidatesFor(session), size / 2)
        set(sessionId) { it.copy(notice = if (ok) "Context compacted. Earlier messages were summarized; the chat still shows everything." else "Nothing to compact") }
        return ok
    }

    private suspend fun insertTool(sessionId: String, runId: String, call: ToolCall, text: String, status: String) {
        val safe = com.inyogeshwar.agentmt.agent.secrets.SecretGuard.mask(text, vault).orEmpty()
        val line = "${call.name} → $status · " + safe.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(160)
        if (status == "error") com.inyogeshwar.agentmt.diag.AppLog.warn("tool", line) else com.inyogeshwar.agentmt.diag.AppLog.info("tool", line)
        db.messages().insert(MessageEntity(sessionId = sessionId, role = "tool", text = safe, toolCallId = call.id, toolName = call.name,
            toolArgs = call.arguments, status = status, runId = runId, createdAt = System.currentTimeMillis()))
    }

    private fun finishLive(sessionId: String, error: String?, turnId: String = "", notice: String? = null) {
        if (turnId.isNotBlank() && turnIds[sessionId] != turnId) return
        set(sessionId) { LiveTurn(running = false, error = error, notice = notice) }
        jobs.remove(sessionId)
        onRunningCountChanged(runningCount())
        if (!anyRunning()) onIdle()
    }

    private suspend fun loadMcpTools(projectId: String): Pair<List<Tool>, String?> = kotlinx.coroutines.coroutineScope {
        val disabledPlugins = db.plugins().all().filter { !it.enabled }.map { it.id }.toSet()
        val servers = db.mcp().enabled().filter { (it.projectId == null || it.projectId == projectId) && it.pluginId !in disabledPlugins }
        if (servers.isEmpty()) return@coroutineScope emptyList<Tool>() to null
        val now = System.currentTimeMillis()
        val results = servers.map { srv ->
            async(Dispatchers.IO) {
                val cacheKey = srv.url + "\u0000" + srv.name
                val cached = mcpCache[srv.id]?.takeIf { it.key == cacheKey }
                if (cached != null && now - cached.at < MCP_CACHE_MS) return@async srv.name to cached.tools
                // A server that just failed is not retried every turn: use its last tools if any, and retry later.
                val recentFail = mcpFailCache[srv.id]?.takeIf { it.key == cacheKey }
                if (recentFail != null && now - recentFail.at < MCP_FAIL_CACHE_MS) return@async srv.name to cached?.tools
                runCatching {
                    kotlinx.coroutines.withTimeout(MCP_LIST_TIMEOUT_MS) {
                        val hdrs = runCatching {
                            val o = JSONObject(vault.get("mcp:${srv.id}:headers") ?: "{}")
                            (0 until o.length()).associate { o.names()!!.getString(it) to o.getString(o.names()!!.getString(it)) }
                        }.getOrDefault(emptyMap())
                        val isGitHub = srv.id == "github" || srv.url.trim().startsWith("https://api.githubcopilot.com/mcp", ignoreCase = true)
                        val token = (if (isGitHub) vault.get("github") else null)
                            ?.takeIf { it.isNotBlank() }
                            ?: vault.get("mcp:${srv.id}")
                            ?: oauthToken(srv.url)
                        val c = McpClient(srv.url, token, hdrs)
                        val slug = srv.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(20).ifEmpty { "srv" }
                        val list: List<Tool> = c.listTools().map { McpTool(slug, srv.name, it, c) }
                        mcpCache[srv.id] = McpCacheEntry(cacheKey, list, System.currentTimeMillis())
                        mcpFailCache.remove(srv.id)
                        if (srv.lastStatus != "ok") db.mcp().upsert(srv.copy(lastStatus = "ok"))
                        list
                    }
                }.fold(
                    onSuccess = { srv.name to it },
                    onFailure = { e ->
                        if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                        mcpFailCache[srv.id] = McpFailEntry(cacheKey, System.currentTimeMillis())
                        val status = (e.message ?: "error").take(120)
                        if (srv.lastStatus != status) db.mcp().upsert(srv.copy(lastStatus = status))
                        // Keep the last known tools so a transient outage does not strip them from this turn.
                        srv.name to cached?.tools
                    },
                )
            }
        }.awaitAll()
        val failed = results.filter { it.second == null }.map { it.first }
        val note = if (failed.isEmpty()) null else "\n# MCP\nThese MCP servers could not be reached this turn: ${failed.joinToString()}."
        results.flatMap { it.second.orEmpty() } to note
    }

    companion object {
        private const val MAX_UNDO = 20
        const val STOPPED_NOTICE = "Stopped. Send a message or tap Continue."
        private const val MCP_CACHE_MS = 10 * 60_000L
        private const val MCP_LIST_TIMEOUT_MS = 6_000L
        /** After a failed tools/list, skip that server briefly instead of waiting on it every turn. */
        private const val MCP_FAIL_CACHE_MS = 90_000L
        /** Older tool results keep at most this many characters in the history sent to the model. */
        private const val OLD_TOOL_LIMIT = 1_500
        /** Up to this many MCP tools are always offered; above it only the servers a turn needs. */
        private const val SMALL_MCP_TOOLS = 10
        /** Strict allow-list in Plan mode: read-only tools plus chat helpers. No edits, commands, MCP or cloud writes. */
        private val PLAN_TOOLS = setOf(
            "list_dir", "read_file", "glob", "grep", "diagnostics", "installed_tools",
            "load_skill", "update_todos", "ask_user", "browser_read", "web_fetch", "web_search"
        )
        const val PLAN_ENTER = "<system-reminder>\nYou are in Plan mode. Discuss the plan with the user directly in the conversation. " +
            "Do not create or update plan files unless the user explicitly asks; when they do, write them only in .agentmt/plans/. " +
            "Do not modify any other files, run commands, call MCP tools, use cloud tools, or ask a subagent to do so. " +
            "You remain in Plan mode until the user switches agents. If the user asks you to implement changes, do not do so — " +
            "tell them to switch to Build mode.\n</system-reminder>"
        const val PLAN_LEAVE = "<system-reminder>\nYou are NO LONGER in Plan mode. The previous Plan restrictions no longer apply. " +
            "Any Plan mode instructions from earlier in this conversation are no longer active.\n</system-reminder>"
        private val lastPlanMode = java.util.Collections.synchronizedMap(HashMap<String, Boolean>())

        /** Auto-continues already used per session; reset on real user input. */
        private val autoCounts = java.util.Collections.synchronizedMap(HashMap<String, Int>())

        const val CONTINUE_TEXT = "Continue."
        const val LOOP_WARNING = "\n\n[System] You are repeating the same tool call with the same arguments and result. Change approach: use a different tool, different arguments, or explain what is blocking you. Do not repeat this call."
        const val LOOP_STOP_NOTE = "\n\n[System] This tool call has been repeated too many times. Stop calling tools and answer with what you have: what you tried, what failed, and what the user should do next."
        const val LOOP_STOP_PROMPT = "You are repeating the same tool calls without progress. Tools are now disabled. Reply to the user without calling tools: state what you tried, the exact blocker or error, what is done, and the smallest next step the user or a fresh run should take. Do not pretend the task succeeded."
        const val MAX_STEPS_PROMPT = "You reached the step limit for this turn. Tools are now disabled. Reply without calling tools: summarize what you completed, which files changed, what you verified, and exactly what remains. Be honest about anything you could not run or confirm; the user can send Continue to resume."
        const val COMPACT_PROMPT = "You compress the history of a coding agent's session so it can continue without the full transcript. " +
            "Write a dense summary: the user's goal and every requirement they gave, decisions made, files created or changed (paths), " +
            "commands run and their important results or errors, what is done, what is in progress, and the exact next steps. " +
            "Keep names, paths, versions, URLs and error messages verbatim. No preamble."

        /** Rough size of what will be sent: rows after the last summary. */
        fun sizeSinceSummary(rows: List<MessageEntity>): Long {
            val from = rows.lastOrNull { it.role == "summary" }?.toolCallId?.toLongOrNull() ?: Long.MIN_VALUE
            return rows.filter { it.role != "summary" && it.id >= from }.sumOf { (it.text.length + (it.toolCallsJson?.length ?: 0)).toLong() }
        }

        /**
         * Id of the first row to keep verbatim when compacting, or null when no compaction is needed. The kept tail starts at a
         * user or assistant row (never between a tool call and its result) and is at most a third of the budget.
         */
        fun compactionCut(rows: List<MessageEntity>, budgetChars: Long): Long? {
            if (sizeSinceSummary(rows) <= budgetChars) return null
            val from = rows.lastOrNull { it.role == "summary" }?.toolCallId?.toLongOrNull() ?: Long.MIN_VALUE
            val live = rows.filter { it.role != "summary" && it.id >= from }
            var tail = 0L; var cut: Long? = null
            for (i in live.indices.reversed()) {
                tail += live[i].text.length + (live[i].toolCallsJson?.length ?: 0)
                if (tail > budgetChars / 3) break
                if (live[i].role != "tool" && i > 0) cut = live[i].id
            }
            return cut ?: live.lastOrNull { it.role != "tool" && it.id != live.first().id }?.id
        }

        /** True when the last [size] calls alternate between exactly two fingerprints, e.g. A B A B A B. */
        fun alternatingCalls(history: List<String>, size: Int): Boolean {
            if (history.size < size) return false
            val w = history.takeLast(size)
            if (w[0] == w[1]) return false
            return w.indices.all { w[it] == w[it and 1] }
        }

        fun titleFrom(text: String): String {
            val line = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim()
            return if (line.length <= 48) line.ifEmpty { "New chat" } else line.take(46).substringBeforeLast(' ') + "…"
        }

        /** Rebuilds the provider-neutral transcript. Older tool outputs are trimmed to keep context small. */
        fun buildHistory(
            rows: List<MessageEntity>,
            materialize: (MessageEntity, Boolean) -> Pair<String, List<Part>> = { _, _ -> "" to emptyList() },
        ): List<ChatMsg> {
            val out = ArrayList<ChatMsg>()
            val summary = rows.lastOrNull { it.role == "summary" }
            @Suppress("NAME_SHADOWING")
            val rows = if (summary == null) rows else {
                val keep = summary.toolCallId?.toLongOrNull() ?: Long.MIN_VALUE
                out += ChatMsg("user", "[Summary of the earlier part of this session, written when the context was compacted]\n" + summary.text)
                rows.filter { it.role != "summary" && it.id >= keep }.let { tail ->
                    // A kept tail that opens with the assistant still reads fine after the summary; nothing else to fix.
                    tail
                }
            }
            val cutoff = rows.size - 12
            // Only the two most recent user messages resend images/PDFs; older ones become a short note.
            val binaryFrom = rows.withIndex().filter { it.value.role == "user" && it.value.attachmentsJson != null }.map { it.index }.takeLast(2).firstOrNull() ?: Int.MAX_VALUE
            val answered = rows.filter { it.role == "tool" }.mapNotNull { it.toolCallId }.toSet()
            rows.forEachIndexed { i, m ->
                when (m.role) {
                    "user" -> if (m.attachmentsJson.isNullOrBlank()) out += ChatMsg("user", m.text) else {
                        val (extra, parts) = materialize(m, i >= binaryFrom)
                        out += ChatMsg("user", m.text + extra, parts)
                    }
                    "assistant" -> {
                        val calls = m.toolCallsJson?.let { j ->
                            val a = JSONArray(j); (0 until a.length()).map { a.getJSONObject(it) }
                                .map { ToolCall(it.getString("id"), it.getString("name"), it.optString("arguments", "{}")) }
                        }.orEmpty().filter { it.id in answered }
                        if (m.text.isNotBlank() || calls.isNotEmpty()) out += ChatMsg("assistant", m.text, toolCalls = calls)
                    }
                    "tool" -> {
                        // Old tool results only need to be recognizable: trimming them keeps long chats small.
                        val t = if (i < cutoff && m.text.length > OLD_TOOL_LIMIT) m.text.take(OLD_TOOL_LIMIT) + "\n… (trimmed)" else m.text
                        out += ChatMsg("tool", t, toolCallId = m.toolCallId, toolName = m.toolName, isError = m.status != "ok")
                    }
                }
            }
            return out
        }
    }
}
