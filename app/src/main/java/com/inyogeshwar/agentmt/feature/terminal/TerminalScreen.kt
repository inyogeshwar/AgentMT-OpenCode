package com.inyogeshwar.agentmt.feature.terminal

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.core.linux.LinuxEnv
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import java.io.File

private data class TermTheme(
    val name: String,
    val bg: Color,
    val chrome: Color,
    val keycap: Color,
    val border: Color,
    val fg: Color,
    val dim: Color,
    val accent: Color,
    val live: Color,
)

private val TERM_THEMES = listOf(
    TermTheme(
        name = "Nova",
        bg = Color(0xFF0A0B0F),
        chrome = Color(0xFF101219),
        keycap = Color(0xFF181B25),
        border = Color(0xFF262A3A),
        fg = Color(0xFFE8EAF2),
        dim = Color(0xFF7D8298),
        accent = Color(0xFF8B7CFF),
        live = Color(0xFF2DD4BF),
    ),
    TermTheme(
        name = "Amber",
        bg = Color(0xFF090703),
        chrome = Color(0xFF120D06),
        keycap = Color(0xFF1D150A),
        border = Color(0xFF3A2910),
        fg = Color(0xFFFFCA5A),
        dim = Color(0xFF9F7A32),
        accent = Color(0xFFFFB000),
        live = Color(0xFFFFB000),
    ),
    TermTheme(
        name = "Nord",
        bg = Color(0xFF191D24),
        chrome = Color(0xFF1E222A),
        keycap = Color(0xFF282E3A),
        border = Color(0xFF3B4252),
        fg = Color(0xFFE5E9F0),
        dim = Color(0xFF7F8A9E),
        accent = Color(0xFF88C0D0),
        live = Color(0xFFA3BE8C),
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(c: AppContainer, cwd: File, onBack: () -> Unit, onLinux: () -> Unit = {}) {
    val ctx = LocalContext.current
    val tm = c.terminals
    val tabs by tm.tabs.collectAsState()
    val selected by tm.selected.collectAsState()
    val linux by LinuxEnv.state.collectAsState()
    var ctrl by remember { mutableStateOf(false) }
    var alt by remember { mutableStateOf(false) }
    var themeIdx by remember { mutableIntStateOf(0) }
    val theme = TERM_THEMES[themeIdx]
    var fontPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    if (fontPx == 0) fontPx = with(density) { 13.sp.roundToPx() }
    var view by remember { mutableStateOf<TerminalView?>(null) }
    var showSetup by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (tm.tabs.value.isEmpty()) {
            tm.open(cwd, linux = LinuxEnv.ready || com.inyogeshwar.agentmt.core.linux.NativeEnv.ready)
        }
    }
    val current = tabs.getOrNull(selected)
    val running = current?.session?.isRunning == true
    val shortCwd = remember(cwd.path) {
        cwd.path
            .replace(Regex("^/storage/emulated/0/Android/data/[^/]+/files/projects/"), "~/")
            .replace("/storage/emulated/0/", "~/")
            .takeLast(28)
    }

    fun sendCmd(cmd: String) {
        val s = current?.session ?: return
        val bytes = cmd.toByteArray()
        s.write(bytes, 0, bytes.size)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(theme.bg)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
    ) {
        // ---- Signature top status chrome
        Surface(
            color = theme.chrome,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = theme.fg)
                    }
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (running) theme.live else theme.dim),
                            )
                            Text(
                                "TERMINAL",
                                fontFamily = Mono,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp,
                                color = theme.fg,
                            )
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(theme.accent.copy(alpha = 0.16f))
                                    .border(1.dp, theme.accent.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    when {
                                        com.inyogeshwar.agentmt.core.linux.NativeEnv.ready -> "NATIVE"
                                        linux is LinuxEnv.State.Ready -> (linux as LinuxEnv.State.Ready).distro.label.uppercase()
                                        else -> "SH"
                                    },
                                    fontFamily = Mono,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = theme.accent,
                                )
                            }
                        }
                        Text(
                            shortCwd,
                            fontFamily = Mono,
                            fontSize = 10.sp,
                            color = theme.dim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // Theme cycle button (Nova / Amber / Nord)
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .border(1.dp, theme.border, RoundedCornerShape(7.dp))
                            .background(theme.keycap)
                            .clickable { themeIdx = (themeIdx + 1) % TERM_THEMES.size }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Outlined.Palette, "Theme", Modifier.size(13.dp), tint = theme.accent)
                            Text(theme.name, fontFamily = Mono, fontSize = 10.sp, color = theme.fg)
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = { sendCmd("clear\n") }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.CleaningServices, "Clear", Modifier.size(17.dp), tint = theme.dim)
                    }
                    IconButton(
                        onClick = {
                            if (com.inyogeshwar.agentmt.core.linux.NativeEnv.ready) onLinux()
                            else if (linux is LinuxEnv.State.Ready) showSetup = true
                            else onLinux()
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(Icons.Outlined.Terminal, "Linux", Modifier.size(18.dp), tint = theme.live)
                    }
                }
                HorizontalDivider(color = theme.border)
            }
        }

        // ---- Session tabs strip
        if (tabs.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(theme.chrome)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { i, t ->
                    val sel = i == selected
                    val active = t.session.isRunning
                    val name = t.session.title?.takeIf { it.isNotBlank() }?.take(16) ?: t.title
                    Surface(
                        onClick = { tm.selected.value = i },
                        shape = RoundedCornerShape(8.dp),
                        color = if (sel) theme.accent.copy(alpha = 0.16f) else theme.keycap,
                        border = BorderStroke(1.dp, if (sel) theme.accent.copy(alpha = 0.65f) else theme.border),
                    ) {
                        Row(
                            Modifier.height(30.dp).padding(start = 9.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (active) theme.live else theme.dim),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "${i + 1}",
                                color = if (sel) theme.accent else theme.dim,
                                fontFamily = Mono,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                name + if (!active) " · ended" else "",
                                color = if (sel) theme.fg else theme.dim,
                                fontFamily = Mono,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                            Box(
                                Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).clickable { tm.close(t) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.Close, "Close session ${i + 1}", Modifier.size(13.dp), tint = theme.dim)
                            }
                        }
                    }
                }
                Surface(
                    onClick = { tm.open(cwd, linux = LinuxEnv.ready || com.inyogeshwar.agentmt.core.linux.NativeEnv.ready) },
                    shape = RoundedCornerShape(8.dp),
                    color = theme.keycap,
                    border = BorderStroke(1.dp, theme.border),
                ) {
                    Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Add, "New session", Modifier.size(16.dp), tint = theme.fg)
                    }
                }
                if (LinuxEnv.ready || com.inyogeshwar.agentmt.core.linux.NativeEnv.ready) {
                    Surface(
                        onClick = {
                            val activeTab = current ?: tm.open(cwd, linux = true)
                            val setupZsh = """
                                if command -v apt-get >/dev/null 2>&1; then
                                  apt-get update -y && apt-get install -y zsh zsh-autosuggestions zsh-syntax-highlighting || true
                                elif command -v apk >/dev/null 2>&1; then
                                  apk add --no-cache zsh zsh-autosuggestions zsh-syntax-highlighting || true
                                fi
                                cat << 'ZRC' > ~/.zshrc
                                # AgentMT zsh — persistent history + inline autosuggestions
                                HISTFILE=~/.zsh_history
                                HISTSIZE=10000
                                SAVEHIST=10000
                                setopt SHARE_HISTORY HIST_IGNORE_DUPS HIST_IGNORE_SPACE
                                autoload -Uz compinit && compinit -u
                                [ -f /usr/share/zsh-autosuggestions/zsh-autosuggestions.zsh ] && source /usr/share/zsh-autosuggestions/zsh-autosuggestions.zsh
                                [ -f /usr/share/zsh/plugins/zsh-autosuggestions/zsh-autosuggestions.zsh ] && source /usr/share/zsh/plugins/zsh-autosuggestions/zsh-autosuggestions.zsh
                                [ -f /usr/share/zsh-syntax-highlighting/zsh-syntax-highlighting.zsh ] && source /usr/share/zsh-syntax-highlighting/zsh-syntax-highlighting.zsh
                                [ -f /usr/share/zsh/plugins/zsh-syntax-highlighting/zsh-syntax-highlighting.zsh ] && source /usr/share/zsh/plugins/zsh-syntax-highlighting/zsh-syntax-highlighting.zsh
                                PROMPT='%F{cyan}▸%f %F{magenta}%1~%f %# '
                                echo "╭─ AgentMT zsh ready (history + autosuggestions) ─╮"
                                ZRC
                                command -v zsh >/dev/null 2>&1 && exec zsh -l || echo "zsh install failed — check network/pkg"
                            """.trimIndent().lines().joinToString("\n") { it.trimStart() } + "\n"
                            val b = setupZsh.toByteArray()
                            activeTab.session.write(b, 0, b.size)
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = theme.accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.5f)),
                    ) {
                        Box(Modifier.height(30.dp).padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
                            Text("zsh", color = theme.accent, fontFamily = Mono, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            HorizontalDivider(color = theme.border.copy(alpha = 0.8f))
        }

        // ---- Terminal canvas
        if (current == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "╭─ READY ─────────────────╮\n│  ▸ shell session idle   │\n╰─────────────────────────╯",
                        fontFamily = Mono,
                        fontSize = 12.sp,
                        color = theme.dim,
                    )
                    Button(
                        onClick = { tm.open(cwd, linux = LinuxEnv.ready || com.inyogeshwar.agentmt.core.linux.NativeEnv.ready) },
                        colors = ButtonDefaults.buttonColors(containerColor = theme.accent, contentColor = theme.bg),
                    ) {
                        Icon(Icons.Outlined.Terminal, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open terminal", fontFamily = Mono, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth().background(theme.bg),
                factory = { c2 ->
                    newTerminalView(c2, fontPx, theme.bg.toArgb()).apply {
                        setTerminalViewClient(
                            viewClient(
                                c2, this, { ctrl }, { alt }, { ctrl = false; alt = false },
                                onScale = { s -> fontPx = (fontPx * s).toInt().coerceIn(18, 60); setTextSize(fontPx) },
                            ),
                        )
                        view = this
                    }
                },
                update = { v ->
                    v.setBackgroundColor(theme.bg.toArgb())
                    if (v.currentSession !== current.session) v.attachSession(current.session)
                    tm.onUpdate = { v.onScreenUpdated() }
                    v.requestFocus()
                },
            )

            // ---- Micro command ribbon (one-tap dev actions)
            HorizontalDivider(color = theme.border)
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(theme.chrome)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QuickTermChip("PASTE", theme, accent = true) {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                    if (txt.isNotEmpty()) sendCmd(txt)
                }
                QuickTermChip("^C", theme) { sendCmd("\u0003") }
                QuickTermChip("clear", theme) { sendCmd("clear\n") }
                QuickTermChip("ls -la", theme) { sendCmd("ls -la\n") }
                QuickTermChip("git status", theme) { sendCmd("git status\n") }
                QuickTermChip("A−", theme) {
                    fontPx = (fontPx - 2).coerceAtLeast(18)
                    view?.setTextSize(fontPx)
                }
                QuickTermChip("A+", theme) {
                    fontPx = (fontPx + 2).coerceAtMost(60)
                    view?.setTextSize(fontPx)
                }
            }

            // ---- Tactile Extra Keys deck
            ExtraKeys(
                theme = theme,
                ctrl = ctrl,
                alt = alt,
                onCtrl = { ctrl = !ctrl },
                onAlt = { alt = !alt },
                onKey = { code -> view?.handleKeyCode(code, 0) },
                onChar = { cp -> view?.inputCodePoint(cp, ctrl, alt); ctrl = false; alt = false },
            )
        }
    }

    if (showSetup) {
        LinuxSheet(
            linux,
            onDismiss = { showSetup = false },
            onInstall = { showSetup = false; onLinux() },
            onOpen = { showSetup = false; tm.open(cwd, linux = true) },
            onRun = { cmd ->
                showSetup = false
                val t = tabs.firstOrNull { it.linux && it.session.isRunning } ?: tm.open(cwd, linux = true)
                tm.selected.value = tm.tabs.value.indexOf(t)
                val b = (cmd + "\n").toByteArray()
                t.session.write(b, 0, b.size)
            },
            onRemove = { showSetup = false; onLinux() },
        )
    }
}

