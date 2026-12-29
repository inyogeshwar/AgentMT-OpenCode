package com.inyogeshwar.agentmt.feature.code

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.app.R0
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.ListRow
import com.inyogeshwar.agentmt.core.ui.SectionLabel
import com.inyogeshwar.agentmt.feature.chat.FloatingNavBar
import com.inyogeshwar.agentmt.feature.chat.NavTab

/**
 * Dedicated Code tab (PDF page 43 inspired): clean hub for Workspace, Runtime & Remote machines.
 */
@Composable
fun CodeHubScreen(
    c: AppContainer,
    onOpenDrawer: () -> Unit,
    onNavigate: (String) -> Unit,
    onTab: ((NavTab) -> Unit)? = null,
) {
    val projects by remember { c.db.projects().observeAll() }.collectAsState(initial = emptyList())
    var pid by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(projects) {
        if (pid == null || projects.none { it.id == pid }) pid = projects.firstOrNull()?.id
    }
    val activePid = pid

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = onOpenDrawer,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                ) {
                    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Menu, "Menu", Modifier.size(20.dp))
                    }
                }
            }
            Text(
                "Code",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (projects.isNotEmpty()) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            projects.forEach { p ->
                                FilterChip(
                                    selected = p.id == activePid,
                                    onClick = { pid = p.id },
                                    label = { Text(p.name) },
                                )
                            }
                        }
                    }
                }
                item { SectionLabel("Workspace") }
                item {
                    Card {
                        ListRow(
                            title = "Files",
                            subtitle = "Browse and edit project files",
                            icon = Icons.Outlined.FolderOpen,
                            iconTint = MaterialTheme.colorScheme.primary,
                            onClick = { activePid?.let { onNavigate(R0.files(it)) } },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ListRow(
                            title = "Git & source control",
                            subtitle = "Status, stage, commit, push and pull",
                            icon = Icons.Outlined.Code,
                            onClick = { activePid?.let { onNavigate(R0.git(it)) } },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ListRow(
                            title = "Review diffs",
                            subtitle = "Inspect uncommitted changes line by line",
                            icon = Icons.Outlined.Description,
                            onClick = { activePid?.let { onNavigate(R0.diff(it)) } },
                        )
                    }
                }
                item { SectionLabel("Runtime") }
                item {
                    Card {
                        ListRow(
                            title = "Terminal",
                            subtitle = "Interactive shell inside your project",
                            icon = Icons.Outlined.Terminal,
                            iconTint = MaterialTheme.colorScheme.primary,
                            onClick = { onNavigate(R0.terminal(activePid)) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ListRow(
                            title = "Dev tools",
                            subtitle = "Detected stack, toolchains, build / run / test",
                            icon = Icons.Outlined.Code,
                            onClick = { onNavigate(R0.dev(activePid)) },
                        )
                    }
                }
                item { SectionLabel("Machines") }
                item {
                    Card {
                        ListRow(
                            title = "Linux & terminal",
                            subtitle = "Native AgentMT Linux, distros and packages",
                            icon = Icons.Outlined.Terminal,
                            onClick = { onNavigate(R0.LINUX) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ListRow(
                            title = "PC connector",
                            subtitle = "Run commands on your paired computer",
                            icon = Icons.Outlined.Laptop,
                            onClick = { onNavigate(R0.PC) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ListRow(
                            title = "VPS servers",
                            subtitle = "SSH / SFTP hosts and remote shells",
                            icon = Icons.Outlined.Dns,
                            onClick = { onNavigate(R0.VPS) },
                        )
                    }
                }
                item { Spacer(Modifier.padding(bottom = 16.dp)) }
            }
        }
        if (onTab != null) {
            FloatingNavBar(
                selected = NavTab.Code,
                onSelect = onTab,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
