package com.inyogeshwar.agentmt.app

import androidx.compose.runtime.produceState
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.ui.graphics.asImageBitmap

import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Computer

import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.layout.heightIn

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.inyogeshwar.agentmt.app.theme.AgentMTTheme
import com.inyogeshwar.agentmt.core.ui.Logo
import com.inyogeshwar.agentmt.data.db.SessionRow
import com.inyogeshwar.agentmt.feature.chat.ChatScreen
import com.inyogeshwar.agentmt.feature.files.FileEditorScreen
import com.inyogeshwar.agentmt.feature.files.FilesScreen
import com.inyogeshwar.agentmt.feature.onboarding.OnboardingScreen
import com.inyogeshwar.agentmt.feature.docs.DocsScreen
import com.inyogeshwar.agentmt.feature.system.SystemScreen
import com.inyogeshwar.agentmt.feature.providers.ProviderEditScreen
import com.inyogeshwar.agentmt.feature.providers.ProvidersScreen
import com.inyogeshwar.agentmt.feature.runs.RunDetailScreen
import com.inyogeshwar.agentmt.feature.runs.RunsScreen
import com.inyogeshwar.agentmt.feature.settings.RulesScreen
import com.inyogeshwar.agentmt.feature.settings.SettingsScreen
import com.inyogeshwar.agentmt.feature.tools.McpEditScreen
import com.inyogeshwar.agentmt.feature.tools.SkillScreen
import com.inyogeshwar.agentmt.feature.tools.ToolsScreen
import com.inyogeshwar.agentmt.feature.tasks.TasksScreen
import com.inyogeshwar.agentmt.feature.tasks.NewTaskScreen
import com.inyogeshwar.agentmt.feature.routing.RoutingScreen
import com.inyogeshwar.agentmt.feature.routing.ProfileEditScreen
import com.inyogeshwar.agentmt.feature.backup.BackupScreen
import com.inyogeshwar.agentmt.core.ui.TagChip
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.ui.graphics.Color
import com.inyogeshwar.agentmt.core.ui.relativeTime
import kotlinx.coroutines.launch
import java.util.Calendar

object R0 {
    const val CHATS = "chats"
    const val CHAT = "chat?sid={sid}&pid={pid}"
    fun chat(sid: String? = null, pid: String? = null) = "chat?" + listOfNotNull(sid?.let { "sid=$it" }, pid?.let { "pid=$it" }).joinToString("&")
    const val ONBOARD = "onboarding"
    const val FILES = "files/{pid}"
    fun files(pid: String) = "files/$pid"
    const val GIT = "git/{pid}"
    fun git(pid: String) = "git/$pid"
    const val DIFF = "diff/{pid}"
    fun diff(pid: String) = "diff/$pid"
    const val EDITOR = "editor/{pid}?path={path}"
    fun editor(pid: String, path: String) = "editor/$pid?path=${Uri.encode(path)}"
    const val RUNS = "runs"
    const val RUN = "run/{id}"
    fun run(id: String) = "run/$id"
    const val TOOLS = "tools"
    const val MCP = "mcp?id={id}"
    fun mcp(id: String? = null) = if (id == null) "mcp" else "mcp?id=$id"
    const val SKILL = "skill?name={name}"
    fun skill(name: String? = null) = if (name == null) "skill" else "skill?name=${Uri.encode(name)}"
    const val PROVIDERS = "providers"
    const val PROVIDER = "provider?id={id}&preset={preset}"
    fun provider(id: String? = null, preset: String? = null) = "provider?" + listOfNotNull(id?.let { "id=$it" }, preset?.let { "preset=$it" }).joinToString("&")
    const val SETTINGS = "settings"
    const val SETTINGS_PROFILE = "settings/profile"
    const val SETTINGS_AGENT = "settings/agent"
    const val SETTINGS_PERMISSIONS = "settings/permissions"
    const val SETTINGS_GITHUB = "settings/github"
    const val SETTINGS_SERVICE_KEYS = "settings/service-keys"
    const val SETTINGS_APPEARANCE = "settings/appearance"
    const val OPENCODE = "settings/opencode"
    const val PROJECTS = "projects"
    const val CODE = "code"
    const val TOOLS_HUB = "tools/hub"
    const val REVERSE = "reverse"
    const val RULES = "rules"
    const val TASKS = "tasks"
    const val NEW_TASK = "tasks/new"
    const val ROUTING = "routing"
    const val PROFILE = "profile?id={id}"
    fun profile(id: String? = null) = if (id == null) "profile" else "profile?id=$id"
    const val BACKUP = "backup"
    const val VPS = "vps"
    const val LINUX = "linux"
    const val PC = "pc"
    const val BROWSER = "browser"
    const val BROWSER_SETTINGS = "browser/settings"
    const val EXTENSIONS = "browser/extensions"
    const val LICENSES = "licenses"
    const val DOCS = "docs"
    const val SYSTEM = "system"
    const val USAGE = "usage"
    const val TROUBLESHOOT = "troubleshoot"
    const val DEV = "dev?pid={pid}"
    fun dev(pid: String? = null) = if (pid == null) "dev" else "dev?pid=$pid"
    const val TERMINAL = "terminal?pid={pid}"
    fun terminal(pid: String? = null) = if (pid == null) "terminal" else "terminal?pid=$pid"
}