@Composable
private fun QuickTermChip(label: String, theme: TermTheme, accent: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (accent) theme.accent.copy(alpha = 0.16f) else theme.keycap)
            .border(1.dp, if (accent) theme.accent.copy(alpha = 0.45f) else theme.border, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            label,
            fontFamily = Mono,
            fontSize = 11.sp,
            fontWeight = if (accent) FontWeight.Bold else FontWeight.Medium,
            color = if (accent) theme.accent else theme.fg,
            maxLines = 1,
        )
    }
}

private fun viewClient(ctx: Context, v: TerminalView, ctrl: () -> Boolean, alt: () -> Boolean, reset: () -> Unit, onScale: (Float) -> Unit) =
    object : TerminalViewClient {
        override fun onScale(scale: Float): Float { if (scale < 0.9f || scale > 1.1f) { onScale(scale); return 1f }; return scale }
        override fun onSingleTapUp(e: MotionEvent?) {
            v.requestFocus()
            (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(v, 0)
        }
        override fun shouldBackButtonBeMappedToEscape() = false
        override fun shouldEnforceCharBasedInput() = true
        override fun shouldUseCtrlSpaceWorkaround() = false
        override fun isTerminalViewSelected() = true
        override fun copyModeChanged(copyMode: Boolean) {}
        override fun onKeyDown(keyCode: Int, e: KeyEvent?, session: TerminalSession?) = false
        override fun onKeyUp(keyCode: Int, e: KeyEvent?) = false
        override fun onLongPress(event: MotionEvent?) = false
        override fun readControlKey() = ctrl()
        override fun readAltKey() = alt()
        override fun readShiftKey() = false
        override fun readFnKey() = false
        override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession?): Boolean { reset(); return false }
        override fun onEmulatorSet() { v.setTerminalCursorBlinkerState(true, true) }
        override fun logError(tag: String?, message: String?) {}
        override fun logWarn(tag: String?, message: String?) {}
        override fun logInfo(tag: String?, message: String?) {}
        override fun logDebug(tag: String?, message: String?) {}
        override fun logVerbose(tag: String?, message: String?) {}
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
        override fun logStackTrace(tag: String?, e: Exception?) {}
    }

