package com.inyogeshwar.agentmt.feature.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.inyogeshwar.agentmt.BuildConfig
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.core.DoneVoice
import com.inyogeshwar.agentmt.core.tasks.TaskScheduler
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.core.ui.ListRow
import com.inyogeshwar.agentmt.core.ui.Pill
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import com.inyogeshwar.agentmt.data.db.clearAllTablesSafe
import com.inyogeshwar.agentmt.data.prefs.ApprovalMode
import com.inyogeshwar.agentmt.data.prefs.PICKABLE_PALETTES
import com.inyogeshwar.agentmt.data.prefs.ThemeMode
import com.inyogeshwar.agentmt.feature.projects.allFilesAccessIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Profile: name and custom instructions only (no photo, no backup, no about clutter). */
@Composable
fun ProfileSettingsScreen(c: AppContainer, onBack: () -> Unit) {
    val s by c.settings.state.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val extra = LocalExtra.current
    var name by remember(s.userName) { mutableStateOf(s.userName) }
    var instructions by remember(s.customInstructions) { mutableStateOf(s.customInstructions) }
    var savedMsg by remember { mutableStateOf<String?>(null) }

    val mdPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }
            if (!text.isNullOrBlank()) {
                instructions = text
                c.settings.update { it.copy(customInstructions = text.trim(), customInstructionsOn = true) }
                savedMsg = "Loaded instructions from file."
            }
        }
    }

    AppScaffold("Profile", onBack) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SectionLabel("Display name") }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it; savedMsg = null },
                            label = { Text("Your name") },
                            placeholder = { Text("Shown in greeting and drawer") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = {
                            c.settings.update { it.copy(userName = name.trim(), userPhotoPath = "") }
                            savedMsg = "Name saved."
                        }) { Text("Save name") }
                    }
                }
            }
            item { SectionLabel("Custom instructions") }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Use custom instructions", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Added to every chat so the agent follows your style and preferences.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = s.customInstructionsOn,
                                onCheckedChange = { v -> c.settings.update { it.copy(customInstructionsOn = v) } },
                            )
                        }
                        OutlinedTextField(
                            value = instructions,
                            onValueChange = { instructions = it; savedMsg = null },
                            label = { Text("Instructions") },
                            placeholder = { Text("e.g. Reply in Hinglish. Prefer clean Kotlin and Compose.") },
                            minLines = 4,
                            maxLines = 10,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                c.settings.update { it.copy(customInstructions = instructions.trim(), customInstructionsOn = true) }
                                savedMsg = "Instructions saved."
                            }) { Text("Save") }
                            OutlinedButton(onClick = { mdPicker.launch("text/*") }) { Text("Load .md file") }
                        }
                        savedMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = extra.success) }
                    }
                }
            }
        }
    }
}

/** Agent behaviour only (no permissions, no battery, no profile). */
@Composable
fun AgentSettingsScreen(c: AppContainer, onBack: () -> Unit, onTasks: () -> Unit) {
    val s by c.settings.state.collectAsState()
    val ctx = LocalContext.current
    val voice = remember { DoneVoice(ctx) }
    val scheduler = remember { TaskScheduler(ctx) }
    val taskCount = remember { scheduler.all().size }
    var steps by remember(s.maxSteps) { mutableIntStateOf(s.maxSteps) }

    AppScaffold("Agent", onBack) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SectionLabel("Reasoning") }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Default reasoning effort", style = MaterialTheme.typography.titleSmall)
                        val efforts = listOf("off", "auto", "low", "medium", "high")
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            efforts.forEachIndexed { i, e ->
                                SegmentedButton(
                                    selected = s.effort == e,
                                    onClick = { c.settings.update { it.copy(effort = e) } },
                                    shape = SegmentedButtonDefaults.itemShape(i, efforts.size),
                                    icon = {},
                                ) {
                                    Text(
                                        if (e == "medium") "Med" else e.replaceFirstChar { it.uppercase() },
                                        maxLines = 1,
                                        softWrap = false,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Show thinking process", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Display reasoning blocks inside chat",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = s.showThinking,
                                onCheckedChange = { v -> c.settings.update { it.copy(showThinking = v) } },
                            )
                        }
                    }
                }
            }
            item { SectionLabel("Execution") }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Max steps per task: $steps", style = MaterialTheme.typography.bodyLarge)
                        Slider(
                            value = steps.toFloat(),
                            onValueChange = { steps = it.toInt() },
                            valueRange = 1f..1000f,
                            onValueChangeFinished = { c.settings.update { it.copy(maxSteps = steps.coerceIn(1, 1000)) } },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Voice message when done", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Announces \"Your task is completed\" when a run finishes.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = { voice.speak() }, contentPadding = PaddingValues(0.dp)) {
                                    Text("Test voice")
                                }
                            }
                            Switch(
                                checked = s.voiceDone,
                                onCheckedChange = { v -> c.settings.update { it.copy(voiceDone = v) } },
                            )
                        }
                    }
                }
            }
            item { SectionLabel("Automation") }
            item {
                Card {
                    ListRow(
                        title = "Scheduled tasks",
                        subtitle = if (taskCount == 0) "Create recurring background tasks" else "$taskCount scheduled task(s)",
                        icon = Icons.Outlined.CalendarMonth,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = onTasks,
                    )
                }
            }
        }
    }
}

