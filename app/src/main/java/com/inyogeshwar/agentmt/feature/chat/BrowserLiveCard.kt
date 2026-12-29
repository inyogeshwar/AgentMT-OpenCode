package com.inyogeshwar.agentmt.feature.chat

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.agent.ToolGate
import com.inyogeshwar.agentmt.app.theme.LocalExtra

/** Built-in browser tools and installed-extension tools (they drive the same WebViews). */
fun isBrowserTool(name: String): Boolean = name in ToolGate.BROWSER || name.startsWith(ToolGate.EXTENSION_PREFIX)

/** True when the current turn (everything after the last user message) has used the browser. */
fun browserUsedThisTurn(items: List<ChatItem>): Boolean = items.takeLastWhile { it !is ChatItem.User }.any {
    when (it) {
        is ChatItem.ToolStep -> isBrowserTool(it.name)
        is ChatItem.Activity -> it.steps.any { s -> isBrowserTool(s.name) }
        else -> false
    }
}

/**
 * The live view of the agent's browser inside the chat: the page it is on (title + URL), a thumbnail refreshed after
 * each browser step, and what it is doing now ("Clicking element [4]"). Tapping opens the full Browser. It only exists
 * while the turn runs; afterwards the steps stay in the "Worked" row.
 */
@Composable
fun BrowserLiveCard(action: String?, title: String, url: String, shot: Bitmap?, active: Boolean, onOpen: () -> Unit) {
    val extra = LocalExtra.current
    val inf = rememberInfiniteTransition(label = "browserPulse")
    val pulse by inf.animateFloat(0.35f, 0.85f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "browserPulseAlpha")
    val host = remember(url) { runCatching { android.net.Uri.parse(url).host }.getOrNull()?.removePrefix("www.").orEmpty() }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.3.dp, (if (active) extra.toolRunning.copy(alpha = pulse) else MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onOpen)
            .animateContentSize()
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(extra.toolRunning.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Language, null, Modifier.size(18.dp), tint = extra.toolRunning)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title.ifBlank { host.ifBlank { "Browser" } }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (url.isNotBlank()) Text(url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (active) { CircularProgressIndicator(Modifier.size(11.dp), strokeWidth = 1.6.dp, color = extra.toolRunning); Spacer(Modifier.width(6.dp)) }
                    Text(action ?: if (active) "Working in the browser" else "Waiting for the next step",
                        style = MaterialTheme.typography.labelSmall, color = extra.toolRunning, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open browser", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp).aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Crossfade(shot, label = "browserShot") { bmp ->
                if (bmp != null && !bmp.isRecycled) Image(bmp.asImageBitmap(), "Page screenshot", Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter)
                else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Preview after the first step", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