@Composable
fun AgentMTApp(c: AppContainer) {
    val crashCtx = androidx.compose.ui.platform.LocalContext.current
    var crash by remember { mutableStateOf(com.inyogeshwar.agentmt.core.CrashReporter.pending(crashCtx)) }
    crash?.let { report ->
        val clip = androidx.compose.ui.platform.LocalClipboardManager.current
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            title = { Text("AgentMT closed unexpectedly") },
            text = {
                androidx.compose.foundation.layout.Column {
                    Text("Here's what happened last time. Copy it and send it to the developer so it can be fixed.", style = MaterialTheme.typography.bodyMedium)
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(report.take(4000), fontFamily = com.inyogeshwar.agentmt.app.theme.Mono, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.heightIn(max = 320.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()))
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = {
                clip.setText(androidx.compose.ui.text.AnnotatedString(report)); com.inyogeshwar.agentmt.core.CrashReporter.clear(crashCtx); crash = null
            }) { Text("Copy & close") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { com.inyogeshwar.agentmt.core.CrashReporter.clear(crashCtx); crash = null }) { Text("Dismiss") } },
        )
    }

    val settings by c.settings.state.collectAsState()
    AgentMTTheme(settings.theme, settings.dynamicColor, settings.palette) {
        val nav = rememberNavController()
        val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        val ctx = androidx.compose.ui.platform.LocalContext.current
        LaunchedEffect(settings.onboarded) {
            // Fix: this used to fire on every launch, re-prompting users who had already answered.
            if (settings.onboarded && Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                val ui = ctx.getSharedPreferences("ui_state", android.content.Context.MODE_PRIVATE)
                if (!ui.getBoolean("notifAsked", false)) { ui.edit().putBoolean("notifAsked", true).apply(); notif.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
        Box(Modifier.fillMaxSize()) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            AppNav(c, nav, startOnboarding = !settings.onboarded, userName = settings.userName, userPhoto = settings.userPhotoPath)
        }
        // Branded animated splash, once per cold start (survives rotation, skipped by a tap).
        var splash by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Build.FINGERPRINT != "robolectric") }
        if (splash) com.inyogeshwar.agentmt.core.ui.BrandSplash(onFinished = { splash = false })
        }
    }
}

