package com.inyogeshwar.agentmt.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.BuildConfigShim
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.core.ui.AppScaffold

/**
 * Clean, single-purpose categorized Settings.
 * Every row navigates to its own focused screen — zero mixed bottom sheets, zero duplicates.
 */
@Composable
fun SettingsScreen(
    c: AppContainer,
    onBack: () -> Unit,
    onProfile: () -> Unit,
    onProviders: () -> Unit,
    onRouting: () -> Unit,
    onUsage: () -> Unit,
    onAgent: () -> Unit,
    onOpenCode: () -> Unit = {},
    onPermissions: () -> Unit,
    onTools: () -> Unit,
    onPc: () -> Unit,
    onVps: () -> Unit,
    onLinux: () -> Unit,
    onDev: () -> Unit,
    onReverseEng: () -> Unit,
    onBrowser: () -> Unit,
    onGitHub: () -> Unit,
    onServiceKeys: () -> Unit,
    onAppearance: () -> Unit,
    onBackup: () -> Unit,
    onDocs: () -> Unit,
    onSystem: () -> Unit,
    onTroubleshoot: () -> Unit,
    onLicenses: () -> Unit,
) {
    val s by c.settings.state.collectAsState()
    val ctx = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }

    val groups = listOf(
        "Account" to listOf(
            SettingsItem("Profile", "name custom instructions", Icons.Outlined.Person, s.userName.ifBlank { "Name & instructions" }, onProfile),
        ),
        "Models" to listOf(
            SettingsItem("Providers and API keys", "model key provider openai anthropic gemini openrouter", Icons.Outlined.Key, null, onProviders),
            SettingsItem("Routing and fallback", "retry profile rotation", Icons.Outlined.SwapHoriz, null, onRouting),
            SettingsItem("Usage and tokens", "cost spend history", Icons.Outlined.DataUsage, null, onUsage),
        ),
        "Agent" to listOf(
            SettingsItem("Agent", "effort thinking steps voice scheduled tasks", Icons.Outlined.SmartToy, "Effort: ${s.effort}", onAgent),
            SettingsItem("Permissions and rules", "approval allow ask deny vault files battery delete chats", Icons.Outlined.Shield, s.approvalMode.label, onPermissions),
            SettingsItem("Tools and extensions", "mcp skills plugins", Icons.Outlined.Extension, null, onTools),
        ),
        "Computers and code" to listOf(
            SettingsItem(
                "OpenCode CLI agent",
                "opencode cli serve engine zen free models",
                Icons.Outlined.SmartToy,
                if (s.agentEngineMode == "opencode") "Active · port ${s.openCodePort}" else "Lighter, faster CLI engine (opencode serve)",
                onOpenCode,
                statusReady = s.agentEngineMode == "opencode",
            ),
            SettingsItem("PC connector", "computer wifi pair tls", Icons.Outlined.Laptop, null, onPc),
            SettingsItem("VPS servers", "ssh sftp remote", Icons.Outlined.Dns, null, onVps),
            SettingsItem("Linux and terminal", "ubuntu alpine pkg termux download", Icons.Outlined.Terminal, null, onLinux),
            SettingsItem("Dev tools", "build run test toolchain gradle flutter android web kits", Icons.Outlined.Code, null, onDev),
            SettingsItem("REA & Craft Anything", "reverse engineering rea craft instabox analysis", Icons.Outlined.BugReport, null, onReverseEng),
        ),
        "Web and integrations" to listOf(
            SettingsItem("Browser", "web search logins extensions userscripts", Icons.Outlined.Language, null, onBrowser),
            SettingsItem("GitHub", "token repo clone push gh", Icons.Outlined.Code, if (c.vault.has("github")) "Connected" else null, onGitHub),
            SettingsItem("Service keys", "jina gemini image api key", Icons.Outlined.VpnKey, null, onServiceKeys),
        ),
        "App" to listOf(
            SettingsItem("Appearance", "theme light dark warm palette dynamic color", Icons.Outlined.Palette, "${s.theme.name} · ${s.palette.label}", onAppearance),
            SettingsItem("Backup and restore", "export import zip workspace", Icons.Outlined.CloudUpload, null, onBackup),
        ),
        "Help" to listOf(
            SettingsItem("Features and documentation", "guide privacy terms", Icons.Outlined.Description, null, onDocs),
            SettingsItem("System details", "about version device storage", Icons.Outlined.Info, null, onSystem),
            SettingsItem("Troubleshoot and logs", "error export crash", Icons.Outlined.BugReport, null, onTroubleshoot),
            SettingsItem("Open source licenses", "credits libraries", Icons.AutoMirrored.Outlined.Article, null, onLicenses),
        ),
    )

    AppScaffold("Settings", onBack) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                androidx.compose.material3.Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(0.9.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        placeholder = { Text("Search settings") },
                        shape = RoundedCornerShape(50),
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            groups.forEach { (header, all) ->
                val q = query.trim()
                val rows = all.filter { q.isBlank() || "$header ${it.title} ${it.keywords}".contains(q, ignoreCase = true) }
                if (rows.isNotEmpty()) item(key = header) { SettingsGroup(header, rows) }
            }
            item {
                Text(
                    "AgentMT ${BuildConfigShim.versionName(ctx)}\nBuilt by Yogeshwar Kumar (@inyogeshwar)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                )
            }
        }
    }
}

private class SettingsItem(
    val title: String,
    val keywords: String,
    val icon: ImageVector,
    val subtitle: String? = null,
    val onClick: () -> Unit,
    val badgeTint: androidx.compose.ui.graphics.Color? = null,
    val statusReady: Boolean = false,
)

@Composable
private fun SettingsGroup(header: String, rows: List<SettingsItem>) {
    val extra = com.inyogeshwar.agentmt.app.theme.LocalExtra.current
    val iconContainer = MaterialTheme.colorScheme.surfaceContainer
    val iconTint = MaterialTheme.colorScheme.onSurface
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)) {
        Text(
            header,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
        )
        Column(
            Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(0.9.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f), RoundedCornerShape(22.dp)),
        ) {
            rows.forEachIndexed { i, r ->
                if (i > 0) com.inyogeshwar.agentmt.core.ui.HairlineDivider(startPadding = 66.dp)
                val tint = r.badgeTint ?: iconTint
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClick = r.onClick)
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (r.badgeTint != null) tint.copy(alpha = 0.14f) else iconContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(r.icon, null, Modifier.size(19.dp), tint = tint)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        r.subtitle?.let {
                            if (r.statusReady || it == "Connected") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(extra.success))
                                    Spacer(Modifier.width(5.dp))
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = extra.success)
                                }
                            } else {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        null,
                        Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    )
                }
            }
        }
    }
}
