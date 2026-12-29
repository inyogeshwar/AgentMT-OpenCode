package com.inyogeshwar.agentmt.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inyogeshwar.agentmt.agent.ApprovalAnswer
import com.inyogeshwar.agentmt.agent.LiveTurn
import com.inyogeshwar.agentmt.agent.attachments.Attachment
import com.inyogeshwar.agentmt.agent.attachments.Attachments
import com.inyogeshwar.agentmt.agent.modelList
import com.inyogeshwar.agentmt.agent.plugins.CommandStore
import com.inyogeshwar.agentmt.agent.plugins.SlashCommand
import com.inyogeshwar.agentmt.agent.routing.meta
import com.inyogeshwar.agentmt.data.db.RoutingProfileEntity
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.data.db.MessageEntity
import com.inyogeshwar.agentmt.data.db.ProjectEntity
import com.inyogeshwar.agentmt.data.db.ProviderEntity
import com.inyogeshwar.agentmt.data.db.SessionRow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray

/** A rendered transcript entry. */
sealed interface ChatItem {
    val key: String
    data class User(override val key: String, val text: String, val attachments: List<Attachment> = emptyList(), val messageId: Long = 0L) : ChatItem
    data class Assistant(override val key: String, val text: String, val routeNote: String? = null,
                         val usage: com.inyogeshwar.agentmt.agent.TokenUsage.Turn? = null) : ChatItem
    data class ToolStep(override val key: String, val name: String, val args: String, val output: String?, val status: String?,
                        val startedAt: Long = 0, val endedAt: Long = 0) : ChatItem
    /** Two or more tool steps in a row, shown as one collapsible "Worked 12s · 3 tool calls" row. */
    data class Activity(override val key: String, val steps: List<ToolStep>, val thoughts: Int = 0) : ChatItem {
        val durationMs: Long get() = (steps.maxOf { maxOf(it.endedAt, it.startedAt) } - steps.minOf { it.startedAt }).coerceAtLeast(0)
        val failed: Int get() = steps.count { it.status == "error" }
    }
    data class Compacted(override val key: String, val summary: String) : ChatItem
}

data class ModelChoice(
    val providerId: String,
    val providerName: String,
    val model: String,
    val alias: String? = null,
    val vision: Boolean? = null,
    val blocked: Boolean = false,
    val blockReason: String? = null,
) {
    val label get() = alias ?: model
    val free: Boolean
        get() = model.contains(":free", true) ||
            model.endsWith("-free", true) ||
            model.contains("(free)", true) ||
            providerName.contains("free", true)
}

class ChatViewModel(private val c: AppContainer, initialSessionId: String?, private val initialProjectId: String? = null) : ViewModel() {
    private val sessionId = MutableStateFlow(initialSessionId)
    val currentSessionId: StateFlow<String?> = sessionId

    /** Project for a chat that hasn't been created yet. */
    val draftProject = MutableStateFlow<ProjectEntity?>(null)
    val draftModel = MutableStateFlow<ModelChoice?>(null)

    init {
        viewModelScope.launch {
            if (initialSessionId == null) draftProject.value = lastOrDefault()
        }
    }

