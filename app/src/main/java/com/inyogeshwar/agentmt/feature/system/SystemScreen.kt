package com.inyogeshwar.agentmt.feature.system

import android.os.Build
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.inyogeshwar.agentmt.BuildConfigShim
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ListRow
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SystemScreen(c: AppContainer, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var counts by remember { mutableStateOf("…") }
    LaunchedEffect(Unit) {
        counts = withContext(Dispatchers.IO) {
            val providers = c.db.providers().list().size
            val enabled = c.db.providers().list().count { it.enabled }
            val mcp = c.db.mcp().all().size
            val skills = c.skills.all().size
            val projects = c.db.projects().all().size
            "$providers providers ($enabled enabled) · $mcp MCP · $skills skills · $projects projects"
        }
    }
    val stat = android.os.StatFs(ctx.filesDir.path)
    val freeMb = stat.availableBytes / (1024 * 1024)
    val totalMb = stat.totalBytes / (1024 * 1024)
    val mem = Runtime.getRuntime().maxMemory() / (1024 * 1024)
    AppScaffold("System details", onBack) { pad ->
        LazyColumn(contentPadding = pad) {
            item { SectionLabel("About") }
            item {
                Card {
                    androidx.compose.foundation.layout.Column(
                        Modifier.padding(18.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
                    ) {
                        androidx.compose.material3.Text(
                            "AgentMT",
                            style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        )
                        androidx.compose.material3.Text(
                            "v${BuildConfigShim.versionName(ctx)} (Build ${BuildConfigShim.versionCode(ctx)})",
                            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 4.dp))
                        androidx.compose.material3.Text(
                            "AI coding agent and workbench that runs on your phone. Built by Yogeshwar Kumar (@inyogeshwar).",
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { SectionLabel("App") }
            item {
                Card {
                    ListRow("Name", "AgentMT", Icons.Outlined.Info)
                    ListRow("Creator", "Yogeshwar Kumar (@inyogeshwar)", Icons.Outlined.Info)
                    ListRow("Version", BuildConfigShim.versionName(ctx) + " (" + BuildConfigShim.versionCode(ctx) + ")", Icons.Outlined.Info)
                    ListRow("Package", ctx.packageName, Icons.Outlined.Info)
                    ListRow("Build", if (com.inyogeshwar.agentmt.BuildConfig.FULL) "Full (Linux included)" else "Play (no Linux binaries)", Icons.Outlined.Info)
                }
            }
            item { SectionLabel("Device") }
            item {
                Card {
                    ListRow("Device", "${Build.MANUFACTURER} ${Build.MODEL}", Icons.Outlined.Info)
                    ListRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", Icons.Outlined.Info)
                    ListRow("Architecture", Build.SUPPORTED_ABIS.joinToString(", "), Icons.Outlined.Info)
                    ListRow("Locale", java.util.Locale.getDefault().toString(), Icons.Outlined.Info)
                }
            }
            item { SectionLabel("Resources") }
            item {
                Card {
                    ListRow("App heap limit", "$mem MB", Icons.Outlined.Info)
                    ListRow("Storage free", "$freeMb MB of $totalMb MB", Icons.Outlined.Info)
                    ListRow("Linux", com.inyogeshwar.agentmt.core.linux.LinuxEnv.distro?.let { "${it.label} ${it.version}" } ?: "Not installed", Icons.Outlined.Info)
                }
            }
            item { SectionLabel("Agent") }
            item {
                Card {
                    ListRow("Configuration", counts, Icons.Outlined.Info)
                    ListRow("Max steps", c.settings.state.value.maxSteps.let { if (it <= 0) "Unlimited" else it.toString() }, Icons.Outlined.Info)
                }
            }
            item { androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 32.dp)) }
        }
    }
}