/** All permission, rule, folder/background access, and destructive data controls in ONE place. */
@Composable
fun PermissionsSettingsScreen(c: AppContainer, onBack: () -> Unit, onRules: () -> Unit) {
    val s by c.settings.state.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val extra = LocalExtra.current
    val lifecycle = LocalLifecycleOwner.current
    val power = remember { ctx.getSystemService(PowerManager::class.java) }
    fun unrestricted() = runCatching { power.isIgnoringBatteryOptimizations(ctx.packageName) }.getOrDefault(false)
    var access by remember { mutableStateOf(c.hasAllFilesAccess()) }
    var battery by remember { mutableStateOf(unrestricted()) }
    var confirmWipe by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            access = c.hasAllFilesAccess()
            battery = unrestricted()
        }
    }

    AppScaffold("Permissions & rules", onBack) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SectionLabel("Approval mode") }
            item {
                Card {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        ApprovalMode.entries.forEachIndexed { i, m ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .selectable(s.approvalMode == m) { c.settings.update { it.copy(approvalMode = m) } }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(s.approvalMode == m, null)
                                Column(Modifier.padding(start = 10.dp)) {
                                    Text(m.label, style = MaterialTheme.typography.bodyLarge)
                                    Text(m.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            item { SectionLabel("Rules & secret protection") }
            item {
                Card {
                    ListRow(
                        title = "Allow / ask / deny rules",
                        subtitle = "Fine-grained rules by tool, path and command",
                        icon = Icons.AutoMirrored.Outlined.Rule,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = onRules,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Protect pasted keys", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Stores pasted secrets in the vault; the model only sees {{secret:name}}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = s.secretGuard,
                            onCheckedChange = { v -> c.settings.update { it.copy(secretGuard = v) } },
                        )
                    }
                }
            }
            item { SectionLabel("Device & folder permissions") }
            item {
                Card {
                    ListRow(
                        title = "All files access",
                        subtitle = if (access) "Granted — agent can open storage folders" else "Tap to allow access to project folders",
                        icon = Icons.Outlined.SdStorage,
                        trailing = { Pill(if (access) "On" else "Off", if (access) extra.success else extra.subtle) },
                        onClick = { ctx.startActivity(allFilesAccessIntent(ctx.packageName)) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ListRow(
                        title = "Projects folder",
                        subtitle = c.privateProjectsDir.path.replace("/storage/emulated/0", "Internal storage"),
                        icon = Icons.Outlined.Folder,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ListRow(
                        title = "Battery unrestricted",
                        subtitle = if (battery) "Allowed for long background tasks" else "Restricted — tap to allow",
                        icon = Icons.Outlined.BatteryChargingFull,
                        trailing = { Pill(if (battery) "Allowed" else "Off", if (battery) extra.success else extra.subtle) },
                        onClick = {
                            runCatching {
                                if (!BuildConfig.FULL) error("play")
                                ctx.startActivity(
                                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))
                                )
                            }.onFailure {
                                ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    ListRow(
                        title = "Auto-start & background activity",
                        subtitle = "App info settings (Xiaomi, Oppo, Vivo, Realme, Samsung)",
                        icon = Icons.Outlined.PowerSettingsNew,
                        onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                            }
                        },
                    )
                }
            }
            item { SectionLabel("Data cleanup") }
            item {
                Card {
                    ListRow(
                        title = "Delete all chats",
                        subtitle = "Removes every conversation and run history (project files stay)",
                        icon = Icons.Outlined.DeleteSweep,
                        iconTint = MaterialTheme.colorScheme.error,
                        onClick = { confirmWipe = true },
                    )
                }
            }
        }
    }

    if (confirmWipe) {
        ConfirmDialog(
            title = "Delete all chats?",
            body = "Every conversation and run will be removed from this phone. Project files are not touched.",
            confirm = "Delete all",
            destructive = true,
            onConfirm = { scope.launch { c.db.clearAllTablesSafe() } },
            onDismiss = { confirmWipe = false },
        )
    }
}

/** GitHub ONLY: token status, save/remove, live @username check, open Chrome token page & gh login command. */
@Composable
fun GitHubSettingsScreen(c: AppContainer, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    val extra = LocalExtra.current
    var saved by remember { mutableStateOf(c.vault.has("github")) }
    var hint by remember { mutableStateOf(c.vault.hint("github")) }
    var tokenInput by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var profileInfo by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    LaunchedEffect(saved) {
        if (saved) {
            val tok = c.vault.get("github") ?: return@LaunchedEffect
            checking = true
            profileInfo = withContext(Dispatchers.IO) {
                runCatching {
                    val req = okhttp3.Request.Builder()
                        .url("https://api.github.com/user")
                        .header("Authorization", "Bearer $tok")
                        .header("Accept", "application/vnd.github+json")
                        .build()
                    com.inyogeshwar.agentmt.agent.llm.Http.client.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) "Token rejected (HTTP ${r.code})"
                        else {
                            val o = org.json.JSONObject(r.body?.string().orEmpty())
                            val login = o.optString("login")
                            val name = o.optString("name")
                            val bio = o.optString("bio")
                            val repos = o.optInt("public_repos", 0) + o.optInt("total_private_repos", 0)
                            if (c.settings.state.value.userName.isBlank() && (name.isNotBlank() || login.isNotBlank())) {
                                c.settings.update { it.copy(userName = name.ifBlank { login }) }
                            }
                            listOfNotNull(
                                login.takeIf { it.isNotBlank() }?.let { "@$it" },
                                name.takeIf { it.isNotBlank() },
                                "$repos repos",
                                bio.takeIf { it.isNotBlank() },
                            ).joinToString(" · ")
                        }
                    }
                }.getOrNull()
            }
            checking = false
        } else profileInfo = null
    }

    AppScaffold("GitHub", onBack) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SectionLabel("Connection status") }
            item {
                Card {
                    ListRow(
                        title = if (saved) "GitHub connected" else "Not connected",
                        subtitle = when {
                            !saved -> "Add a personal access token to clone private repos and push."
                            checking -> "Checking GitHub profile…"
                            profileInfo != null -> profileInfo
                            else -> "Encrypted token saved ($hint)"
                        },
                        icon = Icons.Outlined.Code,
                        iconTint = if (saved) extra.success else MaterialTheme.colorScheme.onSurfaceVariant,
                        trailing = { Pill(if (saved) "Active" else "Off", if (saved) extra.success else extra.subtle) },
                    )
                }
            }
            item { SectionLabel("Browser sign-in & token") }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/tokens/new?scopes=repo,read:org&description=AgentMT"))
                                    )
                                }
                            }) { Text("Open GitHub in Chrome") }
                            OutlinedButton(onClick = {
                                clip.setText(androidx.compose.ui.text.AnnotatedString("gh auth login"))
                                android.widget.Toast.makeText(ctx, "Copied: gh auth login", android.widget.Toast.LENGTH_SHORT).show()
                            }) { Text("Copy gh login") }
                        }
                        OutlinedTextField(
                            value = tokenInput,
                            onValueChange = { tokenInput = it; status = null },
                            label = { Text(if (saved) "Replace token" else "Paste GitHub token") },
                            placeholder = { Text("ghp_... or github_pat_...") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = tokenInput.isNotBlank(),
                                onClick = {
                                    val t = tokenInput.trim()
                                    c.vault.put("github", t)
                                    saved = true
                                    hint = c.vault.hint("github")
                                    tokenInput = ""
                                    status = true to "GitHub token saved encrypted."
                                },
                            ) { Text("Save token") }
                            if (saved) {
                                OutlinedButton(
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    onClick = {
                                        c.vault.remove("github")
                                        saved = false
                                        hint = ""
                                        profileInfo = null
                                        status = false to "GitHub token removed."
                                    },
                                ) { Text("Remove") }
                            }
                        }
                        status?.let { (ok, msg) ->
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = if (ok) extra.success else extra.danger)
                        }
                    }
                }
            }
        }
    }
}