@Composable
private fun AppNav(c: AppContainer, nav: NavHostController, startOnboarding: Boolean, userName: String, userPhoto: String) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val entry by nav.currentBackStackEntryAsState()
    val currentRoute = entry?.destination?.route
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(currentRoute, drawer.isOpen) {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }
    val onChat = currentRoute == R0.CHATS || currentRoute == R0.CHAT || currentRoute == R0.PROJECTS ||
        currentRoute == R0.CODE || currentRoute == R0.TOOLS_HUB
    val sessions by remember { c.db.sessions().observeAll() }.collectAsState(initial = emptyList())
    // Only the set of running chats matters here; streaming text updates no longer recompose the whole nav + drawer.
    val runningSids by remember { c.engine.live.map { m -> m.filterValues { it.running }.keys }.distinctUntilChanged() }.collectAsState(initial = emptySet())
    val links by remember { c.db.tags().observeLinks() }.collectAsState(initial = emptyList())
    val projects by remember { c.db.projects().observeAll() }.collectAsState(initial = emptyList())
    var showOpenProject by remember { mutableStateOf(false) }
    var activeSid by remember { mutableStateOf<String?>(null) }
    val back: () -> Unit = { nav.popBackStack() }
    val pcEnabled by c.pc.enabled.collectAsState()
    val pcActive by c.pc.activeId.collectAsState()
    val pcList by c.pc.pcs.collectAsState()
    val pcLabel = if (pcEnabled) pcList.firstOrNull { it.id == pcActive }?.name ?: "This phone" else "This phone"

    fun goChat(sid: String?, pid: String? = null) {
        activeSid = sid
        nav.navigate(R0.chat(sid, pid)) { popUpTo(nav.graph.id) { inclusive = true }; launchSingleTop = false }
        scope.launch { drawer.close() }
    }

    fun goTab(tab: com.inyogeshwar.agentmt.feature.chat.NavTab) {
        val route = when (tab) {
            com.inyogeshwar.agentmt.feature.chat.NavTab.Chats -> R0.chat(activeSid)
            com.inyogeshwar.agentmt.feature.chat.NavTab.Projects -> R0.PROJECTS
            com.inyogeshwar.agentmt.feature.chat.NavTab.Code -> R0.CODE
            com.inyogeshwar.agentmt.feature.chat.NavTab.Tools -> R0.TOOLS_HUB
        }
        nav.navigate(route) {
            popUpTo(nav.graph.id) { inclusive = true }
            launchSingleTop = true
        }
    }

    val openSessionRequest by c.pendingOpenSession.collectAsState()
    LaunchedEffect(openSessionRequest) {
        openSessionRequest?.let { sid ->
            c.pendingOpenSession.value = null
            goChat(sid)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        // Swipe to open only from chat (other screens use horizontal gestures), but always allow swiping it closed.
        gesturesEnabled = onChat || drawer.isOpen,
        drawerContent = {
            Drawer(
                sessions = sessions, projects = projects, activeSid = activeSid, running = runningSids,
                onNewInProject = { goChat(null, it) },
                onOpenProject = { showOpenProject = true },
                onProjectFiles = { scope.launch { drawer.close() }; nav.navigate(R0.files(it)) },
                onRenameProject = { p, n -> scope.launch { c.db.projects().rename(p.id, n.trim().ifEmpty { p.name }) } },
                onRemoveProject = { p -> scope.launch {
                    val general = c.defaultProject()
                    if (p.id != general.id) { c.db.sessions().moveAll(p.id, general.id); c.db.projects().delete(p.id) }
                } },
                onMoveChat = { s, p -> scope.launch { c.db.sessions().setProject(s.id, p.id) } },
                tagsBySession = remember(links) { links.filter { it.kind == "session" }.groupBy({ it.ref }, { it.tag }) },
                onNew = { goChat(null) }, onOpen = { goChat(it) },
                onPin = { s -> scope.launch { c.db.sessions().setPinned(s.id, !s.pinned) } },
                onArchive = { s -> scope.launch { c.db.sessions().setArchived(s.id, !s.archived) } },
                onNav = { route -> scope.launch { drawer.close() }; nav.navigate(route) },
                currentProjectId = sessions.firstOrNull { it.id == activeSid }?.projectId ?: sessions.firstOrNull()?.projectId,
                onRename = { s, t -> scope.launch { c.db.sessions().rename(s.id, t.trim().ifEmpty { "Chat" }, System.currentTimeMillis()) } },
                onDelete = { s ->
                    scope.launch {
                        runCatching { c.engine.stop(s.id) }
                        c.db.sessions().delete(s.id); c.db.messages().clear(s.id)
                        if (s.id == activeSid) goChat(null)
                    }
                },
                userName = userName, userPhotoPath = userPhoto,
                pcLabel = pcLabel,
            )
        },
    ) {
        if (showOpenProject) com.inyogeshwar.agentmt.feature.projects.ProjectPickerSheet(c, projects, null,
            onPick = { p -> showOpenProject = false; goChat(null, p.id) }) { showOpenProject = false }
        val initialRoute = remember { if (startOnboarding) R0.ONBOARD else R0.CHATS }
        NavHost(nav, startDestination = initialRoute,
            enterTransition = { fadeIn(androidx.compose.animation.core.tween(120)) },
            exitTransition = { fadeOut(androidx.compose.animation.core.tween(90)) },
            popEnterTransition = { fadeIn(androidx.compose.animation.core.tween(110)) },
            popExitTransition = { fadeOut(androidx.compose.animation.core.tween(90)) },
        ) {
            composable(R0.ONBOARD) {
                OnboardingScreen(c, onDone = { goChat(null) }, onAddProvider = { preset -> nav.navigate(R0.provider(preset = preset)) })
            }
            composable(R0.CHATS) {
                com.inyogeshwar.agentmt.feature.chat.ChatsHomeScreen(
                    c = c,
                    onOpenDrawer = { scope.launch { drawer.open() } },
                    onOpenSession = { sid -> goChat(sid) },
                    onNewSessionInProject = { pid -> goChat(null, pid) },
                    onOpenBrowser = { nav.navigate(R0.BROWSER) },
                    onOpenSettings = { nav.navigate(R0.SETTINGS) },
                    onOpenOpenCode = { nav.navigate(R0.OPENCODE) },
                    onOpenProviders = { nav.navigate(R0.PROVIDERS) },
                    onOpenBackup = { nav.navigate(R0.BACKUP) },
                )
            }
            composable(R0.CHAT, arguments = listOf(navArgument("sid") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("pid") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                val sid = e.arguments?.getString("sid")
                val pid = e.arguments?.getString("pid")
                LaunchedEffect(sid) { activeSid = sid }
                ChatScreen(
                    c, sid, projectId = pid,
                    onOpenDrawer = { scope.launch { drawer.open() } },
                    onBackToChats = {
                        nav.navigate(R0.CHATS) { popUpTo(nav.graph.id) { inclusive = true }; launchSingleTop = true }
                    },
                    onNewChat = { goChat(null) },
                    onOpenProviders = { nav.navigate(R0.PROVIDERS) },
                    onOpenFiles = { nav.navigate(R0.files(it)) },
                    onOpenBrowser = { nav.navigate(R0.BROWSER) },
                    onOpenSettings = { nav.navigate(R0.SETTINGS) },
                    onOpenGit = { nav.navigate(R0.git(it)) },
                    onOpenDiff = { nav.navigate(R0.diff(it)) },
                    onOpenRules = { nav.navigate(R0.RULES) },
                    onSessionCreated = { activeSid = it },
                    onNavigate = { nav.navigate(it) },
                )
            }
            composable(R0.PROJECTS) {
                com.inyogeshwar.agentmt.feature.projects.ProjectsScreen(
                    c = c,
                    onOpenDrawer = { scope.launch { drawer.open() } },
                    onOpenProject = { p -> goChat(null, p.id) },
                    onOpenFiles = { nav.navigate(R0.files(it)) },
                    onTab = null,
                )
            }
            composable(R0.CODE) {
                com.inyogeshwar.agentmt.feature.code.CodeHubScreen(
                    c = c,
                    onOpenDrawer = { scope.launch { drawer.open() } },
                    onNavigate = { nav.navigate(it) },
                    onTab = null,
                )
            }
            composable(R0.TOOLS_HUB) {
                ToolsScreen(
                    c = c,
                    onBack = back,
                    onMcp = { nav.navigate(R0.mcp(it)) },
                    onSkill = { nav.navigate(R0.skill(it)) },
                )
            }
            composable(R0.FILES) { e ->
                val pid = e.arguments!!.getString("pid")!!
                FilesScreen(c, pid, onBack = back, onOpenFile = { nav.navigate(R0.editor(pid, it)) })
            }
            composable(R0.GIT) { e ->
                val pid = e.arguments!!.getString("pid")!!
                com.inyogeshwar.agentmt.feature.git.GitScreen(c, pid, onBack = back, onReviewDiff = { nav.navigate(R0.diff(pid)) })
            }
            composable(R0.DIFF) { e ->
                val pid = e.arguments!!.getString("pid")!!
                com.inyogeshwar.agentmt.feature.git.DiffReviewScreen(c, pid, onBack = back)
            }
            composable(R0.EDITOR, arguments = listOf(navArgument("path") { type = NavType.StringType; defaultValue = "" })) { e ->
                FileEditorScreen(c, e.arguments!!.getString("pid")!!, e.arguments!!.getString("path").orEmpty(), onBack = back)
            }
            composable(R0.RUNS) { RunsScreen(c, onBack = back, onOpen = { nav.navigate(R0.run(it)) }) }
            composable(R0.RUN) { e -> RunDetailScreen(c, e.arguments!!.getString("id")!!, onBack = back, onOpenChat = { goChat(it) }) }
            composable(R0.TOOLS) {
                ToolsScreen(
                    c = c,
                    onBack = back,
                    onMcp = { nav.navigate(R0.mcp(it)) },
                    onSkill = { nav.navigate(R0.skill(it)) },
                )
            }
            composable(R0.MCP, arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                McpEditScreen(c, e.arguments?.getString("id"), onBack = back)
            }
            composable(R0.SKILL, arguments = listOf(navArgument("name") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                SkillScreen(c, e.arguments?.getString("name"), onBack = back)
            }
            composable(R0.PROVIDERS) { ProvidersScreen(c, onBack = back, onEdit = { id, preset -> nav.navigate(R0.provider(id, preset)) }, onRouting = { nav.navigate(R0.ROUTING) }) }
            composable(R0.TASKS) { TasksScreen(c, onBack = back, onOpen = { goChat(it) }, onNew = { nav.navigate(R0.NEW_TASK) }) }
            composable(R0.NEW_TASK) { NewTaskScreen(c, onBack = back, onCreated = { goChat(it) }) }
            composable(R0.ROUTING) { RoutingScreen(c, onBack = back, onProfile = { nav.navigate(R0.profile(it)) }) }
            composable(R0.PROFILE, arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                ProfileEditScreen(c, e.arguments?.getString("id"), onBack = back)
            }
            composable(R0.BACKUP) { BackupScreen(c, onBack = back) }
            composable(R0.VPS) { com.inyogeshwar.agentmt.feature.vps.VpsScreen(c, onBack = back) }
            composable(R0.TERMINAL, arguments = listOf(navArgument("pid") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                val pid = e.arguments?.getString("pid")
                val dir by produceState<java.io.File?>(null, pid) {
                    value = java.io.File((pid?.let { c.db.projects().get(it) } ?: c.defaultProject()).path)
                }
                dir?.let { com.inyogeshwar.agentmt.feature.terminal.TerminalScreen(c, it, onBack = back, onLinux = { nav.navigate(R0.LINUX) }) }
            }
            composable(R0.LINUX) { com.inyogeshwar.agentmt.feature.linux.LinuxScreen(c, onBack = back, onTerminal = { nav.navigate(R0.terminal(null)) }, onDev = { nav.navigate(R0.dev(null)) }) }
            composable(R0.DEV, arguments = listOf(navArgument("pid") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                val pid = e.arguments?.getString("pid")
                com.inyogeshwar.agentmt.feature.dev.DevScreen(
                    c, pid,
                    onBack = back,
                    onTerminal = { nav.navigate(R0.terminal(pid)) },
                    onLinux = { nav.navigate(R0.LINUX) },
                    onOpenBrowser = { url -> c.browser.newTab(url, select = true); nav.navigate(R0.BROWSER) },
                )
            }
            composable(R0.PC) { com.inyogeshwar.agentmt.feature.pc.PcScreen(c, onBack = back) }
            composable(R0.DOCS) { DocsScreen(onBack = back) }
            composable(R0.SYSTEM) { SystemScreen(c, onBack = back) }
            composable(R0.TROUBLESHOOT) { com.inyogeshwar.agentmt.feature.system.TroubleshootScreen(c, onBack = back) }
            composable(R0.LICENSES) { com.inyogeshwar.agentmt.feature.settings.LicensesScreen(onBack = back) }
            composable(R0.BROWSER) { com.inyogeshwar.agentmt.feature.browser.BrowserScreen(c, onBack = back, onExtensions = { nav.navigate(R0.EXTENSIONS) }) }
            composable(R0.BROWSER_SETTINGS) {
                com.inyogeshwar.agentmt.feature.browser.BrowserSettingsScreen(
                    c,
                    onBack = back,
                    onOpenBrowser = { nav.navigate(R0.BROWSER) },
                    onExtensions = { nav.navigate(R0.EXTENSIONS) },
                )
            }
            composable(R0.EXTENSIONS) { com.inyogeshwar.agentmt.feature.browser.ExtensionsScreen(c, onBack = back,
                onBrowse = { u -> c.browser.newTab(u, select = true); nav.popBackStack() }) }
            composable(R0.PROVIDER, arguments = listOf(
                navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("preset") { type = NavType.StringType; nullable = true; defaultValue = null },
            )) { e -> ProviderEditScreen(c, e.arguments?.getString("id"), e.arguments?.getString("preset"), onBack = back) }
            composable(R0.SETTINGS) {
                SettingsScreen(
                    c = c,
                    onBack = back,
                    onProfile = { nav.navigate(R0.SETTINGS_PROFILE) },
                    onProviders = { nav.navigate(R0.PROVIDERS) },
                    onRouting = { nav.navigate(R0.ROUTING) },
                    onUsage = { nav.navigate(R0.USAGE) },
                    onAgent = { nav.navigate(R0.SETTINGS_AGENT) },
                    onOpenCode = { nav.navigate(R0.OPENCODE) },
                    onPermissions = { nav.navigate(R0.SETTINGS_PERMISSIONS) },
                    onTools = { nav.navigate(R0.TOOLS) },
                    onPc = { nav.navigate(R0.PC) },
                    onVps = { nav.navigate(R0.VPS) },
                    onLinux = { nav.navigate(R0.LINUX) },
                    onDev = { nav.navigate(R0.dev(null)) },
                    onReverseEng = { nav.navigate(R0.REVERSE) },
                    onBrowser = { nav.navigate(R0.BROWSER_SETTINGS) },
                    onGitHub = { nav.navigate(R0.SETTINGS_GITHUB) },
                    onServiceKeys = { nav.navigate(R0.SETTINGS_SERVICE_KEYS) },
                    onAppearance = { nav.navigate(R0.SETTINGS_APPEARANCE) },
                    onBackup = { nav.navigate(R0.BACKUP) },
                    onDocs = { nav.navigate(R0.DOCS) },
                    onSystem = { nav.navigate(R0.SYSTEM) },
                    onTroubleshoot = { nav.navigate(R0.TROUBLESHOOT) },
                    onLicenses = { nav.navigate(R0.LICENSES) },
                )
            }
            composable(R0.SETTINGS_PROFILE) {
                com.inyogeshwar.agentmt.feature.settings.ProfileSettingsScreen(c, onBack = back)
            }
            composable(R0.SETTINGS_AGENT) {
                com.inyogeshwar.agentmt.feature.settings.AgentSettingsScreen(c, onBack = back, onTasks = { nav.navigate(R0.TASKS) })
            }
            composable(R0.SETTINGS_PERMISSIONS) {
                com.inyogeshwar.agentmt.feature.settings.PermissionsSettingsScreen(c, onBack = back, onRules = { nav.navigate(R0.RULES) })
            }
            composable(R0.SETTINGS_GITHUB) {
                com.inyogeshwar.agentmt.feature.settings.GitHubScreen(c, onBack = back, onProjectCloned = { pid -> goChat(null, pid) })
            }
            composable(R0.SETTINGS_SERVICE_KEYS) {
                com.inyogeshwar.agentmt.feature.settings.ServiceKeysSettingsScreen(c, onBack = back)
            }
            composable(R0.SETTINGS_APPEARANCE) {
                com.inyogeshwar.agentmt.feature.settings.AppearanceSettingsScreen(c, onBack = back)
            }
            composable(R0.OPENCODE) {
                com.inyogeshwar.agentmt.feature.settings.OpenCodeSettingsScreen(c, onBack = back)
            }
            composable(R0.REVERSE) { com.inyogeshwar.agentmt.feature.settings.ReverseEngScreen(c, onBack = back) }
            composable(R0.RULES) { RulesScreen(c, onBack = back) }
            composable(R0.USAGE) { com.inyogeshwar.agentmt.feature.usage.UsageScreen(c, onBack = back) }
        }
    }
}

private fun matchesQuery(s: SessionRow, q: String, tagsBySession: Map<String, List<String>>): Boolean {
    val needle = q.trim()
    if (needle.isEmpty()) return true
    return if (needle.startsWith("#")) tagsBySession[s.id].orEmpty().any { it.startsWith(needle.drop(1), true) }
    else s.title.contains(needle, true) || s.projectName.contains(needle, true) || tagsBySession[s.id].orEmpty().any { it.contains(needle, true) }
}

@Composable
private fun SortPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Drawer(
    sessions: List<SessionRow>, projects: List<com.inyogeshwar.agentmt.data.db.ProjectEntity>, activeSid: String?, running: Set<String>, tagsBySession: Map<String, List<String>>,
    onNewInProject: (String) -> Unit, onOpenProject: () -> Unit, onProjectFiles: (String) -> Unit,
    onRenameProject: (com.inyogeshwar.agentmt.data.db.ProjectEntity, String) -> Unit,
    onRemoveProject: (com.inyogeshwar.agentmt.data.db.ProjectEntity) -> Unit,
    onMoveChat: (SessionRow, com.inyogeshwar.agentmt.data.db.ProjectEntity) -> Unit,
    onNew: () -> Unit, onOpen: (String) -> Unit, onPin: (SessionRow) -> Unit, onArchive: (SessionRow) -> Unit,
    onNav: (String) -> Unit, currentProjectId: String?,
    onRename: (SessionRow, String) -> Unit, onDelete: (SessionRow) -> Unit, userName: String, userPhotoPath: String,
    pcLabel: String = "This phone",
) {
    var q by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<Pair<SessionRow, String>?>(null) }
    var deleting by remember { mutableStateOf<SessionRow?>(null) }
    var moving by remember { mutableStateOf<SessionRow?>(null) }
    var byDate by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var collapsed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(listOf<String>()) }
    var archivedOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    // Responsive: ~86% of a phone's width, never wider than 340dp (tablets / landscape).
    val drawerWidth = minOf(cfg.screenWidthDp * 0.86f, 340f).dp
    val liveSessions = remember(sessions) { sessions.filter { !it.archived } }
    val archivedSessions = remember(sessions) { sessions.filter { it.archived } }
    // Filtering only re-runs when the list, query or tags change, not on every drawer frame.
    val filtered = remember(liveSessions, q, tagsBySession) { liveSessions.filter { matchesQuery(it, q, tagsBySession) } }
    val archivedFiltered = remember(archivedSessions, q, tagsBySession) { archivedSessions.filter { matchesQuery(it, q, tagsBySession) } }
    val activePid = liveSessions.firstOrNull { it.id == activeSid }?.projectId
    // Projects ordered by their newest chat, then by when they were opened; projects without chats still show.
    // While searching, order by the best match so the chat you typed lands at the top, in its own project.
    val groups: List<Pair<String, List<SessionRow>>> = remember(filtered, projects, byDate, q) {
        if (byDate || q.isNotBlank()) {
            if (q.isNotBlank()) {
                val g = filtered.groupBy { it.projectId }
                val order = g.keys.sortedByDescending { pid -> g[pid]!!.maxOf { it.updatedAt } }
                order.map { pid -> "p:$pid" to g[pid]!!.sortedByDescending { it.updatedAt } }
            } else {
                val g = filtered.groupBy { s -> if (s.pinned) "Pinned" else dayBucket(s.updatedAt) }
                listOf("Pinned", "Today", "Yesterday", "Previous 7 days", "Older").mapNotNull { k -> g[k]?.let { "d:$k" to it } }
            }
        } else {
            val pinned = filtered.filter { it.pinned }
            val byProject = filtered.filter { !it.pinned }.groupBy { it.projectId }
            val order = projects.sortedByDescending { p -> maxOf(byProject[p.id]?.firstOrNull()?.updatedAt ?: 0L, p.lastOpenedAt) }
            (if (pinned.isEmpty()) emptyList() else listOf("d:Pinned" to pinned)) + order.map { p -> "p:${p.id}" to byProject[p.id].orEmpty() }
        }
    }
    ModalDrawerSheet(
        modifier = Modifier.width(drawerWidth),
        drawerContainerColor = MaterialTheme.colorScheme.background,
        drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // ---- Brand header with live · on-device status
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Logo(32.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("AgentMT", style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .background(com.inyogeshwar.agentmt.app.theme.LocalExtra.current.success),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("live · on-device", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            // ---- New chat (dark pill) · Open project
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.onSurface).clickable(onClick = onNew)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.EditNote, null, tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("New chat", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.surface, maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable(onClick = onOpenProject).padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.CreateNewFolder, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(6.dp))
                    Text("Project", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                }
            }
            // ---- Search
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) Text("Search chats, projects or #tag", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    BasicTextField(q, { q = it }, singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth())
                }
                if (q.isNotEmpty()) Box(Modifier.size(24.dp).clip(RoundedCornerShape(50)).clickable { q = "" }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Close, "Clear search", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // ---- Workspace places: Terminal, Files directly; Tasks, Runs, Dev and Browser under More.
            var moreOpen by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                QuickAction(Icons.Outlined.Terminal, "Terminal", Modifier.weight(1f)) { onNav(R0.terminal(currentProjectId)) }
                QuickAction(Icons.Outlined.FolderOpen, "Files", Modifier.weight(1f)) {
                    currentProjectId?.let(onProjectFiles) ?: onOpenProject()
                }
                QuickAction(Icons.Filled.MoreHoriz, "More", Modifier.weight(1f)) { moreOpen = !moreOpen }
            }
            if (moreOpen) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)) {
                    QuickAction(Icons.Outlined.Checklist, "Tasks", Modifier.weight(1f)) { onNav(R0.TASKS) }
                    QuickAction(Icons.Outlined.History, if (running.isEmpty()) "Runs" else "Runs · ${running.size}", Modifier.weight(1f)) { onNav(R0.RUNS) }
                    QuickAction(Icons.Outlined.Code, "Dev", Modifier.weight(1f)) { onNav(R0.dev(currentProjectId)) }
                    QuickAction(Icons.Outlined.Language, "Browser", Modifier.weight(1f)) { onNav(R0.BROWSER) }
                    QuickAction(Icons.Outlined.Description, "Git", Modifier.weight(1f)) {
                        val pid = currentProjectId ?: projects.firstOrNull()?.id
                        if (pid != null) onNav(R0.git(pid)) else onOpenProject()
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (byDate) "Chats by date" else "Projects", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (q.isBlank()) {
                    SortPill("Projects", selected = !byDate) { byDate = false }
                    Spacer(Modifier.width(4.dp))
                    SortPill("Date", selected = byDate) { byDate = true }
                }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 2.dp, bottom = 8.dp)) {
                if (filtered.isEmpty() && (q.isNotBlank() || byDate)) item(key = "empty") {
                    val msg = when {
                        liveSessions.isEmpty() && archivedSessions.isEmpty() -> "No chats yet. Start one and it shows up here."
                        q.isNotBlank() && archivedFiltered.isNotEmpty() -> "No active chats match “$q” — ${archivedFiltered.size} archived match below."
                        liveSessions.isEmpty() -> "No active chats. Open Archived below or start a new chat."
                        else -> "No chats match “$q”."
                    }
                    Text(msg, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp))
                }
                groups.forEach { (gk, list) ->
                    val project = if (gk.startsWith("p:")) projects.firstOrNull { "p:${it.id}" == gk } else null
                    val isCollapsed = project != null && project.id in collapsed && project.id != activePid
                    item(key = "g$gk") {
                        if (project == null) Text(gk.removePrefix("d:"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 24.dp, top = 14.dp, bottom = 4.dp))
                        else ProjectHeader(project, list.size, isCollapsed, running = list.any { it.id in running },
                            onToggle = { collapsed = if (project.id in collapsed) collapsed - project.id else collapsed + project.id },
                            onNew = { onNewInProject(project.id) }, onFiles = { onProjectFiles(project.id) },
                            onRename = { onRenameProject(project, it) }, onRemove = { onRemoveProject(project) })
                    }
                    if (!isCollapsed) items(list, key = { it.id }) { s ->
                        DrawerChatRow(
                            s = s, selected = s.id == activeSid, indentStart = if (project != null) 22 else 12,
                            showProject = project == null, running = s.id in running, pinnedVisible = true,
                            tags = tagsBySession[s.id].orEmpty(), projects = projects,
                            onOpen = { onOpen(s.id) }, onPin = { onPin(s) },
                            onRename = { renaming = s to s.title }, onMove = { moving = s },
                            onArchive = { onArchive(s) }, onDelete = { deleting = s },
                        )
                    }
                    if (!isCollapsed && project != null && list.isEmpty()) item(key = "e$gk") {
                        Text("No chats yet", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 46.dp, top = 2.dp, bottom = 6.dp))
                    }
                }
                if (archivedSessions.isNotEmpty() && (q.isBlank() || archivedFiltered.isNotEmpty())) {
                    val archCount = if (q.isBlank()) archivedSessions.size else archivedFiltered.size
                    item(key = "archived-header") {
                        val rot by androidx.compose.animation.core.animateFloatAsState(if (archivedOpen || q.isNotBlank()) 0f else -90f, label = "archChev")
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
                                .clickable { archivedOpen = !archivedOpen }.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.ExpandMore, null, Modifier.size(18.dp).graphicsLayer { rotationZ = rot }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Outlined.Archive, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(8.dp))
                            Text("Archived", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            Text("$archCount", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (archivedOpen || q.isNotBlank()) items(if (q.isNotBlank()) archivedFiltered else archivedSessions, key = { "arch-${it.id}" }) { s ->
                        DrawerChatRow(
                            s = s, selected = s.id == activeSid, indentStart = 12,
                            showProject = true, running = s.id in running, pinnedVisible = false,
                            tags = tagsBySession[s.id].orEmpty(), projects = projects,
                            onOpen = { onOpen(s.id) }, onPin = null,
                            onRename = { renaming = s to s.title }, onMove = { moving = s },
                            onArchive = { onArchive(s) }, onDelete = { deleting = s },
                        )
                    }
                }
            }
            // ---- Footer: profile → Settings (the one entry point to settings)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp)).clickable { onNav(R0.SETTINGS) }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(userName, userPhotoPath, 32.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(userName.ifBlank { "You" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (pcLabel != "This phone") "Settings · PC $pcLabel" else "Settings", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Outlined.Settings, "Settings", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    renaming?.let { (s, t) ->
        androidx.compose.material3.AlertDialog(onDismissRequest = { renaming = null }, title = { Text("Rename chat") },
            text = { androidx.compose.material3.OutlinedTextField(t, { renaming = s to it }, singleLine = true) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { onRename(s, t); renaming = null }) { Text("Save") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { renaming = null }) { Text("Cancel") } })
    }
    moving?.let { s ->
        androidx.compose.material3.AlertDialog(onDismissRequest = { moving = null }, title = { Text("Move “${s.title}” to") },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(projects.filter { it.id != s.projectId }, key = { it.id }) { p ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onMoveChat(s, p); moving = null }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Folder, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp)); Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {}, dismissButton = { androidx.compose.material3.TextButton(onClick = { moving = null }) { Text("Cancel") } })
    }
    deleting?.let { s ->
        com.inyogeshwar.agentmt.core.ui.ConfirmDialog("Delete chat?", "“${s.title}” will be removed. Files in the project are not touched.", "Delete", true,
            onConfirm = { onDelete(s) }, onDismiss = { deleting = null })
    }
}

