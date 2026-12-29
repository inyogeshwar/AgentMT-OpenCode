package com.inyogeshwar.agentmt.feature.linux

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.core.linux.NativeEnv
import com.inyogeshwar.agentmt.core.termux.TermuxBridge
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.core.ui.Pill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Top card of Linux & tools: AgentMT Linux (Termux packages, native, no proot). */
@Composable
fun NativeLinuxCard(c: AppContainer, onTerminal: () -> Unit) {
    val st by NativeEnv.state.collectAsState()
    val jobs by c.linuxJobs.jobs.collectAsState()
    val scope = rememberCoroutineScope()
    val extra = LocalExtra.current
    var size by remember { mutableStateOf<Long?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    var confirmReinstall by remember { mutableStateOf(false) }
    var pkgs by remember { mutableStateOf("") }
    LaunchedEffect(st) { size = if (st is NativeEnv.State.Ready) withContext(Dispatchers.IO) { NativeEnv.sizeOnDisk() } else null }
    val busy = st is NativeEnv.State.Installing
    val pkgBusy = jobs.any { it.running && it.title.startsWith("pkg install") }

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Bolt, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(if (st is NativeEnv.State.Ready) "AgentMT Linux" else "AgentMT Linux (fast, no proot)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                when (st) {
                    is NativeEnv.State.Ready -> Pill("Active", extra.success)
                    is NativeEnv.State.Installing -> Pill("Installing", MaterialTheme.colorScheme.primary)
                    NativeEnv.State.Unsupported -> Pill("Not supported", extra.subtle)
                    is NativeEnv.State.Failed -> Pill("Failed", MaterialTheme.colorScheme.error)
                    else -> Pill("Not installed", extra.subtle)
                }
            }
            if (st !is NativeEnv.State.Ready) {
                Text("Termux's packages (bash, apt, python, nodejs, git, clang…) running directly on Android, relocated to AgentMT. " +
                    "No proot, so commands start instantly and run at full speed. About 30 MB download, ~90 MB installed.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when (val s = st) {
                NativeEnv.State.Unsupported -> Text(
                    if (!com.inyogeshwar.agentmt.BuildConfig.NATIVE_LINUX) "Not available in this build (Google Play version). Get the full version from GitHub releases."
                    else "Needs a 64-bit ARM phone and AgentMT running as the main Android user.", color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
                is NativeEnv.State.Installing -> {
                    Text(s.step + if (s.detail.isNotEmpty()) " · ${s.detail}" else "", style = MaterialTheme.typography.bodyMedium)
                    if (s.progress != null) LinearProgressIndicator({ s.progress }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Keep AgentMT open until this finishes.", style = MaterialTheme.typography.bodySmall)
                }
                else -> {
                    if (s is NativeEnv.State.Failed) Text("Install failed: ${s.message}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    if (s is NativeEnv.State.Ready) Text("Bootstrap ${s.bootstrap.removePrefix("bootstrap-")}" + (size?.let { " · %.0f MB on disk".format(it / 1_048_576.0) } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (s !is NativeEnv.State.Ready) Button(onClick = { scope.launch { NativeEnv.install() } }) {
                            Icon(Icons.Outlined.Download, null); Spacer(Modifier.width(6.dp)); Text("Install") }
                        else {
                            OutlinedButton(onClick = onTerminal) { Icon(Icons.Outlined.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Terminal") }
                            OutlinedButton(onClick = { confirmReinstall = true }) { Text("Reinstall") }
                            OutlinedButton(onClick = { confirmRemove = true }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                    if (s is NativeEnv.State.Ready) {
                        OutlinedTextField(pkgs, { pkgs = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            label = { Text("pkg install") }, placeholder = { Text("nodejs python git") },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { if (pkgs.isNotBlank() && !pkgBusy) { c.linuxJobs.run("pkg install ${pkgs.trim()}", NativeEnv.pkgInstallScript(pkgs), native = true); pkgs = "" } }),
                            trailingIcon = {
                                IconButton(enabled = pkgs.isNotBlank() && !pkgBusy, onClick = {
                                    c.linuxJobs.run("pkg install ${pkgs.trim()}", NativeEnv.pkgInstallScript(pkgs), native = true); pkgs = ""
                                }) { Icon(Icons.Outlined.Add, "Install packages") }
                            },
                            supportingText = { Text(if (pkgBusy) "Installing… see Activity below for the live log" else "Packages come from Termux's repositories and are relocated for AgentMT automatically.") })
                    }
                }
            }
        }
    }
    if (confirmRemove) ConfirmDialog("Remove AgentMT Linux?", "Deletes the Linux prefix with every package installed in it. Your home folder (${NativeEnv.home.path}) is kept.",
        "Remove", true, onConfirm = { confirmRemove = false; scope.launch(Dispatchers.IO) { NativeEnv.remove() } }, onDismiss = { confirmRemove = false })
    if (confirmReinstall) ConfirmDialog("Reinstall AgentMT Linux?", "Downloads the latest Termux bootstrap and replaces the prefix. Packages you installed must be installed again; your home folder is kept.",
        "Reinstall", false, onConfirm = { confirmReinstall = false; scope.launch { NativeEnv.install() } }, onDismiss = { confirmReinstall = false })
}

/** Optional: the user's own Termux app through its RUN_COMMAND intent (run_command environment "termux"). */
@Composable
fun TermuxCard() {
    if (!com.inyogeshwar.agentmt.BuildConfig.FULL) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val clip = LocalClipboardManager.current
    var tick by remember { mutableIntStateOf(0) }
    val installed = remember(tick) { runCatching { TermuxBridge.installed(ctx) }.getOrDefault(false) }
    val permitted = remember(tick) { runCatching { TermuxBridge.permitted(ctx) }.getOrDefault(false) }
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val extra = LocalExtra.current
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Terminal, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("Termux app (optional)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Pill(if (!installed) "Not installed" else if (permitted) "Connected" else "Needs permission", if (installed && permitted) extra.success else extra.subtle)
            }
            Text("If you already use Termux, the agent can run commands there with run_command environment \"termux\". " +
                "Run the setup command once inside Termux, then grant the permission.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (installed) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { clip.setText(AnnotatedString(TermuxBridge.SETUP)) }) { Text("Copy setup command") }
                if (!permitted) Button(onClick = { grant.launch(TermuxBridge.PERMISSION) }) { Text("Grant") }
            }
        }
    }
}