/** Optional external service API keys only (Jina Reader, Gemini image generation). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServiceKeysSettingsScreen(c: AppContainer, onBack: () -> Unit) {
    val extra = LocalExtra.current
    val s by c.settings.state.collectAsState()
    val providers by remember { c.db.providers().observeAll() }.collectAsState(initial = emptyList())
    var jinaKey by remember { mutableStateOf("") }
    var jinaSaved by remember { mutableStateOf(c.vault.has("jina")) }
    var jinaMsg by remember { mutableStateOf<String?>(null) }

    var geminiKey by remember { mutableStateOf("") }
    var geminiSaved by remember { mutableStateOf(c.vault.has("gemini")) }
    var geminiMsg by remember { mutableStateOf<String?>(null) }
    var modelDraft by remember(s.imageGenProviderId, s.imageGenModel) { mutableStateOf(s.imageGenModel) }

    AppScaffold("Service keys", onBack) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SectionLabel("Web reader") }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Jina Reader", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Pill(if (jinaSaved) "Active" else "Optional", if (jinaSaved) extra.success else extra.subtle)
                        }
                        OutlinedTextField(
                            value = jinaKey,
                            onValueChange = { jinaKey = it; jinaMsg = null },
                            label = { Text(if (jinaSaved) "Replace Jina API key" else "Jina API key") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = jinaKey.isNotBlank(), onClick = {
                                c.vault.put("jina", jinaKey.trim())
                                jinaKey = ""; jinaSaved = true; jinaMsg = "Jina key saved encrypted."
                            }) { Text("Save") }
                            if (jinaSaved) OutlinedButton(onClick = {
                                c.vault.remove("jina"); jinaSaved = false; jinaMsg = "Jina key removed."
                            }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                        }
                        jinaMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = extra.success) }
                    }
                }
            }
            item { SectionLabel("Image generation") }
            item {
                val imgPid = s.imageGenProviderId.ifBlank { "gemini" }
                val isGemini = imgPid.equals("gemini", true) || imgPid.equals("google", true)
                val openAiProviders = providers.filter { it.enabled && it.kind != "anthropic" }
                val selectedProvider = openAiProviders.firstOrNull { it.id == imgPid }
                val suggestedModels = remember(imgPid, selectedProvider, s.imageGenFreeOnly) {
                    val base = if (isGemini) {
                        com.inyogeshwar.agentmt.agent.tools.ImageGenTool.GEMINI_MODELS
                    } else {
                        val fetched = selectedProvider?.models?.lines()?.map { it.trim() }?.filter {
                            it.isNotEmpty() && (it.contains("image", true) || it.contains("flux", true) || it.contains("imagen", true) || it.contains("dall", true) || it.contains("grok-2-image", true))
                        }.orEmpty()
                        val defaults = when {
                            imgPid.equals("openai", true) -> listOf("gpt-image-1", "dall-e-3")
                            imgPid.equals("xai", true) -> listOf("grok-2-image")
                            else -> emptyList()
                        }
                        (fetched + defaults).distinct()
                    }
                    if (!s.imageGenFreeOnly) base else base.filter { mid ->
                        mid.contains(":free", true) || mid.contains("-free", true) ||
                            com.inyogeshwar.agentmt.agent.ProviderCatalog.model(mid, selectedProvider?.baseUrl)?.let { it.inPrice == 0.0 && it.outPrice == 0.0 } == true
                    }
                }
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (isGemini) "Gemini Nano Banana" else (selectedProvider?.name ?: imgPid),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            Pill(
                                if (isGemini) (if (geminiSaved) "Key set" else "Provider key") else "OpenAI API",
                                if (isGemini && geminiSaved) extra.success else MaterialTheme.colorScheme.secondary,
                            )
                        }
                        Text("Provider", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = isGemini,
                                onClick = {
                                    val def = com.inyogeshwar.agentmt.agent.tools.ImageGenTool.DEFAULT_GEMINI_MODEL
                                    modelDraft = def
                                    c.settings.update { it.copy(imageGenProviderId = "gemini", imageGenModel = def) }
                                },
                                label = { Text("Gemini") },
                            )
                            openAiProviders.filterNot { it.id.equals("gemini", true) || it.id.equals("google", true) }.forEach { pr ->
                                FilterChip(
                                    selected = imgPid == pr.id,
                                    onClick = {
                                        val firstDef = when {
                                            pr.id.equals("openai", true) -> "gpt-image-1"
                                            pr.id.equals("xai", true) -> "grok-2-image"
                                            else -> pr.models.lines().firstOrNull { it.contains("image", true) || it.contains("flux", true) }?.trim().orEmpty()
                                        }
                                        modelDraft = firstDef
                                        c.settings.update { it.copy(imageGenProviderId = pr.id, imageGenModel = firstDef) }
                                    },
                                    label = { Text(pr.name) },
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Model", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            FilterChip(
                                selected = s.imageGenFreeOnly,
                                onClick = { c.settings.update { it.copy(imageGenFreeOnly = !it.imageGenFreeOnly) } },
                                label = { Text("Free only") },
                            )
                        }
                        if (suggestedModels.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                suggestedModels.forEach { m ->
                                    FilterChip(
                                        selected = modelDraft == m,
                                        onClick = {
                                            modelDraft = m
                                            c.settings.update { it.copy(imageGenModel = m) }
                                        },
                                        label = { Text(m, fontFamily = com.inyogeshwar.agentmt.app.theme.Mono, style = MaterialTheme.typography.labelSmall) },
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = modelDraft,
                            onValueChange = { v ->
                                modelDraft = v
                                c.settings.update { it.copy(imageGenModel = v.trim()) }
                            },
                            label = { Text("Image model ID") },
                            placeholder = { Text(if (isGemini) "gemini-nano-banana-2.1" else "gpt-image-1") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (isGemini) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Text(
                                "Optional: save a dedicated Gemini key here, or leave blank to reuse your connected Google Gemini provider key.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = geminiKey,
                                onValueChange = { geminiKey = it; geminiMsg = null },
                                label = { Text(if (geminiSaved) "Replace Gemini API key" else "Gemini API key") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(enabled = geminiKey.isNotBlank(), onClick = {
                                    c.vault.put("gemini", geminiKey.trim())
                                    geminiKey = ""; geminiSaved = true; geminiMsg = "Gemini key saved encrypted."
                                }) { Text("Save") }
                                if (geminiSaved) OutlinedButton(onClick = {
                                    c.vault.remove("gemini"); geminiSaved = false; geminiMsg = "Gemini key removed."
                                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                            }
                            geminiMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = extra.success) }
                        } else {
                            Text(
                                "Uses ${selectedProvider?.name ?: imgPid}'s OpenAI-compatible /v1/images/generations endpoint and saved key.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Appearance ONLY: theme mode, color palette (incl. Warm light/dark), dynamic color. */