/**
 * One chat row in the drawer: title, project/time/task meta, tag chips, running spinner, pin marker and the row menu.
 * The menu is always reachable (pinned and running chats included), anchored to this row.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.DrawerChatRow(
    s: SessionRow, selected: Boolean, indentStart: Int, showProject: Boolean, running: Boolean, pinnedVisible: Boolean,
    tags: List<String>, projects: List<com.inyogeshwar.agentmt.data.db.ProjectEntity>,
    onOpen: () -> Unit, onPin: (() -> Unit)?, onRename: () -> Unit, onMove: () -> Unit,
    onArchive: () -> Unit, onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(Modifier.animateItem()) {
        Row(
            Modifier.fillMaxWidth().padding(start = indentStart.dp, end = 12.dp, top = 1.dp, bottom = 1.dp).clip(RoundedCornerShape(12.dp))
                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.13f) else Color.Transparent)
                .combinedClickable(
                    onClick = onOpen,
                    onLongClick = {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        menu = true
                    },
                )
                .padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (s.kind == "task") {
                Box(
                    Modifier.size(22.dp).clip(RoundedCornerShape(7.dp))
                        .background(com.inyogeshwar.agentmt.feature.chat.statusTint(s.status).copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Checklist, "Task", Modifier.size(14.dp), tint = com.inyogeshwar.agentmt.feature.chat.statusTint(s.status))
                }
            } else {
                Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    s.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val meta = buildList {
                        if (showProject) add(s.projectName)
                        if (s.kind == "task") add(s.status)
                        add(relativeTime(s.updatedAt))
                    }.joinToString(" · ")
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    tags.take(2).forEach { TagChip(it, Modifier.padding(start = 6.dp)) }
                }
            }
            if (running) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.padding(horizontal = 4.dp).size(14.dp), strokeWidth = 1.6.dp, color = MaterialTheme.colorScheme.secondary)
            }
            if (pinnedVisible && s.pinned) {
                Icon(Icons.Filled.PushPin, "Pinned", Modifier.padding(horizontal = 4.dp).size(14.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(50)).clickable { menu = true }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.MoreVert, "Chat options", Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
            if (onPin != null) androidx.compose.material3.DropdownMenuItem({ Text(if (s.pinned) "Unpin" else "Pin") }, leadingIcon = { Icon(Icons.Filled.PushPin, null) },
                onClick = { menu = false; onPin() })
            androidx.compose.material3.DropdownMenuItem({ Text("Rename") }, leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                onClick = { menu = false; onRename() })
            if (projects.size > 1) androidx.compose.material3.DropdownMenuItem({ Text("Move to project") }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null) },
                onClick = { menu = false; onMove() })
            androidx.compose.material3.DropdownMenuItem({ Text(if (s.archived) "Unarchive" else "Archive") },
                leadingIcon = { Icon(if (s.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, null) },
                onClick = { menu = false; onArchive() })
            androidx.compose.material3.DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { menu = false; onDelete() })
        }
    }
}

/** A project's row in the drawer: collapse, new chat inside it, and a small menu. */
@Composable
private fun ProjectHeader(
    p: com.inyogeshwar.agentmt.data.db.ProjectEntity, count: Int, collapsed: Boolean, running: Boolean,
    onToggle: () -> Unit, onNew: () -> Unit, onFiles: () -> Unit, onRename: (String) -> Unit, onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf<String?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    val rot by androidx.compose.animation.core.animateFloatAsState(if (collapsed) -90f else 0f, label = "chev")
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 8.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onToggle)
        .padding(start = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.ExpandMore, if (collapsed) "Expand" else "Collapse", Modifier.size(18.dp).graphicsLayer { rotationZ = rot },
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Icon(if (collapsed) Icons.Outlined.Folder else Icons.Outlined.FolderOpen, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (count > 0) Text("  $count", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (running) { Spacer(Modifier.width(6.dp)); androidx.compose.material3.CircularProgressIndicator(Modifier.size(10.dp), strokeWidth = 1.4.dp) }
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onNew), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Add, "New chat in ${p.name}", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).clickable { menu = true }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.MoreHoriz, "Project options", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                androidx.compose.material3.DropdownMenuItem({ Text("Files") }, leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) }, onClick = { menu = false; onFiles() })
                androidx.compose.material3.DropdownMenuItem({ Text("Rename") }, leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) }, onClick = { menu = false; rename = p.name })
                androidx.compose.material3.DropdownMenuItem({ Text("Remove from list") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) }, onClick = { menu = false; confirmRemove = true })
            }
        }
    }
    rename?.let { t ->
        androidx.compose.material3.AlertDialog(onDismissRequest = { rename = null }, title = { Text("Rename project") },
            text = { androidx.compose.material3.OutlinedTextField(t, { rename = it }, singleLine = true) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { onRename(t); rename = null }) { Text("Save") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { rename = null }) { Text("Cancel") } })
    }
    if (confirmRemove) com.inyogeshwar.agentmt.core.ui.ConfirmDialog("Remove “${p.name}”?",
        "The project leaves this list and its chats move to General. Nothing in the folder is deleted.", "Remove", true,
        onConfirm = { confirmRemove = false; onRemove() }, onDismiss = { confirmRemove = false })
}

@Composable
private fun QuickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.padding(horizontal = 4.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Round avatar: user's initial on a soft accent tint (profile photo intentionally removed). */
@Composable
fun UserAvatar(name: String, photoPath: String, size: androidx.compose.ui.unit.Dp) {
    Box(
        Modifier.size(size).clip(androidx.compose.foundation.shape.CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().firstOrNull()?.uppercase() ?: "A",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

private fun dayBucket(ts: Long): String {
    val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    val today = cal.timeInMillis
    return when {
        ts >= today -> "Today"
        ts >= today - 86_400_000 -> "Yesterday"
        ts >= today - 7 * 86_400_000L -> "Previous 7 days"
        else -> "Older"
    }
}
