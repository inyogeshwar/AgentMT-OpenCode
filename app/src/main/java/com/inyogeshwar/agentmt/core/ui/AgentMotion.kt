package com.inyogeshwar.agentmt.core.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Three dots that breathe in sequence while the agent is working. */
@Composable
fun AgentPulse(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val t by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "phase",
    )
    Canvas(modifier.size(width = 28.dp, height = 10.dp)) {
        repeat(3) { i ->
            val wave = sin((t - i * 0.18f) * 2 * PI).toFloat()
            drawCircle(
                color = color.copy(alpha = 0.6f + 0.4f * wave),
                radius = 3.dp.toPx() + wave * 1.dp.toPx(),
                center = Offset(4.dp.toPx() + i * 10.dp.toPx(), size.height / 2),
            )
        }
    }
}

/** One tool call: a single line that expands to show its output. */
@Composable
fun ToolStepCard(
    title: String,
    output: String,
    running: Boolean,
    failed: Boolean,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.clickable { open = !open }.animateContentSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.width(8.dp))
                if (running) {
                    AgentPulse()
                } else {
                    Text(
                        text = if (failed) "✕" else "✓",
                        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (open && output.isNotBlank()) {
                Text(
                    text = output.take(2000),
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** Smooth spring scale feedback on press for cards, chips and primary controls. */
@Composable
fun Modifier.pressScale(pressed: Boolean, scaleDown: Float = 0.97f): Modifier {
    val scale by animateFloatAsState(
        targetValue = if (pressed) scaleDown else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press_scale",
    )
    return this.graphicsLayer(scaleX = scale, scaleY = scale)
}

/**
 * Translucent glass-inspired surface with a subtle vertical sheen and crisp specular top border.
 * Pure Compose (works on all Android versions with zero shader/library overhead).
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.large,
    alpha: Float = 0.88f,
    content: @Composable BoxScope.() -> Unit,
) {
    val bg = MaterialTheme.colorScheme.surfaceContainerLow
    val isDark = bg.luminance() < 0.5f
    val borderBrush = androidx.compose.ui.graphics.Brush.verticalGradient(
        listOf(
            if (isDark) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.16f)
            else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.95f),
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.45f else 0.65f),
        )
    )
    val fillBrush = androidx.compose.ui.graphics.Brush.verticalGradient(
        listOf(
            bg.copy(alpha = (alpha + 0.06f).coerceAtMost(0.98f)),
            bg.copy(alpha = alpha),
        )
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(fillBrush, shape)
            .border(0.8.dp, borderBrush, shape),
        content = content,
    )
}
