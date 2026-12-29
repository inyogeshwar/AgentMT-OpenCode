package com.inyogeshwar.agentmt.desktop.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.inyogeshwar.agentmt.data.prefs.ThemeMode

/* Nova (v0.13) tokens, copied from the Android app's Theme.kt: dark-first graphite neutrals, indigo-violet brand,
 * teal for live state and actions, sans-serif type. */
object Nova {
    val violet = Color(0xFF8B7CFF)
    val violetDeep = Color(0xFF5B47E0)
    val teal = Color(0xFF2DD4BF)
    val tealDeep = Color(0xFF0F8F80)
    val mint = Color(0xFF4ADE80)
    val amber = Color(0xFFFBBF24)
    val rose = Color(0xFFFB7185)

    val dBg = Color(0xFF0E0F13)
    val dSurface = Color(0xFF13141A)
    val dSurfaceVariant = Color(0xFF22242D)
    val dOnSurface = Color(0xFFE8E9F0)
    val dOnSurfaceVariant = Color(0xFF9A9CAD)
    val dOutline = Color(0xFF3A3D4A)

    val lBg = Color(0xFFF6F7FB)
    val lSurface = Color(0xFFFFFFFF)
    val lSurfaceVariant = Color(0xFFE9EBF3)
    val lOnSurface = Color(0xFF15161C)
    val lOnSurfaceVariant = Color(0xFF5D6072)
    val lOutline = Color(0xFFCDD0DC)
}

@Immutable
data class Extra(
    val success: Color, val warning: Color, val danger: Color,
    val code: Color, val codeText: Color, val userBubble: Color, val subtle: Color,
    val reasoning: Color, val action: Color, val link: Color,
    val surfaceRaised: Color, val border: Color, val sidebar: Color,
)

private val DarkExtra = Extra(
    success = Nova.mint, warning = Nova.amber, danger = Nova.rose,
    code = Color(0xFF0A0B0E), codeText = Color(0xFFDDE0EA), userBubble = Color(0xFF262838), subtle = Color(0xFF7F8296),
    reasoning = Nova.violet, action = Nova.teal, link = Color(0xFFA99DFF),
    surfaceRaised = Color(0xFF1C1E26), border = Color(0xFF2A2C37), sidebar = Color(0xFF111217),
)

private val LightExtra = Extra(
    success = Color(0xFF2E8A47), warning = Color(0xFFA36A06), danger = Color(0xFFC23B3B),
    code = Color(0xFFEFF1F7), codeText = Color(0xFF1E2030), userBubble = Color(0xFFE8E6FF), subtle = Color(0xFF7A7D8F),
    reasoning = Nova.violetDeep, action = Nova.tealDeep, link = Color(0xFF5B47E0),
    surfaceRaised = Color(0xFFFFFFFF), border = Color(0xFFE2E4EE), sidebar = Color(0xFFEEF0F6),
)

val LocalExtra = staticCompositionLocalOf { DarkExtra }

private val darkScheme = darkColorScheme(
    primary = Nova.violet, onPrimary = Color(0xFF0E0C24), primaryContainer = Color(0xFF2B2560), onPrimaryContainer = Color(0xFFE3DEFF),
    secondary = Nova.teal, onSecondary = Color(0xFF00201C), secondaryContainer = Color(0xFF113A36), onSecondaryContainer = Color(0xFFB8F5EC),
    tertiary = Nova.amber, error = Nova.rose,
    background = Nova.dBg, onBackground = Nova.dOnSurface,
    surface = Nova.dSurface, onSurface = Nova.dOnSurface,
    surfaceVariant = Nova.dSurfaceVariant, onSurfaceVariant = Nova.dOnSurfaceVariant,
    surfaceContainer = Color(0xFF181920), surfaceContainerHigh = Color(0xFF1E2028), surfaceContainerHighest = Nova.dSurfaceVariant,
    surfaceContainerLow = Color(0xFF15161C), surfaceContainerLowest = Nova.dBg,
    outline = Nova.dOutline, outlineVariant = Color(0xFF2A2C37),
)

private val lightScheme = lightColorScheme(
    primary = Nova.violetDeep, onPrimary = Color.White, primaryContainer = Color(0xFFE6E2FF), onPrimaryContainer = Color(0xFF1C1259),
    secondary = Nova.tealDeep, onSecondary = Color.White, secondaryContainer = Color(0xFFD2F5EF), onSecondaryContainer = Color(0xFF00201C),
    tertiary = Color(0xFFA36A06), error = Color(0xFFC23B3B),
    background = Nova.lBg, onBackground = Nova.lOnSurface,
    surface = Nova.lSurface, onSurface = Nova.lOnSurface,
    surfaceVariant = Nova.lSurfaceVariant, onSurfaceVariant = Nova.lOnSurfaceVariant,
    surfaceContainer = Color(0xFFF0F1F7), surfaceContainerHigh = Color(0xFFEAECF3), surfaceContainerHighest = Nova.lSurfaceVariant,
    surfaceContainerLow = Color(0xFFF7F8FC), surfaceContainerLowest = Color.White,
    outline = Nova.lOutline, outlineVariant = Color(0xFFE2E4EE),
)

@Composable
fun NovaTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.Dark -> true; ThemeMode.Light -> false; ThemeMode.System -> isSystemInDarkTheme() }
    androidx.compose.runtime.CompositionLocalProvider(LocalExtra provides if (dark) DarkExtra else LightExtra) {
        MaterialTheme(
            colorScheme = if (dark) darkScheme else lightScheme,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
                large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(22.dp),
            ),
            content = content,
        )
    }
}
