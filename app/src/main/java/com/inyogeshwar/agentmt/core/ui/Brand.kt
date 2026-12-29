package com.inyogeshwar.agentmt.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The AgentMT "Orbit" mark, drawn in code so it scales crisply and can animate.
 *
 *  - An indigo-violet squircle tile (gradient).
 *  - A terminal prompt `>_` in the middle: the agent writes code.
 *  - An open orbit around it: the agent loop (think → act → check).
 *  - A four-point spark sitting in the orbit's gap: the model's reasoning.
 *
 * Same geometry as res/drawable/ic_launcher_foreground.xml and branding/icon.svg (108 × 108 grid).
 */
object BrandColors {
    // Matched to branding/icon-rounded-512.png: warm coral-terracotta gradient.
    val emberTop = Color(0xFFE47D59)
    val emberBottom = Color(0xFFC15838)
    val ember = Color(0xFFD46845)
}

private const val ORBIT_START = -10f   // degrees, 0 = 3 o'clock, clockwise
private const val ORBIT_SWEEP = 290f

/**
 * @param drawProgress 0..1 — how much of the mark is drawn (orbit, prompt, spark appear in turn).
 * @param spin degrees the orbit + spark are rotated by (used for the "working" state).
 * @param cursorAlpha alpha of the `_` cursor (blinks while working / on splash).
 */
@Composable
fun Logo(
    size: Dp = 32.dp,
    modifier: Modifier = Modifier,
    tile: Boolean = true,
    drawProgress: Float = 1f,
    spin: Float = 0f,
    cursorAlpha: Float = 1f,
    sparkScale: Float = 1f,
) {
    val markColor = if (tile) Color.White else MaterialTheme.colorScheme.primary
    Canvas(modifier.size(size)) { drawBrandMark(tile, markColor, drawProgress, spin, cursorAlpha, sparkScale) }
}

/** The logo while the agent is working: the orbit turns and the cursor blinks. Cheap: one infinite transition. */
@Composable
fun WorkingLogo(size: Dp = 32.dp, modifier: Modifier = Modifier, working: Boolean = true) {
    if (!working) { Logo(size, modifier); return }
    val t = rememberInfiniteTransition(label = "logoWork")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "spin")
    val blink by t.animateFloat(1f, 0.15f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "blink")
    Logo(size, modifier, spin = spin, cursorAlpha = blink)
}

/** Draw-on intro animation, used on the splash screen and onboarding. Plays once, then the cursor keeps blinking. */
@Composable
fun AnimatedLogo(size: Dp = 96.dp, modifier: Modifier = Modifier, tile: Boolean = true, loopCursor: Boolean = true) {
    val draw = remember { Animatable(0f) }
    val pop = remember { Animatable(0.82f) }
    val spark = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { pop.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
        draw.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        spark.animateTo(1.25f, tween(160)); spark.animateTo(1f, tween(200))
    }
    val t = rememberInfiniteTransition(label = "logoIntro")
    val blink by t.animateFloat(1f, 0.1f, infiniteRepeatable(tween(560), RepeatMode.Reverse), label = "blink")
    Logo(
        size, modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = pop.value.coerceIn(0f, 1f) },
        tile = tile, drawProgress = draw.value, sparkScale = spark.value,
        cursorAlpha = if (draw.value < 1f || !loopCursor) 1f else blink,
    )
}

/**
 * In-app branded splash: animated mark + wordmark. Shown briefly on a cold start after the system splash.
 * Tap anywhere to skip. Calls [onFinished] when done.
 */
@Composable
fun BrandSplash(onFinished: () -> Unit, durationMs: Long = 1100) {
    val fade = remember { Animatable(1f) }
    val word = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { delay(380); word.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        delay(durationMs)
        fade.animateTo(0f, tween(220))
        onFinished()
    }
    Box(
        Modifier.fillMaxSize().alpha(fade.value).background(MaterialTheme.colorScheme.background)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onFinished),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            AnimatedLogo(104.dp)
            Spacer(Modifier.height(22.dp))
            Text(
                "AgentMT Open", fontFamily = com.inyogeshwar.agentmt.app.theme.Display, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = (-0.8).sp,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.graphicsLayer { alpha = word.value; translationY = (1f - word.value) * 24f },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "your coding agent, in your pocket", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { alpha = word.value * 0.9f },
            )
        }
    }
}

private fun DrawScope.drawBrandMark(tile: Boolean, mark: Color, progress: Float, spin: Float, cursorAlpha: Float, sparkScale: Float) {
    val k = size.minDimension / 108f
    val c = Offset(54 * k, 54 * k)
    if (tile) {
        drawRoundRect(
            Brush.linearGradient(listOf(BrandColors.emberTop, BrandColors.emberBottom), Offset(4 * k, 4 * k), Offset(104 * k, 104 * k)),
            Offset(4 * k, 4 * k), Size(100 * k, 100 * k), CornerRadius(30 * k),
        )
    }
    // Phases: orbit 0..0.55, prompt 0.35..0.85, spark 0.75..1
    fun phase(a: Float, b: Float) = ((progress - a) / (b - a)).coerceIn(0f, 1f)
    val pOrbit = phase(0f, 0.55f)
    val pPrompt = phase(0.35f, 0.85f)
    val pSpark = phase(0.75f, 1f)
    val w = 6.5f * k

    rotate(spin, c) {
        if (pOrbit > 0f) {
            val r = 30 * k
            drawArc(
                mark.copy(alpha = mark.alpha * 0.95f), ORBIT_START, ORBIT_SWEEP * pOrbit, false,
                Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(w, cap = StrokeCap.Round),
            )
        }
        if (pSpark > 0f) {
            // Spark sits in the gap of the orbit (centre of the gap at -45°).
            val ang = Math.toRadians(-45.0)
            val r = 30 * k
            val sc = Offset(c.x + (r * kotlin.math.cos(ang)).toFloat(), c.y + (r * kotlin.math.sin(ang)).toFloat())
            scale(pSpark * sparkScale, sc) { drawPath(sparkPath(sc, 10.5f * k), mark) }
        }
    }
    if (pPrompt > 0f) {
        val chevron = Path().apply { moveTo(40 * k, 43 * k); lineTo(51 * k, 54 * k); lineTo(40 * k, 65 * k) }
        val partial = if (pPrompt >= 1f) chevron else Path().also { out ->
            val pm = PathMeasure(); pm.setPath(chevron, false)
            pm.getSegment(0f, pm.length * (pPrompt / 0.7f).coerceAtMost(1f), out, true)
        }
        drawPath(partial, mark, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val pCursor = ((pPrompt - 0.7f) / 0.3f).coerceIn(0f, 1f)
        if (pCursor > 0f) {
            drawLine(mark.copy(alpha = mark.alpha * cursorAlpha), Offset(56 * k, 65 * k), Offset((56 + 12 * pCursor) * k, 65 * k), w, StrokeCap.Round)
        }
    }
}

private fun sparkPath(c: Offset, r: Float): Path = Path().apply {
    val i = r * 0.22f
    moveTo(c.x, c.y - r)
    quadraticTo(c.x + i, c.y - i, c.x + r, c.y)
    quadraticTo(c.x + i, c.y + i, c.x, c.y + r)
    quadraticTo(c.x - i, c.y + i, c.x - r, c.y)
    quadraticTo(c.x - i, c.y - i, c.x, c.y - r)
    close()
}