@Composable
fun AppearanceSettingsScreen(c: AppContainer, onBack: () -> Unit) {
    val s by c.settings.state.collectAsState()

    AppScaffold("Appearance", onBack) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SectionLabel("Theme mode") }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            ThemeMode.entries.forEachIndexed { i, m ->
                                SegmentedButton(
                                    selected = s.theme == m,
                                    onClick = { c.settings.update { it.copy(theme = m) } },
                                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                                    icon = {},
                                ) { Text(m.name, maxLines = 1, softWrap = false) }
                            }
                        }
                        Text(
                            "Tip: pair Light mode with the Warm palette for a clean ivory look, or Dark mode with Warm/Nova.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { SectionLabel("Color palette") }
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PICKABLE_PALETTES.forEach { pal ->
                                val selected = s.palette == pal
                                Surface(
                                    onClick = { c.settings.update { it.copy(palette = pal) } },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(
                                        if (selected) 1.5.dp else 1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                ) {
                                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(14.dp).clip(CircleShape).background(Color(pal.accentHex)))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            pal.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                    }
                                }
                            }
                        }
                        if (Build.VERSION.SDK_INT >= 31) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Wallpaper colors", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "Use Material You dynamic color (overrides palette)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = s.dynamicColor,
                                    onCheckedChange = { v -> c.settings.update { it.copy(dynamicColor = v) } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
