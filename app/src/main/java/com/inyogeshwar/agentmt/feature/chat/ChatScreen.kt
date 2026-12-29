package com.inyogeshwar.agentmt.feature.chat

import android.graphics.BitmapFactory

import androidx.compose.material3.FilterChip

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.animation.animateContentSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.SwapHoriz
import com.inyogeshwar.agentmt.agent.attachments.Attachment
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.core.ui.Logo
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import com.inyogeshwar.agentmt.core.ui.appViewModel
import com.inyogeshwar.agentmt.feature.projects.ProjectPickerSheet
import kotlinx.coroutines.launch

private val suggestions = listOf(
    "Build an app" to "Create a small Kotlin + Compose to-do app in this project",
    "Fix a bug" to "Run the tests, find what fails and fix it",
    "Explain code" to "Explain how this project is structured",
    "Web research" to "Search the web for the latest Jetpack Compose release notes",
    "Use the browser" to "Open a website in the browser and do a task for me",
)

@Composable
fun ChatScreen(
    container: AppContainer,
    sessionId: String?,
    projectId: String? = null,
    onOpenDrawer: () -> Unit,
    onBackToChats: (() -> Unit)? = null,
    onNewChat: () -> Unit,
    onOpenProviders: () -> Unit,
    onOpenFiles: (projectId: String) -> Unit,
    onOpenBrowser: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenGit: (projectId: String) -> Unit = {},
    onOpenDiff: (projectId: String) -> Unit = {},
    onOpenRules: () -> Unit = {},
    onSessionCreated: (String) -> Unit,
    onNavigate: (String) -> Unit = {},
    onTab: ((NavTab) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val vm = appViewModel(key = "chat-${sessionId ?: "new-${projectId.orEmpty()}"}") { ChatViewModel(container, sessionId, projectId) }
    val items by vm.items.collectAsState()
    val live by vm.live.collectAsState()
    val turnStart = remember(live.running) { System.currentTimeMillis() }
    val appSettings by container.settings.state.collectAsState()
    val session by vm.session.collectAsState()
    val model by vm.currentModel.collectAsState()
    val choices by vm.modelChoices.collectAsState()
    val providers by vm.providers.collectAsState()
    val projects by vm.projects.collectAsState()
    val draftProject by vm.draftProject.collectAsState()
    val currentId by vm.currentSessionId.collectAsState()
    val profile by vm.currentProfile.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val pending by vm.pending.collectAsState()
    val attachError by vm.attachError.collectAsState()
    val pendingModeSwitch by vm.pendingModeSwitch.collectAsState()
    val tags by vm.tags.collectAsState()
    val allTags by vm.allTags.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> -> if (uris.isNotEmpty()) vm.attach(uris) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris: List<Uri> -> if (uris.isNotEmpty()) vm.attach(uris) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? -> if (uri != null) vm.attachFolder(uri) }
    val zipFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? -> if (uri != null) vm.attachFolderAsZip(uri) }
    var pendingCamFile by remember { mutableStateOf<java.io.File?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = pendingCamFile
        pendingCamFile = null
        if (ok && f != null) vm.attachCameraFile(f)
    }

    LaunchedEffect(currentId) { if (sessionId == null && currentId != null) onSessionCreated(currentId!!) }

    // Files from chat open in the in-app viewer; cleared when this screen leaves.
    var viewingFile by remember { mutableStateOf<java.io.File?>(null) }
    DisposableEffect(Unit) {
        FileOpener.viewer = { viewingFile = it }
        onDispose { FileOpener.viewer = null }
    }

    var input by rememberSaveable { mutableStateOf("") }
    var showModels by remember { mutableStateOf(false) }
    var showThinking by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showProjects by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var stopPopup by remember { mutableStateOf(false) }
    var rewindTarget by remember { mutableStateOf<Pair<ChatItem.User, com.inyogeshwar.agentmt.agent.RewindPreview>?>(null) }
    val browserActive by container.browser.agentActive.collectAsState()
    val browserAction by container.browser.agentAction.collectAsState()
    val browserUrl by container.browser.url.collectAsState()
    val browserTabs by container.browser.tabs.collectAsState()
    val activeTabId by container.browser.activeTabId.collectAsState()
    val agentTabId by container.browser.agentTabId.collectAsState()
    val agentTab = remember(browserTabs, agentTabId) { agentTabId?.let { id -> browserTabs.firstOrNull { it.id == id } } }
    var liveDismissed by remember { mutableStateOf(false) }
    LaunchedEffect(browserActive) { if (browserActive) liveDismissed = false }
    val showLiveBrowser = appSettings.browserWatchLive && browserActive && !liveDismissed
    val browserTitle by container.browser.title.collectAsState()
    val browserShot by container.browser.agentShot.collectAsState()
    // Track how many user messages existed when the current turn started so a previous turn's browser calls
    // never flash BrowserLiveCard for a frame when the next prompt is sent.
    val userMsgCount = remember(items) { items.count { it is ChatItem.User } }
    var prevRunning by remember { mutableStateOf(false) }
    var turnBaselineUsers by remember { mutableIntStateOf(userMsgCount) }
    LaunchedEffect(live.running) {
        if (live.running && !prevRunning) {
            turnBaselineUsers = userMsgCount
        }
        prevRunning = live.running
    }
    val browserThisTurn = remember(items, turnBaselineUsers) {
        userMsgCount > turnBaselineUsers && browserUsedThisTurn(items)
    }
    val browserToolRunning = live.activeTool?.let(::isBrowserTool) == true
    val showBrowserCard = live.running && !showLiveBrowser && (browserActive || browserToolRunning || browserThisTurn)
    // A new turn starts without the last turn's screenshot.
    LaunchedEffect(live.running) { if (live.running && !browserActive) container.browser.agentShot.value = null }
    val defaultUriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val inAppUriHandler = remember(onOpenBrowser, defaultUriHandler) {
        object : androidx.compose.ui.platform.UriHandler {
            override fun openUri(uri: String) {
                if (uri.startsWith("http://", ignoreCase = true) || uri.startsWith("https://", ignoreCase = true)) {
                    container.browser.newTab(uri, select = true)
                    onOpenBrowser()
                } else {
                    runCatching { defaultUriHandler.openUri(uri) }
                }
            }
        }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val projectName = session?.projectName ?: draftProject?.name ?: "Playground"
    val projectId = session?.projectId ?: draftProject?.id

    LaunchedEffect(vm, projectId) {
        vm.uiCommand.collect { cmd ->
            when (cmd) {
                "model" -> showModels = true
                "clear" -> onNewChat()
                "diff" -> projectId?.let(onOpenDiff)
                "permissions" -> onOpenRules()
            }
        }
    }

    val totalCount = items.size + (if (live.running) 2 else 0) + (if (live.approval != null) 1 else 0) + (if (live.question != null) 1 else 0) + (if (live.error != null) 1 else 0)
    val atBottom by remember { derivedStateOf { !listState.canScrollForward } }
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(listState.isScrollInProgress) { if (listState.isScrollInProgress) follow = atBottom }
    LaunchedEffect(atBottom) { if (atBottom) follow = true }
    LaunchedEffect(totalCount, live.approval, live.question, live.activeTool) {
        if (totalCount > 0 && follow) runCatching { listState.scrollToItem(totalCount + 2, 100_000) }
    }
    // Follow the streaming answer without recomposing the screen per token: at most ~8 scrolls a second.
    LaunchedEffect(vm) {
        vm.streamText.collect { t ->
            if (t.isNotEmpty() && follow && listState.layoutInfo.totalItemsCount > 0) {
                runCatching { listState.scrollToItem(listState.layoutInfo.totalItemsCount - 1, 100_000) }
                kotlinx.coroutines.delay(120)
            }
        }
    }
    // Warm the provider connection while the user types, so the answer starts sooner.
    LaunchedEffect(model?.providerId) { if (model != null) vm.prewarm() }
    LaunchedEffect(input.isNotEmpty()) { if (input.isNotEmpty()) vm.prewarm() }

    val ctxState by vm.context.collectAsState()
    val compacting by vm.compacting.collectAsState()
    val extra = LocalExtra.current

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Icon-matched coral-terracotta header gradient wash
        Box(
            Modifier
                .fillMaxWidth()
                .height(170.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(
                            extra.headerWash.copy(alpha = 0.22f),
                            extra.headerWash.copy(alpha = 0.06f),
                            androidx.compose.ui.graphics.Color.Transparent,
                        )
                    )
                )
        )
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // ---- Top bar: back/menu · ⚡ title + project/tokens · browser · settings · more
        Row(
            Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBackToChats != null) {
                IconButton(onClick = onBackToChats) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Chats") }
            } else {
                IconButton(onClick = onOpenDrawer) { Icon(Icons.Filled.Menu, "Menu") }
            }
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                    .clickable { showProjects = true }.padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Bolt, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(5.dp))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(
                        session?.title ?: "New session",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val tokSub = ctxState?.let { cs ->
                        "$projectName · ${com.inyogeshwar.agentmt.agent.TokenUsage.short(cs.used)} tok"
                    } ?: projectName
                    Text(
                        tokSub,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Filled.KeyboardArrowDown, "Switch project", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (projectId != null) {
                IconButton(onClick = { onOpenFiles(projectId) }) {
                    Icon(Icons.Outlined.FolderOpen, "Files", Modifier.size(20.dp))
                }
            }
            IconButton(onClick = onOpenBrowser) {
                Icon(Icons.Outlined.Language, "Browser", Modifier.size(20.dp))
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Outlined.Settings, "Settings", Modifier.size(20.dp))
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            }
        }
        // Subtle "Model → <model>" line below header (matches Clozed Code)
        val activeModelText = profile?.name ?: model?.label?.ifBlank { null } ?: "Choose model"
        Text(
            "Model → $activeModelText",
            fontFamily = Mono,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(start = 18.dp, end = 18.dp, bottom = 4.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable { showModels = true }
                .padding(vertical = 2.dp),
        )
        if (menu) {
            val chatSession = session
            ChatActionsSheet(
                hasSession = chatSession != null,
                archived = chatSession?.archived == true,
                projectId = projectId,
                onNewChat = onNewChat,
                onFiles = onOpenFiles,
                onGit = onOpenGit,
                onDiff = onOpenDiff,
                onRename = { renaming = chatSession?.title ?: "" },
                onCopy = {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(transcriptText(items)))
                    android.widget.Toast.makeText(ctx, "Conversation copied", android.widget.Toast.LENGTH_SHORT).show()
                },
                onShare = { shareText(ctx, chatSession?.title ?: "AgentMT chat", transcriptText(items)) },
                onArchiveToggle = {
                    if (chatSession != null) {
                        scope.launch {
                            val nowArchived = !chatSession.archived
                            container.db.sessions().setArchived(chatSession.id, nowArchived)
                            if (nowArchived) {
                                android.widget.Toast.makeText(ctx, "Chat archived", android.widget.Toast.LENGTH_SHORT).show()
                                onNewChat()
                            }
                        }
                    }
                },
                onDelete = { confirmDelete = true },
                onDismiss = { menu = false },
            )
        }

        session?.takeIf { it.kind == "task" || parseTodos(it.todosJson).isNotEmpty() }?.let { s ->
            TaskHeader(
                s, tags, allTags.map { it.name },
                onStatus = vm::setStatus,
                onInstructions = vm::setInstructions,
                onAddTag = vm::addTag,
                onRemoveTag = vm::removeTag,
                skills = vm.skillNames(),
                onSkills = vm::setSkills,
                onTodos = vm::setTodos,
                compactChecklistOnly = s.kind != "task",
            )
        }
        AnimatedVisibility(showLiveBrowser, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            androidx.compose.runtime.DisposableEffect(Unit) {
                onDispose { container.browser.detach() }
            }
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                tonalElevation = 3.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Watch Live · ${browserAction ?: "Browser active"}",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (browserUrl.isNotBlank()) {
                                Text(
                                    browserUrl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        TextButton(onClick = onOpenBrowser, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                            Text("Expand", style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(onClick = { liveDismissed = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                            Text("Hide", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (browserTabs.size > 1) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            browserTabs.forEachIndexed { idx, tab ->
                                val sel = tab.id == activeTabId
                                FilterChip(
                                    selected = sel,
                                    onClick = { container.browser.switchTab(tab.id) },
                                    label = { Text(tab.title.ifBlank { "Tab ${idx + 1}" }, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 100.dp)) },
                                )
                            }
                        }
                    }
                    key(activeTabId) {
                        androidx.compose.ui.viewinterop.AndroidView(
                            factory = { _ ->
                                container.browser.view().also { w ->
                                    (w.parent as? android.view.ViewGroup)?.removeView(w)
                                    w.onResume()
                                    w.resumeTimers()
                                }
                            },
                            update = { w ->
                                w.onResume()
                                w.resumeTimers()
                                w.requestLayout()
                            },
                            modifier = Modifier.fillMaxWidth().height(180.dp),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(live.notice != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
                .background(com.inyogeshwar.agentmt.app.theme.LocalExtra.current.warning.copy(alpha = 0.12f)).padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.SwapHoriz, null, Modifier.size(16.dp), tint = com.inyogeshwar.agentmt.app.theme.LocalExtra.current.warning)
                Spacer(Modifier.width(8.dp))
                Text(live.notice.orEmpty(), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (!live.running) {
                    if (live.notice == com.inyogeshwar.agentmt.agent.AgentEngine.STOPPED_NOTICE) {
                        TextButton(onClick = { vm.clearNotice(); vm.continueRun() }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Continue") }
                    }
                    IconButton(onClick = vm::clearNotice, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Close, "Dismiss", Modifier.size(16.dp))
                    }
                }
            }
        }

        AnimatedVisibility(live.banner != null && !live.running, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
                .background(com.inyogeshwar.agentmt.app.theme.LocalExtra.current.success.copy(alpha = 0.12f)).padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.Undo, null, Modifier.size(16.dp), tint = com.inyogeshwar.agentmt.app.theme.LocalExtra.current.success)
                Spacer(Modifier.width(8.dp))
                Text(live.banner.orEmpty(), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = vm::clearBanner, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, "Dismiss", Modifier.size(16.dp))
                }
            }
        }

        val secretNotice by vm.secretNotice.collectAsState()
        LaunchedEffect(secretNotice?.at) { if (secretNotice != null) { kotlinx.coroutines.delay(10_000); vm.dismissSecret() } }
        AnimatedVisibility(secretNotice != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)).padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(secretNotice?.label.orEmpty(), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                androidx.compose.material3.TextButton(onClick = vm::undoSecret) { Text("Undo") }
            }
        }

        // ---- Transcript
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (items.isEmpty() && !live.running) {
                Welcome(
                    userName = appSettings.userName,
                    noProvider = providers.isEmpty(),
                    projectName = projectName,
                    modelLabel = profile?.name ?: model?.label?.ifBlank { null } ?: "Choose model",
                    onProject = { showProjects = true },
                    onModel = { showModels = true },
                    onProviders = onOpenProviders,
                    onFiles = { projectId?.let(onOpenFiles) },
                    onGit = { projectId?.let(onOpenGit) },
                    onTerminal = { onNavigate("terminal") },
                    onBrowser = onOpenBrowser,
                    onSuggestion = { p -> input = p },
                )
            } else {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalUriHandler provides inAppUriHandler,
                ) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 820.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
                    itemsIndexed(items, key = { _, it -> it.key }, contentType = { _, it -> it::class.simpleName }) { i, it ->
                        // No fade-in while the answer streams: every new token item would flash the whole list.
                        Box(if (live.running) Modifier else Modifier.animateItem(fadeInSpec = androidx.compose.animation.core.tween(240), placementSpec = null, fadeOutSpec = null)) {
                        when (it) {
                            is ChatItem.User -> UserBubble(
                                it.text,
                                it.attachments,
                                onRewind = if (!live.running && it.messageId > 0L) ({
                                    scope.launch {
                                        val prev = vm.previewRewind(it.messageId)
                                        if (prev != null) rewindTarget = it to prev
                                    }
                                }) else null,
                            )
                            is ChatItem.Assistant -> {
                                val endOfTurn = items.getOrNull(i + 1).let { nx -> (nx == null && !live.running) || nx is ChatItem.User }
                                val turnStats = remember(items, i, endOfTurn) {
                                    if (!endOfTurn) 0 to 0
                                    else {
                                        var edits = 0; var cmds = 0
                                        var k = i - 1
                                        while (k >= 0 && items[k] !is ChatItem.User) {
                                            when (val prev = items[k]) {
                                                is ChatItem.ToolStep -> {
                                                    if (prev.name in setOf("edit_file", "write_file", "patch", "apply_patch", "create_file")) edits++
                                                    if (prev.name == "run_command" || prev.name == "shell") cmds++
                                                }
                                                is ChatItem.Activity -> prev.steps.forEach { st ->
                                                    if (st.name in setOf("edit_file", "write_file", "patch", "apply_patch", "create_file")) edits++
                                                    if (st.name == "run_command" || st.name == "shell") cmds++
                                                }
                                                else -> {}
                                            }
                                            k--
                                        }
                                        edits to cmds
                                    }
                                }
                                Column {
                                    AssistantBlock(it.text, showAvatar = items.getOrNull(i - 1) !is ChatItem.Assistant && items.getOrNull(i - 1) !is ChatItem.ToolStep && items.getOrNull(i - 1) !is ChatItem.Activity,
                                        routeNote = it.routeNote.takeIf { endOfTurn },
                                        onCopy = if (endOfTurn && it.text.isNotBlank()) ({
                                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(it.text))
                                            android.widget.Toast.makeText(ctx, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                                        }) else null,
                                        onShare = if (endOfTurn && it.text.isNotBlank()) ({ shareText(ctx, "AgentMT Open", it.text) }) else null,
                                        onRetry = if (endOfTurn && i == items.lastIndex && !live.running) ({ vm.retryLast() }) else null,
                                        filesRoot = session?.projectPath,
                                        usage = it.usage?.takeIf { _ -> endOfTurn }?.let { u -> { UsageRow(u) } })
                                    if (endOfTurn) TurnSummaryPill(turnStats.first, turnStats.second)
                                }
                            }
                            is ChatItem.ToolStep -> ToolStepRow(it, live.running)
                            is ChatItem.Activity -> ActivityRow(it, live.running && i == items.lastIndex)
                            is ChatItem.Compacted -> com.inyogeshwar.agentmt.feature.chat.CompactedRow(it.summary)
                        }
                        }
                    }
                    if (live.running) {
                        item(key = "reasoning") {
                            if (appSettings.showThinking && live.reasoning.isNotBlank()) {
                                val r by vm.reasoningText.collectAsState()
                                ReasoningBox(r, active = true)
                            }
                        }
                        if (showBrowserCard) item(key = "browser-live") {
                            BrowserLiveCard(
                                action = browserAction,
                                title = agentTab?.title ?: browserTitle,
                                url = agentTab?.url ?: browserUrl,
                                shot = browserShot,
                                active = browserActive,
                                onOpen = {
                                    agentTabId?.let { container.browser.switchTab(it) }
                                    onOpenBrowser()
                                },
                            )
                        }
                        item(key = "live-tool") {
                            val lt = live.liveTool
                            if (lt != null) LiveTerminalCard(lt)
                        }
                        item(key = "live") {
                            if (live.streamingText.isNotEmpty()) StreamingAnswer(vm, showAvatar = items.lastOrNull() is ChatItem.User)
                        }
                        item(key = "working-logo-bottom") {
                            if (live.approval == null && live.question == null && live.streamingText.isEmpty()) {
                                WorkingStatus(turnStart, live.activeTool)
                            }
                        }
                    }
                    if (pendingModeSwitch) item(key = "mode-switch") {
                        ModeSwitchCard(onSwitch = vm::confirmBuildSwitch, onStay = vm::stayInPlan)
                    }
                    live.approval?.let { a -> item(key = "approval") { ApprovalCard(a, vm::answer) } }
                    live.question?.let { q -> item(key = "question-${q.id}") { QuestionCard(q, vm::answerQuestion) } }
                    live.error?.let { e ->
                        item(key = "error") {
                            ErrorCard(e, onRetry = { vm.dismissError(); vm.retryLast() }, onDismiss = vm::dismissError,
                                onFix = if (e.contains("provider", true) || e.contains("API key", true) || e.contains("401")) onOpenProviders else null,
                                onContinue = { vm.dismissError(); vm.continueRun() })
                        }
                    }
                }
                }
                if (!atBottom) SmallFloatingActionButton(
                    onClick = { scope.launch { listState.animateScrollToItem(maxOf(0, listState.layoutInfo.totalItemsCount - 1)) } },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) { Icon(Icons.Filled.KeyboardArrowDown, "Scroll to bottom") }
            }
        }

        // ---- Composer (union avoids double bottom gap when keyboard is open under edge-to-edge)
        Column(
            Modifier.windowInsetsPadding(
                androidx.compose.foundation.layout.WindowInsets.ime
                    .union(androidx.compose.foundation.layout.WindowInsets.navigationBars),
            ),
        ) {
            if (input.startsWith("/") && !input.contains(' ')) {
                val cmds = remember(input) { vm.commands().filter { it.name.startsWith(input.drop(1), true) } }
                if (cmds.isNotEmpty()) SlashPopup(cmds) { input = "/${it.name} " }
            }
            val mentionMatch = remember(input) { MENTION_RX.find(input) }
            if (mentionMatch != null) {
                val q = mentionMatch.groupValues[2]
                val projectPath = session?.projectPath ?: draftProject?.path
                val projectFiles by produceState(emptyList<String>(), projectPath) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        scanProjectFiles(projectPath)
                    }
                }
                val hits = remember(projectFiles, q) {
                    if (q.isEmpty()) projectFiles.take(16)
                    else projectFiles.filter { it.contains(q, true) }
                        .sortedBy { if (it.substringAfterLast('/').startsWith(q, true)) 0 else 1 }
                        .take(16)
                }
                if (hits.isNotEmpty()) {
                    FileMentionPopup(hits) { picked ->
                        val prefix = input.substring(0, mentionMatch.range.first) + mentionMatch.groupValues[1]
                        input = "$prefix@$picked "
                    }
                }
            }
            attachError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 20.dp).clickable { vm.attachError.value = null }) }
            if (pending.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(pending, key = { it.path }) { a -> PendingChip(a) { vm.removePending(a) } }
            }
            val plan by vm.planMode.collectAsState()
            val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
            val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
                val heard = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!heard.isNullOrBlank()) input = if (input.isBlank()) heard else "$input $heard"
            }
            var showContext by remember { mutableStateOf(false) }
            if (showContext) ctxState?.let { cs -> ContextSheet(cs, appSettings.compactAtTokens, compacting, onCompact = { vm.compactNow() }) { showContext = false } }
            BackgroundTasksBar(onOpenUrl = { u -> container.browser.newTab(u, select = true); onOpenBrowser() })
            Composer(
                value = input, onChange = { input = it }, running = live.running, hasAttachments = pending.isNotEmpty(),
                context = ctxState, onContext = { showContext = true },
                plan = plan, onPlan = { vm.planMode.value = it },
                approvalMode = appSettings.approvalMode,
                onApprovalMode = { m -> container.settings.update { it.copy(approvalMode = m) } },
                onAttach = { showAttachSheet = true },
                modelLabel = profile?.name ?: model?.label?.ifBlank { null } ?: "Choose model",
                onModel = { showModels = true },
                effort = appSettings.effort,
                onThinking = { showThinking = true },
                onVoice = {
                    val i = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Tell AgentMT what to build")
                    runCatching { voice.launch(i) }.onFailure {
                        android.widget.Toast.makeText(ctx, "Voice typing isn't available on this phone", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
                onSend = {
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    vm.send(input); input = ""; follow = true
                },
                onStop = { vm.stop() },
                modifier = Modifier.wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 820.dp),
            )
        }
    }
    }

    if (showModels) ModelSheet(
        choices = choices,
        current = model,
        onPick = vm::pickModel,
        onManage = onOpenProviders,
        profiles = profiles,
        currentProfile = profile,
        onPickProfile = vm::pickProfile,
        recentKeysJson = appSettings.recentModels,
        onUnblockModel = { pid, m -> vm.setModelBlocked(pid, m, false) },
        onUnblockAll = vm::unblockAllModels,
        onBlockModel = { pid, m -> vm.setModelBlocked(pid, m, true, "Blocked manually") },
        onDismiss = { showModels = false },
    )
    if (showThinking) ThinkingSheet(
        effort = appSettings.effort,
        showThinking = appSettings.showThinking,
        onEffortChange = { e -> container.settings.update { it.copy(effort = e) } },
        onShowThinkingChange = { v -> container.settings.update { it.copy(showThinking = v) } },
        onDismiss = { showThinking = false },
    )
    if (showProjects) ProjectPickerSheet(container, projects, projectId, vm::pickProject) { showProjects = false }
    if (showAttachSheet) {
        ToolsHubSheet(
            projectId = projectId,
            attachEnabled = !live.running,
            onNavigate = { showAttachSheet = false; onNavigate(it) },
            onCamera = {
                showAttachSheet = false
                runCatching {
                    val f = java.io.File(ctx.cacheDir, "cam-${System.currentTimeMillis()}.jpg")
                    val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                    pendingCamFile = f
                    cameraLauncher.launch(uri)
                }.onFailure {
                    pendingCamFile = null
                    android.widget.Toast.makeText(ctx, "Camera unavailable: ${it.message}", android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            onImages = {
                showAttachSheet = false
                photoPicker.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            },
            onDocuments = {
                showAttachSheet = false
                picker.launch(arrayOf("application/pdf", "text/*", "application/json", "*/*"))
            },
            onFolder = {
                showAttachSheet = false
                folderPicker.launch(null)
            },
            onFolderZip = {
                showAttachSheet = false
                zipFolderPicker.launch(null)
            },
            onDismiss = { showAttachSheet = false },
        )
    }
    if (stopPopup) {
        stopPopup = false
    }
    renaming?.let { t ->
        AlertDialog(onDismissRequest = { renaming = null }, title = { Text("Rename chat") },
            text = { OutlinedTextField(t, { renaming = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.rename(t); renaming = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } })
    }
    if (confirmDelete) com.inyogeshwar.agentmt.core.ui.ConfirmDialog("Delete chat?", "This removes the conversation. Files in the project are not touched.", "Delete", true,
        onConfirm = { vm.delete(onNewChat) }, onDismiss = { confirmDelete = false })

    rewindTarget?.let { (userItem, preview) ->
        var restoreFiles by remember(preview.targetMessageId) { mutableStateOf(preview.hasFileCheckpoints) }
        AlertDialog(
            onDismissRequest = { rewindTarget = null },
            title = { Text("Rewind to this message?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Removes ${preview.messagesToRemove} message${if (preview.messagesToRemove == 1) "" else "s"} from this point onward and puts the message text back in the box to edit.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (preview.hasFileCheckpoints) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Also restore edit-tool files", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            androidx.compose.material3.Switch(checked = restoreFiles, onCheckedChange = { restoreFiles = it })
                        }
                        if (restoreFiles && preview.filesToRestore.isNotEmpty()) {
                            Text(
                                "Restore:\n" + preview.filesToRestore.take(6).joinToString("\n") { "• $it" },
                                fontFamily = Mono,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (restoreFiles && preview.filesToDelete.isNotEmpty()) {
                            Text(
                                "Delete (created after this message):\n" + preview.filesToDelete.take(6).joinToString("\n") { "• $it" },
                                fontFamily = Mono,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    } else {
                        Text(
                            "No in-memory file checkpoints exist from this message (chat only, or app restarted).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "Note: changes made by run_command are not tracked by Rewind.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    input = userItem.text
                    vm.rewindTo(preview.targetMessageId, restoreFiles = restoreFiles && preview.hasFileCheckpoints)
                    rewindTarget = null
                }) { Text("Rewind", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { rewindTarget = null }) { Text("Cancel") } },
        )
    }
        viewingFile?.let { f -> FileViewer(f) { viewingFile = null } }
    }

/**
 * Empty state — Developer Workbench: active workspace card with instant tool shortcuts
 * (Files, Git, Terminal, Browser) and compact coding task starters.
 */
@Composable
private fun Welcome(
    userName: String,
    noProvider: Boolean,
    projectName: String,
    modelLabel: String,
    onProject: () -> Unit,
    onModel: () -> Unit,
    onProviders: () -> Unit,
    onFiles: () -> Unit,
    onGit: () -> Unit,
    onTerminal: () -> Unit,
    onBrowser: () -> Unit,
    onSuggestion: (String) -> Unit,
) {
    val first = userName.trim().substringBefore(' ')
    val extra = LocalExtra.current
    val borderCol = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 680.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- Compact identity strip with live · on-device status pill
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            com.inyogeshwar.agentmt.core.ui.Logo(32.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (first.isNotBlank()) "AgentMT · $first" else "AgentMT",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(extra.success.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(extra.success))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "live · on-device",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = extra.success,
                        )
                    }
                }
                Text(
                    if (noProvider) "Connect a provider to start coding" else "On-device AI coding agent & workbench",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // ---- Active workspace card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = androidx.compose.foundation.BorderStroke(0.9.dp, borderCol),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onProject).padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Folder, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("PROJECT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = Mono, fontSize = 10.sp)
                        Text(projectName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Switch project", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(color = borderCol.copy(alpha = 0.6f))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onModel).padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("MODEL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = Mono, fontSize = 10.sp)
                        Text(modelLabel, style = MaterialTheme.typography.bodyMedium, fontFamily = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Switch model", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(color = borderCol.copy(alpha = 0.6f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkbenchToolChip("Files", Icons.Outlined.FolderOpen, onFiles, Modifier.weight(1f))
                    WorkbenchToolChip("Git", Icons.Outlined.Code, onGit, Modifier.weight(1f))
                    WorkbenchToolChip("Term", Icons.Outlined.Terminal, onTerminal, Modifier.weight(1f))
                    WorkbenchToolChip("Web", Icons.Outlined.Language, onBrowser, Modifier.weight(1f))
                }
            }
        }

        if (noProvider) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                onClick = onProviders,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Key, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Connect a model to start", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("OpenRouter, OpenAI, Anthropic, Gemini, Groq, FreeLLMAPI or local.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }

        // ---- Compact coding task starters
        Text(
            "QUICK START",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = Mono,
            fontSize = 10.sp,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp),
        )
        val starters = listOf(
            Triple("Fix a bug", "Run the tests, find what fails and fix it", Icons.Outlined.BugReport),
            Triple("Explain codebase", "Explain how this project is structured", Icons.Outlined.AccountTree),
            Triple("Build a feature", "Create a small Kotlin + Compose to-do app in this project", Icons.Outlined.Code),
            Triple("Web research", "Search the web for the latest Jetpack Compose release notes", Icons.Outlined.TravelExplore),
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            starters.forEach { (title, prompt, icon) ->
                Surface(
                    onClick = { onSuggestion(prompt) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(1.dp, borderCol.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(prompt, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun WorkbenchToolChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier,
    ) {
        Column(
            Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, label, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun QuickStartCard(title: String, prompt: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Column(
        Modifier.width(168.dp).heightIn(min = 118.dp).clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick).padding(14.dp),
    ) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(primary.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(18.dp), tint = primary)
        }
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(prompt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun HeroChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun SuggestionCard2(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.heightIn(min = 104.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClick = onClick).padding(14.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(3.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The answer while it streams. Only this row collects the growing text, so the rest of the chat stays still. */
@Composable
private fun StreamingAnswer(vm: ChatViewModel, showAvatar: Boolean) {
    val text by vm.streamText.collectAsState()
    if (text.isNotEmpty()) AssistantBlock(text, showAvatar = showAvatar, streaming = true)
}

@Composable
private fun Composer(
    value: String,
    onChange: (String) -> Unit,
    running: Boolean,
    hasAttachments: Boolean,
    plan: Boolean,
    onPlan: (Boolean) -> Unit,
    approvalMode: com.inyogeshwar.agentmt.data.prefs.ApprovalMode,
    onApprovalMode: (com.inyogeshwar.agentmt.data.prefs.ApprovalMode) -> Unit,
    context: com.inyogeshwar.agentmt.agent.TokenUsage.Context? = null,
    onContext: () -> Unit = {},
    onAttach: () -> Unit,
    modelLabel: String,
    onModel: () -> Unit,
    effort: String = "auto",
    onThinking: () -> Unit = {},
    onVoice: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var permMenu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(24.dp)
    val border = if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
    Surface(
        modifier = modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = if (focused) 6.dp else 2.dp,
        tonalElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(if (focused) 1.2.dp else 0.9.dp, border),
    ) {
        Column(Modifier.fillMaxWidth().animateContentSize()) {
            // Top input row: "+" + text field
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onAttach, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Add, "Attach and tools", tint = MaterialTheme.colorScheme.onSurface)
                }
                Box(Modifier.weight(1f).padding(vertical = 6.dp, horizontal = 4.dp)) {
                    if (value.isEmpty()) Text(
                        when { running -> "Steer agent while running…"; plan -> "Describe what to plan…"; else -> "Ask or instruct agent · / cmd · @ file" },
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    BasicTextField(
                        value, onChange, textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), maxLines = 8,
                        interactionSource = interaction,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
                    )
                }
            }
            // Bottom control strip: Model + Effort pill · Build/Plan · Permissions · Context · Send/Stop/Mic
            Row(
                Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val effortDisplay = effort.replaceFirstChar { it.uppercase() }
                    Surface(
                        onClick = onModel,
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = androidx.compose.foundation.BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (modelLabel == "Choose model") modelLabel else "$modelLabel · $effortDisplay",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = Mono,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 175.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    val modeDot = if (plan) MaterialTheme.colorScheme.primary else com.inyogeshwar.agentmt.app.theme.LocalExtra.current.success
                    Surface(
                        onClick = { onPlan(!plan) },
                        shape = RoundedCornerShape(50),
                        color = if (plan) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        border = androidx.compose.foundation.BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(modeDot))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                if (plan) "Plan" else "Build",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (plan) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    val thinkOn = !effort.equals("off", ignoreCase = true)
                    Surface(
                        onClick = onThinking,
                        shape = RoundedCornerShape(50),
                        color = if (thinkOn) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceContainer,
                        border = androidx.compose.foundation.BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    ) {
                        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.Psychology,
                                contentDescription = "Thinking: $effort",
                                modifier = Modifier.size(16.dp),
                                tint = if (thinkOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Box {
                        val permLabel = when (approvalMode) {
                            com.inyogeshwar.agentmt.data.prefs.ApprovalMode.AskWrites -> "Ask"
                            com.inyogeshwar.agentmt.data.prefs.ApprovalMode.AskAll -> "Ask all"
                            com.inyogeshwar.agentmt.data.prefs.ApprovalMode.AutoEdits -> "Edits"
                            com.inyogeshwar.agentmt.data.prefs.ApprovalMode.AutoAll -> "Auto"
                        }
                        Surface(
                            onClick = { permMenu = true },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = androidx.compose.foundation.BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        ) {
                            Row(Modifier.padding(start = 10.dp, end = 5.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(permLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                                Icon(Icons.Filled.KeyboardArrowDown, "Permission mode", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        DropdownMenu(permMenu, { permMenu = false }) {
                            com.inyogeshwar.agentmt.data.prefs.ApprovalMode.entries.forEach { m ->
                                DropdownMenuItem(
                                    text = { Text(m.label) },
                                    onClick = { permMenu = false; onApprovalMode(m) },
                                )
                            }
                        }
                    }
                    if (context != null) {
                        Spacer(Modifier.width(6.dp))
                        ContextChip(context, onContext)
                    }
                }
                Spacer(Modifier.width(8.dp))
                val canSend = value.isNotBlank() || hasAttachments
                if (running) {
                    if (canSend) {
                        RoundIconButton(onClick = onSend, container = MaterialTheme.colorScheme.onSurface,
                            icon = Icons.Filled.ArrowUpward, desc = "Add to task", tint = MaterialTheme.colorScheme.surface)
                        Spacer(Modifier.width(6.dp))
                    }
                    RoundIconButton(onClick = onStop, container = MaterialTheme.colorScheme.onSurface,
                        icon = Icons.Filled.Stop, desc = "Stop", tint = MaterialTheme.colorScheme.surface)
                } else if (!canSend) {
                    RoundIconButton(onClick = onVoice, container = MaterialTheme.colorScheme.surfaceContainerHighest,
                        icon = Icons.Outlined.Mic, desc = "Voice input", tint = MaterialTheme.colorScheme.onSurface)
                } else {
                    RoundIconButton(onClick = onSend, container = MaterialTheme.colorScheme.onSurface,
                        icon = Icons.Filled.ArrowUpward, desc = "Send", tint = MaterialTheme.colorScheme.surface)
                }
            }
        }
    }
}

/** Build / Plan segmented pill living inside the composer (saves a whole row of vertical space). */
@Composable
private fun ModeToggle(plan: Boolean, onPlan: (Boolean) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(false to "Build", true to "Plan").forEach { (isPlan, label) ->
            val sel = plan == isPlan
            Text(
                label, style = MaterialTheme.typography.labelLarge,
                color = if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (sel) MaterialTheme.colorScheme.surfaceContainerLow else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onPlan(isPlan) }.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun RoundIconButton(
    onClick: () -> Unit, container: androidx.compose.ui.graphics.Color, icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String, tint: androidx.compose.ui.graphics.Color, enabled: Boolean = true,
) {
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(container).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(19.dp)) }
}

/** Plain-text export of a chat, used by Copy / Share conversation. */
internal fun transcriptText(items: List<ChatItem>): String = buildString {
    items.forEach { it ->
        when (it) {
            is ChatItem.User -> append("You:\n").append(it.text).append("\n\n")
            is ChatItem.Assistant -> if (it.text.isNotBlank()) append("AgentMT:\n").append(it.text).append("\n\n")
            else -> {}
        }
    }
}.trim()

internal fun shareText(ctx: android.content.Context, subject: String, text: String) {
    val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
        .putExtra(android.content.Intent.EXTRA_SUBJECT, subject).putExtra(android.content.Intent.EXTRA_TEXT, text.take(90_000))
    runCatching { ctx.startActivity(android.content.Intent.createChooser(i, "Share").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
private fun PendingChip(a: Attachment, onRemove: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(attachmentIcon(a.kind), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(a.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
        IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.Close, "Remove", Modifier.size(14.dp)) }
    }
}

private val MENTION_RX = Regex("(^|\\s)@([^\\s@]*)$")
private val MENTION_SKIP_DIRS = setOf(".git", "build", ".gradle", "node_modules", ".idea", "__pycache__")

private fun scanProjectFiles(rootPath: String?): List<String> {
    if (rootPath.isNullOrBlank()) return emptyList()
    val root = java.io.File(rootPath)
    if (!root.isDirectory) return emptyList()
    val out = ArrayList<String>(120)
    fun walk(dir: java.io.File, depth: Int) {
        if (depth > 4 || out.size >= 150) return
        val children = dir.listFiles() ?: return
        for (f in children.sortedBy { it.name.lowercase() }) {
            if (out.size >= 150) return
            if (f.isDirectory) {
                if (f.name !in MENTION_SKIP_DIRS && !f.name.startsWith(".")) walk(f, depth + 1)
            } else {
                val rel = f.relativeToOrNull(root)?.path?.replace('\\', '/') ?: continue
                out += rel
            }
        }
    }
    walk(root, 0)
    return out
}

@Composable
private fun FileMentionPopup(files: List<String>, onPick: (String) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .heightIn(max = 220.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .verticalScroll(rememberScrollState()),
    ) {
        files.forEach { rel ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onPick(rel) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Description, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(
                    rel,
                    fontFamily = Mono,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SlashPopup(cmds: List<com.inyogeshwar.agentmt.agent.plugins.SlashCommand>, onPick: (com.inyogeshwar.agentmt.agent.plugins.SlashCommand) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).heightIn(max = 260.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
            cmds.take(20).forEachIndexed { i, c ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), modifier = Modifier.padding(horizontal = 14.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(c) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "/${c.name}",
                        fontFamily = Mono,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        c.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        c.source,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