    private suspend fun lastOrDefault(): ProjectEntity {
        initialProjectId?.let { id -> c.db.projects().get(id)?.let { return it } }
        val recent = c.db.projects().observeAll().first().firstOrNull()
        return recent ?: c.defaultProject()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val session: StateFlow<SessionRow?> = sessionId.flatMapLatest { id -> if (id == null) flowOf(null) else c.db.sessions().observe(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val rows: StateFlow<List<MessageEntity>> = sessionId.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else c.db.messages().observe(id) }
        .distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // JSON + attachment decoding for the whole transcript runs off the main thread.
    val items: StateFlow<List<ChatItem>> = rows.map(::toItems).distinctUntilChanged().flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val liveFull: StateFlow<LiveTurn> = combine(sessionId, c.engine.live) { id, m -> id?.let { m[it] } ?: LiveTurn() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LiveTurn())

    /**
     * The turn's state without the growing text. streamingText / reasoning are reduced to "" or " " (has content),
     * so the screen only recomposes when something structural changes, not on every token.
     */
    val live: StateFlow<LiveTurn> = liveFull.map {
        it.copy(streamingText = if (it.streamingText.isEmpty()) "" else " ", reasoning = if (it.reasoning.isBlank()) "" else " ")
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, LiveTurn())

    /** The answer being streamed right now; collected only by the streaming row. */
    val streamText: StateFlow<String> = liveFull.map { it.streamingText }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    /** The model's live reasoning; collected only by the thinking box. */
    val reasoningText: StateFlow<String> = liveFull.map { it.reasoning }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    /** "Key saved to vault" banner for this chat. */
    val secretNotice: StateFlow<com.inyogeshwar.agentmt.agent.SecretNotice?> = combine(sessionId, c.engine.secretNotice) { id, n -> n?.takeIf { it.sessionId == id } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun undoSecret() = c.engine.undoSecretNotice()
    fun dismissSecret() = c.engine.dismissSecretNotice()

    /** Warms the connection to the current model's provider (called when the user starts typing). */
    fun prewarm() = c.engine.prewarm(sessionId.value, currentModel.value?.providerId)

    val providers: StateFlow<List<ProviderEntity>> = c.db.providers().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val projects: StateFlow<List<ProjectEntity>> = c.db.projects().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings = c.settings.state

    val profiles: StateFlow<List<RoutingProfileEntity>> = c.db.routing().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val draftProfile = MutableStateFlow<String?>(c.settings.state.value.defaultProfileId)

    /** Name of the routing profile in use, if any. */
    val currentProfile: StateFlow<RoutingProfileEntity?> = combine(session, draftProfile, profiles) { s, dp, list ->
        val id = if (s != null) s.profileId else dp
        list.firstOrNull { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val tags: StateFlow<List<String>> = sessionId.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else c.db.tags().observeFor("session", id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val allTags = c.db.tags().observeCounts().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val pending = MutableStateFlow<List<Attachment>>(emptyList())
    val attachError = MutableStateFlow<String?>(null)

    fun attach(uris: List<Uri>) {
        viewModelScope.launch {
            for (u in uris.take(25)) {
                runCatching { withContext(Dispatchers.IO) { Attachments.import(c.context, u) } }
                    .onSuccess { a -> pending.value = pending.value + a }
                    .onFailure { attachError.value = it.message ?: "Couldn't attach file" }
            }
        }
    }

    fun attachCameraFile(file: java.io.File) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    if (!file.exists() || file.length() == 0L) error("No photo captured")
                    Attachments.importFile(c.context, file, displayName = file.name.ifBlank { "camera.jpg" }, mimeHint = "image/jpeg").also {
                        runCatching { file.delete() }
                    }
                }
            }.onSuccess { a -> pending.value = pending.value + a }
                .onFailure { attachError.value = it.message ?: "Couldn't save camera photo" }
        }
    }

    /** The whole folder as one .zip attachment (skips .git, node_modules, build output…). */
    fun attachFolderAsZip(treeUri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val cr = c.context.contentResolver
                    val rootDocId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
                    val rootName = cr.query(android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId), arrayOf(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "folder"
                    fun walk(): Sequence<com.inyogeshwar.agentmt.agent.attachments.FolderZip.Entry> = sequence {
                        val queue = ArrayDeque<Pair<String, String>>().apply { add(rootDocId to "") }
                        while (queue.isNotEmpty()) {
                            val (parentId, prefix) = queue.removeFirst()
                            val rows = ArrayList<Triple<String, String, Pair<String, Long>>>()
                            cr.query(android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId),
                                arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME, android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE, android.provider.DocumentsContract.Document.COLUMN_SIZE),
                                null, null, null)?.use { cur ->
                                while (cur.moveToNext()) { val id = cur.getString(0); if (id != null) rows += Triple(id, cur.getString(1) ?: "", (cur.getString(2) ?: "") to (if (cur.isNull(3)) 0L else cur.getLong(3))) }
                            }
                            for ((id, name, ms) in rows) {
                                if (ms.first == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) { if (!com.inyogeshwar.agentmt.agent.attachments.FolderZip.skipDir(name)) queue.add(id to "$prefix$name/") }
                                else yield(com.inyogeshwar.agentmt.agent.attachments.FolderZip.Entry("$prefix$name", ms.second) {
                                    cr.openInputStream(android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, id)) ?: java.io.ByteArrayInputStream(ByteArray(0))
                                })
                            }
                        }
                    }
                    val safe = rootName.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(60).ifBlank { "folder" }
                    val rel = "attachments/${java.util.UUID.randomUUID().toString().take(8)}-$safe.zip"
                    val out = java.io.File(c.context.filesDir, rel).apply { parentFile?.mkdirs() }
                    val r = out.outputStream().buffered().use { com.inyogeshwar.agentmt.agent.attachments.FolderZip.write(it, safe, walk()) }
                    if (r.files == 0) { out.delete(); error("That folder has no files to pack.") }
                    if (r.skipped > 0) attachError.value = "Packed ${r.files} files; ${r.skipped} skipped to stay under 24 MB."
                    Attachment("$safe.zip", "application/zip", rel, out.length(), "binary")
                }
            }.onSuccess { a -> pending.value = (pending.value + a).take(25) }
                .onFailure { attachError.value = it.message ?: "Couldn't pack folder" }
        }
    }

    fun attachFolder(treeUri: Uri) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val cr = c.context.contentResolver
                    val rootDocId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
                    val queue = ArrayDeque<String>().apply { add(rootDocId) }
                    val skipDirs = setOf(".git", "node_modules", "build", ".gradle", "__pycache__", ".venv", "dist")
                    val collected = ArrayList<Uri>()
                    while (queue.isNotEmpty() && collected.size < 25) {
                        val parentId = queue.removeFirst()
                        val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
                        cr.query(
                            childrenUri,
                            arrayOf(
                                android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                                android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                                android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                                android.provider.DocumentsContract.Document.COLUMN_SIZE,
                            ),
                            null, null, null,
                        )?.use { cur ->
                            while (cur.moveToNext() && collected.size < 25) {
                                val docId = cur.getString(0) ?: continue
                                val name = cur.getString(1) ?: ""
                                val mime = cur.getString(2) ?: ""
                                val size = if (!cur.isNull(3)) cur.getLong(3) else 0L
                                if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) {
                                    if (name !in skipDirs && !name.startsWith(".")) queue.add(docId)
                                } else if (size <= 4L * 1024 * 1024) {
                                    val kind = Attachments.kindOf(name, mime)
                                    if (kind in setOf("text", "image", "pdf")) {
                                        collected += android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                    }
                                }
                            }
                        }
                    }
                    if (collected.isEmpty()) error("No readable text, image, or PDF files found in that folder.")
                    collected.map { u -> Attachments.import(c.context, u) }
                }
            }.onSuccess { list ->
                pending.value = (pending.value + list).take(25)
            }.onFailure {
                attachError.value = it.message ?: "Couldn't attach folder"
            }
        }
    }

    fun removePending(a: Attachment) { pending.value = pending.value - a }

    /** One-shot UI actions triggered by slash commands (/model, /clear, /diff, /permissions). */
    val uiCommand = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)

    fun commands(): List<SlashCommand> {
        val root = (session.value?.projectPath ?: draftProject.value?.path)?.let { java.io.File(it) }
        val all = c.commands.all(root).toMutableList()
        listOf(
            SlashCommand("model", "Choose or switch the active model", "", "builtin"),
            SlashCommand("clear", "Start a new empty chat in this project", "", "builtin"),
            SlashCommand("compact", "Summarize older messages to free context", "", "builtin"),
            SlashCommand("diff", "Review changed files with accept or reject", "", "builtin"),
            SlashCommand("permissions", "Open permission rules and mode settings", "", "builtin"),
            SlashCommand("resume", "Resume the last stopped or failed turn", "", "builtin"),
            SlashCommand("undo", "Undo the last edit-tool file change (not run_command)", "", "builtin"),
            SlashCommand("redo", "Redo the last undone file change", "", "builtin"),
        ).forEach { extra -> if (all.none { it.name == extra.name }) all += extra }
        return all
    }

    val currentModel: StateFlow<ModelChoice?> = combine(session, draftModel, providers, settings) { s, draft, ps, st ->
        val pid = s?.providerId ?: draft?.providerId ?: st.defaultProviderId
        val mid = s?.modelId ?: draft?.model ?: st.defaultModelId
        val p = ps.firstOrNull { it.id == pid && it.enabled } ?: ps.firstOrNull { it.enabled }
        if (p == null) null else (mid ?: p.defaultModel ?: p.modelList().firstOrNull() ?: "").let { m ->
            val meta = p.meta()[m]
            ModelChoice(p.id, p.name, m, meta?.alias, meta?.vision)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Context-window meter for the composer chip and the Context sheet. */
    val context: StateFlow<com.inyogeshwar.agentmt.agent.TokenUsage.Context?> = combine(rows, currentModel, providers) { rs, m, ps ->
        if (rs.isEmpty()) null else {
            val metaCtx = m?.let { mc -> ps.firstOrNull { it.id == mc.providerId }?.meta()?.get(mc.model)?.ctx }
            com.inyogeshwar.agentmt.agent.TokenUsage.context(rs, com.inyogeshwar.agentmt.agent.TokenUsage.window(m?.model, metaCtx))
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val compacting = MutableStateFlow(false)

    /** The user's "Compact now": summarizes older messages so the next request is smaller. */
    fun compactNow() {
        val id = sessionId.value ?: return
        if (compacting.value) return
        compacting.value = true
        viewModelScope.launch { runCatching { c.engine.compactNow(id) }; compacting.value = false }
    }

    val modelChoices: StateFlow<List<ModelChoice>> = providers.map { ps ->
        ps.filter { it.enabled }.flatMap { p ->
            val meta = p.meta()
            p.modelList().map {
                val mm = meta[it]
                ModelChoice(
                    providerId = p.id,
                    providerName = p.name,
                    model = it,
                    alias = mm?.alias,
                    vision = mm?.vision,
                    blocked = mm?.blocked == true,
                    blockReason = mm?.blockReason,
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setModelBlocked(providerId: String, model: String, blocked: Boolean, reason: String? = null) {
        viewModelScope.launch {
            val p = c.db.providers().get(providerId) ?: return@launch
            val mm = p.meta().toMutableMap()
            val cur = mm[model] ?: com.inyogeshwar.agentmt.agent.routing.ModelMeta()
            mm[model] = cur.copy(
                blocked = if (blocked) true else null,
                blockReason = if (blocked) reason?.take(120) else null,
            )
            c.db.providers().upsert(p.copy(modelMeta = com.inyogeshwar.agentmt.agent.routing.encodeMeta(mm)))
        }
    }

    fun unblockAllModels() {
        viewModelScope.launch {
            c.db.providers().list().forEach { p ->
                val mm = p.meta().toMutableMap()
                if (mm.values.any { it.blocked == true }) {
                    mm.keys.toList().forEach { k ->
                        val cur = mm[k] ?: return@forEach
                        if (cur.blocked == true) mm[k] = cur.copy(blocked = null, blockReason = null)
                    }
                    c.db.providers().upsert(p.copy(modelMeta = com.inyogeshwar.agentmt.agent.routing.encodeMeta(mm)))
                }
            }
        }
    }

    /** Build (full access) or Plan (read-only) agent, toggled in the composer. */
    val planMode = MutableStateFlow(false)
    /** Shown when the user asks to leave Plan mode: an in-chat approval card, like tool approvals. */
    val pendingModeSwitch = MutableStateFlow(false)

    private val switchToBuild = Regex(
        "(switch|change|go|move).{0,20}(build|implementation)|build mode|implement (it|the plan)|start implementing|carry it out|apply the plan",
        RegexOption.IGNORE_CASE)

    fun confirmBuildSwitch() {
        pendingModeSwitch.value = false
        planMode.value = false
        val id = sessionId.value ?: return
        viewModelScope.launch { c.engine.resume(id, plan = false) }
    }

    fun stayInPlan() { pendingModeSwitch.value = false }

    fun send(text: String) {
        var t = text.trim()
        val atts = pending.value
        if (t.isEmpty() && atts.isEmpty()) return
        if (planMode.value && switchToBuild.containsMatchIn(t)) {
            pendingModeSwitch.value = true
            return
        }
        if (t.startsWith("/")) {
            val name = t.drop(1).substringBefore(' ').lowercase()
            when (name) {
                "undo", "redo" -> {
                    val id = sessionId.value
                    if (id == null || c.engine.isRunning(id)) return
                    pending.value = emptyList()
                    if (name == "undo") c.engine.undoLastChange(id) else c.engine.redoLastChange(id)
                    return
                }
                "model", "clear", "diff", "permissions" -> {
                    pending.value = emptyList()
                    uiCommand.tryEmit(name)
                    return
                }
                "compact" -> {
                    pending.value = emptyList()
                    compactNow()
                    return
                }
                "resume" -> {
                    val id = sessionId.value ?: return
                    if (c.engine.isRunning(id)) return
                    pending.value = emptyList()
                    c.engine.resume(id, plan = planMode.value)
                    return
                }
            }
            commands().firstOrNull { it.name.equals(name, true) }?.let { cmd -> t = CommandStore.expand(cmd, t.substringAfter(' ', "")) }
        }
        pending.value = emptyList()
        viewModelScope.launch {
            var id = sessionId.value
            if (id == null) {
                val project = draftProject.value ?: c.defaultProject()
                val m = currentModel.value
                id = c.newSession(project.id, m?.providerId, m?.model?.ifBlank { null })
                draftProfile.value?.let { c.db.sessions().setProfile(id, it) }
                c.openProject(project.path)
                sessionId.value = id
            } else {
                // make sure the session has a model
                val m = currentModel.value
                val s = c.db.sessions().get(id)
                if (s != null && s.profileId == null && (s.providerId == null || s.modelId == null) && m != null && m.model.isNotBlank()) c.db.sessions().setModel(id, m.providerId, m.model)
            }
            c.engine.send(id, t, atts, plan = planMode.value)
        }
    }

    fun pickProfile(p: RoutingProfileEntity?) {
        viewModelScope.launch {
            val id = sessionId.value
            if (id != null) c.db.sessions().setProfile(id, p?.id) else draftProfile.value = p?.id
        }
    }

    fun setStatus(status: String) { viewModelScope.launch { sessionId.value?.let { c.db.sessions().setStatus(it, status, System.currentTimeMillis()) } } }
    fun setInstructions(text: String) { viewModelScope.launch { sessionId.value?.let { c.db.sessions().setInstructions(it, text.trim()) } } }
    fun setSkills(names: String) { viewModelScope.launch { sessionId.value?.let { c.db.sessions().setSkills(it, names) } } }
    fun setTodos(json: String) { viewModelScope.launch { sessionId.value?.let { c.db.sessions().setTodos(it, json) } } }
    fun addTag(t: String) { viewModelScope.launch { sessionId.value?.let { c.addTag(t, "session", it) } } }
    fun removeTag(t: String) { viewModelScope.launch { sessionId.value?.let { c.removeTag(t, "session", it) } } }
    fun skillNames(): List<String> = c.skills.all().filter { it.name !in c.settings.state.value.disabledSkills }.map { it.name }

    fun stop() { sessionId.value?.let { c.engine.stop(it) } }
    fun clearNotice() { sessionId.value?.let { c.engine.clearNotice(it) } }
    fun clearBanner() { sessionId.value?.let { c.engine.clearBanner(it) } }
    fun answer(a: ApprovalAnswer) { sessionId.value?.let { c.engine.answer(it, a) } }

    fun answerQuestion(text: String) { sessionId.value?.let { c.engine.answerQuestion(it, text) } }
    fun dismissError() { sessionId.value?.let { c.engine.clearError(it) } }

    suspend fun previewRewind(messageId: Long): com.inyogeshwar.agentmt.agent.RewindPreview? {
        val id = sessionId.value ?: return null
        return c.engine.previewRewind(id, messageId)
    }

    fun rewindTo(messageId: Long, restoreFiles: Boolean) {
        val id = sessionId.value ?: return
        viewModelScope.launch { c.engine.rewindTo(id, messageId, restoreFiles) }
    }

    fun pickModel(m: ModelChoice) {
        viewModelScope.launch {
            val id = sessionId.value
            if (id != null) c.db.sessions().pinModel(id, m.providerId, m.model) else { draftModel.value = m; draftProfile.value = null }
            c.settings.update { cur ->
                val arr = runCatching { JSONArray(cur.recentModels) }.getOrDefault(JSONArray())
                val key = "${m.providerId}\t${m.model}"
                val next = JSONArray().apply {
                    put(key)
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i)
                        if (v.isNotBlank() && v != key && length() < 6) put(v)
                    }
                }
                cur.copy(defaultProviderId = m.providerId, defaultModelId = m.model, recentModels = next.toString())
            }
        }
    }

    fun pickProject(p: ProjectEntity) {
        if (sessionId.value == null) draftProject.value = p
    }

    fun rename(title: String) { viewModelScope.launch { sessionId.value?.let { c.db.sessions().rename(it, title.trim().ifEmpty { "Chat" }, System.currentTimeMillis()) } } }
    fun delete(onDone: () -> Unit) { viewModelScope.launch { sessionId.value?.let { c.engine.stop(it); c.db.sessions().delete(it); c.db.messages().clear(it) }; onDone() } }

    /** Picks up after an error or limit without throwing away finished steps (works after switching model too). */
    fun continueRun() {
        val id = sessionId.value ?: return
        if (c.engine.isRunning(id)) return
        c.engine.resume(id)
    }

    /** Deletes the last user message and everything after it, then sends it again. */
    fun retryLast() {
        val id = sessionId.value ?: return
        if (c.engine.isRunning(id)) return
        viewModelScope.launch {
            val rows = c.db.messages().list(id)
            val lastUser = rows.lastOrNull { it.role == "user" } ?: return@launch
            c.db.messages().deleteFrom(id, lastUser.id)
            c.engine.send(id, lastUser.text, Attachments.decode(lastUser.attachmentsJson))
        }
    }

    companion object {
        fun toItems(rows: List<MessageEntity>): List<ChatItem> {
            val results = rows.filter { it.role == "tool" }.associateBy { it.toolCallId }
            val out = ArrayList<ChatItem>()
            // Index of the last assistant row before each user row (or the end): the turn's usage shows there.
            val turnEnds = HashSet<Int>()
            run { var lastA = -1; rows.forEachIndexed { i, m -> if (m.role == "user") { if (lastA >= 0) turnEnds += lastA; lastA = -1 } else if (m.role == "assistant" && m.text.isNotBlank()) lastA = i }
                if (lastA >= 0) turnEnds += lastA }
            for ((idx, m) in rows.withIndex()) {
                when (m.role) {
                    "summary" -> out += ChatItem.Compacted("s${m.id}", m.text)
                    "user" -> out += ChatItem.User("u${m.id}", m.text, Attachments.decode(m.attachmentsJson), messageId = m.id)
                    "assistant" -> {
                        if (m.text.isNotBlank()) out += ChatItem.Assistant("a${m.id}", m.text, m.routeNote,
                            if (idx in turnEnds) com.inyogeshwar.agentmt.agent.TokenUsage.turnAt(rows, rows.indexOfFirst { it.role == "user" && it.id > m.id }.let { if (it < 0) rows.lastIndex else it - 1 }) else null)
                        // A malformed row must never crash the chat screen; skip it instead.
                        m.toolCallsJson?.let { j -> runCatching {
                            val a = JSONArray(j)
                            for (i in 0 until a.length()) {
                                val o = a.optJSONObject(i) ?: continue
                                val r = results[o.optString("id")]
                                out += ChatItem.ToolStep("t${m.id}_$i", o.optString("name", "tool"), o.optString("arguments"), r?.text, r?.status,
                                    m.createdAt, r?.createdAt ?: 0L)
                            }
                        } }
                    }
                }
            }
            return groupActivity(out)
        }

        /** Folds runs of consecutive tool steps into [ChatItem.Activity] rows; a lone step stays as it is. */
        fun groupActivity(items: List<ChatItem>): List<ChatItem> {
            val out = ArrayList<ChatItem>(items.size)
            var run = ArrayList<ChatItem.ToolStep>()
            fun flush() {
                when (run.size) {
                    0 -> {}
                    1 -> out += run[0]
                    else -> out += ChatItem.Activity("w" + run[0].key, run.toList(), thoughts = run.map { it.key.substringBefore('_') }.distinct().size)
                }
                run = ArrayList()
            }
            for (it in items) if (it is ChatItem.ToolStep) run += it else { flush(); out += it }
            flush()
            return out
        }
    }
}