/** Tactile keycap extra-keys deck with modifier glow and theme-matched borders. */
@Composable
private fun ExtraKeys(
    theme: TermTheme,
    ctrl: Boolean,
    alt: Boolean,
    onCtrl: () -> Unit,
    onAlt: () -> Unit,
    onKey: (Int) -> Unit,
    onChar: (Int) -> Unit,
) {
    @Composable fun RowScope.K(label: String, active: Boolean = false, onClick: () -> Unit) {
        Box(
            Modifier
                .weight(1f)
                .height(38.dp)
                .padding(horizontal = 2.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (active) theme.accent else theme.keycap)
                .border(1.dp, if (active) theme.accent else theme.border, RoundedCornerShape(7.dp))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = if (active) theme.bg else theme.fg,
                fontFamily = Mono,
                fontSize = 11.5.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
    fun ch(s: String) = onChar(s.codePointAt(0))
    Column(
        Modifier
            .fillMaxWidth()
            .background(theme.chrome)
            .padding(horizontal = 4.dp, vertical = 3.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            K("ESC") { onKey(KeyEvent.KEYCODE_ESCAPE) }
            K("/") { ch("/") }
            K("-") { ch("-") }
            K("|") { ch("|") }
            K("HOME") { onKey(KeyEvent.KEYCODE_MOVE_HOME) }
            K("↑") { onKey(KeyEvent.KEYCODE_DPAD_UP) }
            K("END") { onKey(KeyEvent.KEYCODE_MOVE_END) }
            K("PGUP") { onKey(KeyEvent.KEYCODE_PAGE_UP) }
        }
        Row(Modifier.fillMaxWidth()) {
            K("TAB") { onKey(KeyEvent.KEYCODE_TAB) }
            K("CTRL", ctrl, onCtrl)
            K("ALT", alt, onAlt)
            K("~") { ch("~") }
            K("←") { onKey(KeyEvent.KEYCODE_DPAD_LEFT) }
            K("↓") { onKey(KeyEvent.KEYCODE_DPAD_DOWN) }
            K("→") { onKey(KeyEvent.KEYCODE_DPAD_RIGHT) }
            K("PGDN") { onKey(KeyEvent.KEYCODE_PAGE_DOWN) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinuxSheet(
    state: LinuxEnv.State,
    onDismiss: () -> Unit,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
    onRun: (String) -> Unit,
    onRemove: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val d = (state as? LinuxEnv.State.Ready)?.distro
            Text("Linux environment", style = MaterialTheme.typography.titleLarge)
            Text(
                "${d?.label ?: "Linux"} ${d?.version ?: ""} running inside AgentMT (proot, no root needed). Install real packages with ${d?.pkg ?: "apt"}: Python, Node.js, git, gcc, ffmpeg and thousands more. The agent's run_command uses it too.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (state) {
                LinuxEnv.State.Unsupported -> Text("Needs a 64-bit ARM (arm64) phone. The Android shell still works.", color = MaterialTheme.colorScheme.error)
                LinuxEnv.State.NotInstalled -> Button(onClick = onInstall, Modifier.fillMaxWidth()) { Text("Install Linux") }
                is LinuxEnv.State.Installing -> {
                    Text(state.step, style = MaterialTheme.typography.bodyMedium)
                    if (state.progress != null) LinearProgressIndicator({ state.progress }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                is LinuxEnv.State.Failed -> {
                    Text("Install failed: ${state.message}", color = MaterialTheme.colorScheme.error)
                    Button(onClick = onInstall, Modifier.fillMaxWidth()) { Text("Try again") }
                }
                is LinuxEnv.State.Ready -> {
                    val dd = state.distro
                    Button(onClick = onOpen, Modifier.fillMaxWidth()) { Text("Open Linux terminal") }
                    Text("Quick installs", style = MaterialTheme.typography.titleSmall)
                    val u = dd == com.inyogeshwar.agentmt.core.linux.Distro.Ubuntu
                    val pkgs = if (u) listOf(
                        "Python" to "apt update && apt install -y python3 python3-pip python3-venv",
                        "Node.js" to "apt update && apt install -y nodejs npm",
                        "Git" to "apt update && apt install -y git openssh-client",
                        "Build tools" to "apt update && apt install -y build-essential",
                        "FFmpeg" to "apt update && apt install -y ffmpeg",
                        "Java 17" to "apt update && apt install -y openjdk-17-jdk-headless",
                        "Update all" to "apt update && apt upgrade -y",
                    ) else listOf(
                        "Python" to "apk add python3 py3-pip",
                        "Node.js" to "apk add nodejs npm",
                        "Git" to "apk add git openssh",
                        "Build tools" to "apk add build-base",
                        "FFmpeg" to "apk add ffmpeg",
                        "Java 17" to "apk add openjdk17-jdk",
                        "Update all" to "apk update && apk upgrade",
                    )
                    pkgs.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { (l, cmd) -> AssistChip(onClick = { onRun(cmd) }, label = { Text(l) }) }
                        }
                    }
                    TextButton(onClick = onRemove) { Text("Manage Linux & tools") }
                }
            }
        }
    }
}

/** setTextSize must come first: it creates the renderer that setTypeface reads (crashed on device in v0.4.0). */
internal fun newTerminalView(ctx: Context, fontPx: Int, bgArgb: Int = android.graphics.Color.BLACK): TerminalView = TerminalView(ctx, null).apply {
    setBackgroundColor(bgArgb)
    setTextSize(fontPx)
    setTypeface(Typeface.MONOSPACE)
    isFocusable = true
    isFocusableInTouchMode = true
}
