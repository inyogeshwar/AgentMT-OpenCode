package com.inyogeshwar.agentmt.feature.onboarding

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.agent.ProviderPresets
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.theme.LocalExtra
import com.inyogeshwar.agentmt.app.theme.Mono
import com.inyogeshwar.agentmt.core.ui.Logo
import com.inyogeshwar.agentmt.feature.backup.ImportDialog
import com.inyogeshwar.agentmt.feature.projects.ProjectPickerSheet
import com.inyogeshwar.agentmt.feature.providers.ProviderOps
import kotlinx.coroutines.launch

private const val STEPS = 3

/**
 * Simplified onboarding (v0.11): 3 short steps instead of 5.
 *  1. Welcome  2. Connect a model (skippable)  3. Approvals & phone access → start.
 * The playground project is created automatically; another folder can be picked any time from the chat.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(c: AppContainer, onDone: () -> Unit, onAddProvider: (String) -> Unit) {
    var step by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    val scope = rememberCoroutineScope()
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { importUri = it }
    // The playground is created up front (below), so finishing is synchronous and navigation stays on the main thread.
    fun finish() { c.settings.update { it.copy(onboarded = true) }; onDone() }
    LaunchedEffect(Unit) { runCatching { c.defaultProject() } }
    BackHandler(step > 0) { step-- }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) { Logo(26.dp); Spacer(Modifier.width(10.dp)) }
            Row(Modifier.weight(1f), horizontalArrangement = if (step > 0) Arrangement.Start else Arrangement.Center) {
                repeat(STEPS) { i ->
                    val w by animateFloatAsState(if (i == step) 22f else 7f, label = "dot")
                    Box(Modifier.padding(horizontal = 3.dp).size(w.dp, 7.dp).clip(RoundedCornerShape(50))
                        .background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest))
                }
            }
            if (step == 1) TextButton(onClick = { step = 2 }) { Text("Skip") }
        }
        AnimatedContent(step, transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (slideInHorizontally { it / 6 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 6 * dir } + fadeOut())
        }, modifier = Modifier.weight(1f), label = "onboarding") { s ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 560.dp).padding(horizontal = 22.dp, vertical = 12.dp)) {
                when (s) {
                    0 -> Welcome(
                        onStart = { step = 1 },
                        onSkipAll = { finish() },
                        onRestore = { pickBackup.launch(arrayOf("application/zip", "application/octet-stream")) },
                    )
                    1 -> ModelStep(c, onAdvanced = onAddProvider, onSkip = { step = 2 }) { step = 2 }
                    else -> PermissionsStep(c, cta = "Start building") { finish() }
                }
            }
        }
    }
    importUri?.let { ImportDialog(c, it, onDone = { importUri = null; finish() }, onDismiss = { importUri = null }) }
}

@Composable
private fun Welcome(onStart: () -> Unit, onSkipAll: () -> Unit, onRestore: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val pulse = rememberInfiniteTransition(label = "welcomeGlow")
    val glowScale by pulse.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "glowScale",
    )

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(16.dp))
        Box(
            Modifier
                .scale(glowScale)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), CircleShape)
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            com.inyogeshwar.agentmt.core.ui.AnimatedLogo(78.dp)
        }
        Spacer(Modifier.height(18.dp))
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
        ) {
            Text(
                "AgentMT Studio · Mobile AI Engineer",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "Meet AgentMT",
            fontFamily = com.inyogeshwar.agentmt.app.theme.Display,
            style = MaterialTheme.typography.headlineLarge,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Build apps, run live terminal commands, search the web free, and automate browsers — right from your phone.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
    Spacer(Modifier.height(20.dp))
    AnimatedVisibility(visible, enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 6 } + expandVertically()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Tip(Icons.Outlined.Terminal, "Live Linux & Terminal", "Real Ubuntu/Alpine shell with live command progress, output streaming, and APK builds.")
            Tip(Icons.Outlined.Language, "Browser & Blurred Vault", "AI drives websites live while your saved logins stay encrypted and hidden from the AI.")
            Tip(Icons.Outlined.TravelExplore, "Free Web Search & 200+ Models", "Zero-key built-in search plus OpenRouter, Gemini, OpenAI, Anthropic, or local Ollama.")
        }
    }
    Spacer(Modifier.height(22.dp))
    Button(
        onClick = onStart,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(16.dp),
    ) { Text("Get started", style = MaterialTheme.typography.titleSmall) }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = onSkipAll,
            modifier = Modifier.weight(1f).height(46.dp),
            shape = RoundedCornerShape(14.dp),
        ) { Text("Explore first", maxLines = 1) }
        OutlinedButton(
            onClick = onRestore,
            modifier = Modifier.weight(1f).height(46.dp),
            shape = RoundedCornerShape(14.dp),
        ) {
            Icon(Icons.Outlined.Backup, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Restore", maxLines = 1)
        }
    }
    Spacer(Modifier.height(12.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelStep(c: AppContainer, onAdvanced: (String) -> Unit, onSkip: () -> Unit, next: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val extra = LocalExtra.current
    var presetId by remember { mutableStateOf("openrouter") }
    var key by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var connectedId by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    var local by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    val preset = ProviderPresets.byId(presetId)!!
    LaunchedEffect(presetId) {
        baseUrl = preset.baseUrl; error = null
        if (presetId == "ollama") { local = null; local = ProviderOps.detectLocal(); local?.firstOrNull()?.let { baseUrl = it.second } }
    }

    Text("Connect a model", fontFamily = com.inyogeshwar.agentmt.app.theme.Display, style = MaterialTheme.typography.headlineSmall)
    Spacer(Modifier.height(6.dp))
    Text("Bring your own key. It's encrypted with Android Keystore and only sent to that provider. You can add more keys and fallbacks later.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ProviderPresets.featured.filter { it.id != "custom" }.forEach { p ->
            val logoRes = com.inyogeshwar.agentmt.feature.providers.providerLogoRes(p.id)
            FilterChip(
                selected = presetId == p.id,
                onClick = { presetId = p.id; models = emptyList(); connectedId = null },
                label = { Text(if (p.id == "ollama") "Local" else p.name) },
                leadingIcon = logoRes?.let { res -> { com.inyogeshwar.agentmt.feature.providers.ProviderLogo(res, p.name, size = 18.dp) } },
            )
        }
    }
    if (preset.note.isNotBlank()) Text(preset.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    Spacer(Modifier.height(12.dp))
    if (presetId == "ollama") {
        when (val l = local) {
            null -> Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Text("Looking for Ollama / LM Studio on this phone…") }
            else -> Text(if (l.isEmpty()) "No local server found. Start Ollama or LM Studio on your network and enter its address." else "Found ${l.joinToString { it.first }}.",
                color = if (l.isEmpty()) extra.warning else extra.success, style = MaterialTheme.typography.bodyMedium)
        }
        OutlinedTextField(baseUrl, { baseUrl = it }, label = { Text("Server URL") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    } else {
        OutlinedTextField(key, { key = it }, label = { Text("${preset.name} API key") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation())
        preset.keyUrl?.let { url -> TextButton(onClick = { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))) }) { Text("Get a key") } }
    }
    error?.let { Text(it, color = extra.danger, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)) }
    if (connectedId == null) {
        Spacer(Modifier.height(12.dp))
        Button(enabled = !busy && (key.isNotBlank() || !preset.needsKey), onClick = {
            busy = true; error = null
            scope.launch {
                runCatching {
                    val p = ProviderOps.fromPreset(preset).copy(baseUrl = baseUrl.trim().trimEnd('/'))
                    c.db.providers().upsert(p)
                    if (key.isNotBlank()) ProviderOps.addKey(c, p.id, "Main", key)
                    val list = ProviderOps.fetchModels(c, p, key.ifBlank { null })
                    val ids = list.map { it.id }.ifEmpty { preset.suggestedModels }
                    c.db.providers().get(p.id)?.let { c.db.providers().upsert(it.copy(models = ids.joinToString("\n"), defaultModel = ids.firstOrNull { m -> m in preset.suggestedModels } ?: ids.firstOrNull())) }
                    p.id to ids
                }.onSuccess { (id, ids) ->
                    connectedId = id; models = ids
                    picked = ids.firstOrNull { it in preset.suggestedModels } ?: ids.firstOrNull()
                }.onFailure { error = it.message ?: "Couldn't connect" }
                busy = false
            }
        }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Connect")
        }
        TextButton(onClick = { onAdvanced("custom") }, modifier = Modifier.fillMaxWidth()) { Text("Custom endpoint or advanced setup") }
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) { Text("Skip for now — I'll add one later", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    } else {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Check, null, tint = extra.success, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text("Connected — ${models.size} models", color = extra.success)
        }
        Spacer(Modifier.height(8.dp))
        if (models.size > 8) OutlinedTextField(q, { q = it }, placeholder = { Text("Search models (try “free”, “coder”)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Column(Modifier.padding(top = 6.dp)) {
            models.filter { q.isBlank() || it.contains(q, true) }.take(40).forEach { m ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { picked = m }
                    .background(if (picked == m) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.background).padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(m, fontFamily = Mono, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (picked == m) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(enabled = picked != null, onClick = {
            scope.launch {
                val id = connectedId!!
                c.db.providers().get(id)?.let { c.db.providers().upsert(it.copy(defaultModel = picked)) }
                c.settings.update { it.copy(defaultProviderId = id, defaultModelId = picked) }
                next()
            }
        }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) { Text("Use this model") }
    }
}

@Composable
private fun Choice(icon: ImageVector, title: String, body: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(16.dp))
            .border(if (selected) 1.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Tip(icon: ImageVector, title: String, body: String) {
    Row(Modifier.padding(vertical = 9.dp)) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun <T> kotlinx.coroutines.flow.Flow<List<T>>.collectAsStateCompat() = androidx.compose.runtime.produceState(emptyList<T>(), this) { collect { value = it } }
