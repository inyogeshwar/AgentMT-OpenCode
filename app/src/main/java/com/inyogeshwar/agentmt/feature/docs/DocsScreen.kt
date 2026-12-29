package com.inyogeshwar.agentmt.feature.docs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.core.ui.AppScaffold
import com.inyogeshwar.agentmt.core.ui.Card
import com.inyogeshwar.agentmt.core.ui.Markdown

private val DOCS = listOf("About" to "docs/ABOUT.md", "Features" to "docs/FEATURES.md", "Privacy" to "docs/PRIVACY.md", "Terms" to "docs/TERMS.md")

@Composable
fun DocsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf("About") }
    val asset = DOCS.firstOrNull { it.first == title }?.second ?: DOCS[0].second
    val body = remember(asset) { runCatching { ctx.assets.open(asset).bufferedReader().use { it.readText() } }.getOrDefault("Not found.") }
    AppScaffold(title, onBack) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            Card {
                DOCS.forEach { (name, _) ->
                    Text(name, style = MaterialTheme.typography.bodyLarge,
                        color = if (name == title) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth().clickable { title = name }.padding(horizontal = 16.dp, vertical = 10.dp))
                }
            }
            Markdown(body, Modifier.padding(16.dp))
        }
    }
}
