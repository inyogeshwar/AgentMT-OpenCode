package com.inyogeshwar.agentmt.feature.browser

import android.os.Build
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ConfirmDialog
import com.inyogeshwar.agentmt.core.ui.ListRow
import com.inyogeshwar.agentmt.core.ui.SectionLabel

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun BrowserSettingsScreen(
    c: AppContainer,
    onBack: () -> Unit,
    onOpenBrowser: () -> Unit,
    onExtensions: () -> Unit,
) {
    val s by c.settings.state.collectAsState()
    val logins by c.browserCredentials.logins.collectAsState()
    val scripts by c.browser.scripts.scripts.collectAsState()

    var editing by remember { mutableStateOf<SavedLogin?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SavedLogin?>(null) }
    var revealedId by remember { mutableStateOf<String?>(null) }

    AppScaffold(
        title = "Browser",
        onBack = onBack,
        actions = {
            TextButton(onClick = onOpenBrowser) {
                Icon(Icons.Outlined.Language, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open")
            }
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionLabel("Automation & live view") }
            item {
                Card {
                    ListRow(
                        title = "Open in-app browser",
                        subtitle = "Sign in manually, solve captchas, or watch live",
                        icon = Icons.Outlined.Language,
                        iconTint = MaterialTheme.colorScheme.primary,
                        onClick = onOpenBrowser,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Watch live preview", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Shows a live mini browser preview in chat while the AI is browsing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = s.browserWatchLive,
                            onCheckedChange = { v -> c.settings.update { it.copy(browserWatchLive = v) } },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("AI browser access", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Allow the agent to open pages, click, type, and blind-autofill saved logins.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = s.browserAiAccess,
                            onCheckedChange = { v -> c.settings.update { it.copy(browserAiAccess = v) } },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Offer the browser on every message", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Off (recommended): the agent gets browser tools only when you ask for website or browser work, so plain chat never opens it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = s.browserAlways,
                            onCheckedChange = { v -> c.settings.update { it.copy(browserAlways = v) } },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("One-tab mode (mobile Chrome style)", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Keep links in one active tab instead of jumping to blank tabs; tap [1] anytime to manage tabs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = s.browserOneTab,
                            onCheckedChange = { v -> c.settings.update { it.copy(browserOneTab = v) } },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Desktop / laptop mode by default", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Open new tabs with desktop Chrome user-agent and 1280px desktop viewport.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = s.browserDesktopDefault,
                            onCheckedChange = { v -> c.settings.update { it.copy(browserDesktopDefault = v) } },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Built-in ad & tracker blocker", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Blocks ad networks, trackers, and MV3 declarativeNetRequest extension rules (e.g. uBlock Origin Lite).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = s.browserAdBlock,
                            onCheckedChange = { v -> c.settings.update { it.copy(browserAdBlock = v) } },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ListRow(
                        title = "Extensions & userscripts",
                        subtitle = "${scripts.count { it.enabled }} active · ${scripts.size} installed",
                        icon = Icons.Outlined.Extension,
                        onClick = onExtensions,
                    )
                }
            }

            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionLabel("Saved logins (blurred vault)")
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { adding = true }) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add login")
                    }
                }
            }
            item {
                Card {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Lock,
                            null,
                            Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Stored on this phone with Android Keystore encryption. Passwords stay blurred and are never revealed to the AI — it can only blind-autofill them on matching sites.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (logins.isEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            "No saved logins yet. Tap \"Add login\" to save an account for AI blind-autofill.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    } else {
                        logins.forEach { item ->
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            val isRevealed = revealedId == item.id
                            val (rawUser, rawPass) = remember(item.id, isRevealed) {
                                if (isRevealed) c.browserCredentials.revealForUserUi(item.id) else "" to ""
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Outlined.Key, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        item.domain,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val blurMod = if (!isRevealed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        Modifier.blur(5.dp)
                                    } else {
                                        Modifier
                                    }
                                    Text(
                                        text = if (isRevealed) "$rawUser · $rawPass" else "${item.usernameMask} · ••••••••",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = blurMod,
                                    )
                                }
                                IconButton(onClick = { revealedId = if (isRevealed) null else item.id }) {
                                    Icon(
                                        if (isRevealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = if (isRevealed) "Hide" else "Reveal",
                                    )
                                }
                                IconButton(onClick = { editing = item }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Edit")
                                }
                                IconButton(onClick = { deleting = item }) {
                                    Icon(Icons.Outlined.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            item { SectionLabel("AI web search") }
            item {
                var keyInput by remember(s.webSearchProvider) {
                    mutableStateOf(
                        if (s.webSearchProvider.equals("Auto", true)) ""
                        else c.vault.get("search:${s.webSearchProvider}").orEmpty()
                    )
                }
                Card {
                    Text(
                        "Auto (Free) searches via built-in DuckDuckGo/Bing/Wikipedia with zero API key, or uses any saved search key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        com.inyogeshwar.agentmt.agent.tools.SearchProvider.entries.forEach { sp ->
                            FilterChip(
                                selected = s.webSearchProvider.equals(sp.name, true),
                                onClick = { c.settings.update { it.copy(webSearchProvider = sp.name) } },
                                label = { Text(sp.label, maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                    if (!s.webSearchProvider.equals("Auto", true)) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = keyInput,
                                onValueChange = { keyInput = it },
                                label = { Text("${s.webSearchProvider} API key (optional)") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = {
                                val k = keyInput.trim()
                                if (k.isBlank()) c.vault.remove("search:${s.webSearchProvider}")
                                else c.vault.put("search:${s.webSearchProvider}", k)
                            }) { Text("Save") }
                        }
                    }
                }
            }

            item { SectionLabel("Browser search engine") }
            item {
                Card {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("Google", "Brave", "DuckDuckGo", "Qwant", "Bing", "Startpage", "Ecosia", "Yahoo", "Mojeek", "SearX").forEach { e ->
                            FilterChip(
                                selected = s.searchEngine == e,
                                onClick = { c.settings.update { it.copy(searchEngine = e) } },
                                label = { Text(e) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (adding || editing != null) {
        val target = editing
        val existing = remember(target?.id) {
            target?.let { c.browserCredentials.revealForUserUi(it.id) } ?: ("" to "")
        }
        LoginEditDialog(
            initial = target,
            initialUser = existing.first,
            initialPass = existing.second,
            onDismiss = { adding = false; editing = null },
            onSave = { domain, label, user, pass ->
                c.browserCredentials.save(
                    id = target?.id,
                    domain = domain,
                    label = label,
                    username = user,
                    password = pass,
                )
                adding = false
                editing = null
            },
        )
    }

    deleting?.let { target ->
        ConfirmDialog(
            title = "Delete saved login?",
            body = "Remove '${target.label}' (${target.domain}) from your encrypted vault?",
            confirm = "Delete",
            destructive = true,
            onConfirm = {
                c.browserCredentials.delete(target.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun LoginEditDialog(
    initial: SavedLogin?,
    initialUser: String,
    initialPass: String,
    onDismiss: () -> Unit,
    onSave: (domain: String, label: String, username: String, password: String) -> Unit,
) {
    var domain by remember { mutableStateOf(initial?.domain ?: "") }
    var label by remember { mutableStateOf(initial?.label ?: "") }
    var username by remember { mutableStateOf(initialUser) }
    var password by remember { mutableStateOf(initialPass) }
    var showPass by remember { mutableStateOf(false) }

    val cleanDomain = BrowserCredentialStore.normalizeDomain(domain)
    val canSave = cleanDomain.isNotBlank() && (username.isNotBlank() || password.isNotBlank())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add saved login" else "Edit saved login") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = domain,
                    onValueChange = { domain = it },
                    label = { Text("Website / Domain") },
                    placeholder = { Text("e.g. github.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (optional)") },
                    placeholder = { Text("e.g. Personal account") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username or email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(
                                if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showPass) "Hide password" else "Show password",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = { onSave(domain, label, username, password) },
            ) {
                Text("Save encrypted")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
