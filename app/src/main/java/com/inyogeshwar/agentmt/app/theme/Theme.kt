package com.inyogeshwar.agentmt.app.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inyogeshwar.agentmt.data.prefs.AppPalette
import com.inyogeshwar.agentmt.data.prefs.ThemeMode

/*
 * Design system v4 "Nova" (v0.13) — AgentMT's own look: dark-first, cool graphite / slate neutrals,
 * an indigo-violet brand accent, a teal accent for live state and actions, and sans-serif type throughout.
 * Every colour below is a seed; containers derive from them. Material You dynamic colour stays optional.
 */

// ---------- Seed palette ----------
object Ember {
    // Brand (the object keeps its old name so existing references compile)
    val ember = Color(0xFF8B7CFF)        // brand accent on dark: indigo-violet
    val emberDeep = Color(0xFF5B47E0)    // brand accent on light
    val emberGlow = Color(0xFFB9AEFF)
    val sage = Color(0xFF2DD4BF)         // actions / live state (dark): teal
    val sageDeep = Color(0xFF0F8F80)     // actions / live state (light)
    val mint = Color(0xFF4ADE80)
    val amber = Color(0xFFFBBF24)
    val rose = Color(0xFFFB7185)

    // Neutral surfaces (dark) — cool graphite
    val dBg = Color(0xFF0E0F13)
    val dSurface = Color(0xFF13141A)
    val dSurfaceVariant = Color(0xFF22242D)
    val dOnSurface = Color(0xFFE8E9F0)
    val dOnSurfaceVariant = Color(0xFF9A9CAD)
    val dOutline = Color(0xFF3A3D4A)

    // Neutral surfaces (light) — cool slate
    val lBg = Color(0xFFF6F7FB)
    val lSurface = Color(0xFFFFFFFF)
    val lSurfaceVariant = Color(0xFFE9EBF3)
    val lOnSurface = Color(0xFF15161C)
    val lOnSurfaceVariant = Color(0xFF5D6072)
    val lOutline = Color(0xFFCDD0DC)
}

private object Seed {
    val violet = Ember.ember
    val violetDeep = Ember.emberDeep
    val cyan = Ember.sage
    val cyanDeep = Ember.sageDeep
    val mint = Ember.mint
    val amber = Ember.amber
    val rose = Ember.rose
    val dBg = Ember.dBg
    val dSurface = Ember.dSurface
    val dSurfaceVariant = Ember.dSurfaceVariant
    val dOnSurface = Ember.dOnSurface
    val dOnSurfaceVariant = Ember.dOnSurfaceVariant
    val dOutline = Ember.dOutline
    val lBg = Ember.lBg
    val lSurface = Ember.lSurface
    val lSurfaceVariant = Ember.lSurfaceVariant
    val lOnSurface = Ember.lOnSurface
    val lOnSurfaceVariant = Ember.lOnSurfaceVariant
    val lOutline = Ember.lOutline
}

/** App-specific semantic colours used throughout chat and tool UI. */
@Immutable
data class Extra(
    val success: Color,
    val warning: Color,
    val danger: Color,
    val code: Color,
    val codeText: Color,
    val userBubble: Color,
    val subtle: Color,
    // identity & status
    val reasoning: Color,
    val action: Color,
    val link: Color,
    val toolRunning: Color,
    val toolSuccess: Color,
    val toolError: Color,
    val surfaceRaised: Color,
    val border: Color,
    val headerWash: Color = Color(0xFFE47D59),
    val headerWashDeep: Color = Color(0xFFC15838),
)

val LocalExtra = staticCompositionLocalOf { DarkExtra }

private val DarkExtra = Extra(
    success = Seed.mint,
    warning = Seed.amber,
    danger = Seed.rose,
    code = Color(0xFF0A0B0E),
    codeText = Color(0xFFDDE0EA),
    userBubble = Color(0xFF262838),
    subtle = Color(0xFF7F8296),
    reasoning = Seed.violet,
    action = Seed.cyan,
    link = Color(0xFFA99DFF),
    toolRunning = Seed.cyan,
    toolSuccess = Seed.mint,
    toolError = Seed.rose,
    surfaceRaised = Color(0xFF1C1E26),
    border = Color(0xFF2A2C37),
)

private val LightExtra = Extra(
    success = Color(0xFF2E8A47),
    warning = Color(0xFFA36A06),
    danger = Color(0xFFC23B3B),
    code = Color(0xFFEFF1F7),
    codeText = Color(0xFF1E2030),
    userBubble = Color(0xFFE8E6FF),
    subtle = Color(0xFF7A7D8F),
    reasoning = Seed.violetDeep,
    action = Seed.cyanDeep,
    link = Color(0xFF5B47E0),
    toolRunning = Seed.cyanDeep,
    toolSuccess = Color(0xFF2E8A47),
    toolError = Color(0xFFC23B3B),
    surfaceRaised = Color(0xFFFFFFFF),
    border = Color(0xFFE2E4EE),
)

/** Agent identity colours — stable per agent. */
object AgentColors {
    val list = listOf(
        Color(0xFF8B7CFF), // violet
        Color(0xFF2DD4BF), // teal
        Color(0xFF4ADE80), // mint
        Color(0xFFFBBF24), // amber
        Color(0xFFFB7185), // rose
        Color(0xFF60A5FA), // blue
    )
    fun forIndex(i: Int): Color = list[i.coerceAtLeast(0) % list.size]
}

/** Compact type ramp shared by chat and tool surfaces. */
object TypeRamp {
    val badge = 10.sp
    val meta = 11.5.sp
    val tool = 12.5.sp
    val title = 14.sp
    val body = 15.sp
    val display = 16.5.sp
    val code = 12.5.sp
}

/** Spacing rhythm. */
object Space {
    val xs = 2.dp; val sm = 4.dp; val md = 8.dp; val lg = 12.dp
    val xl = 16.dp; val xxl = 24.dp
}

// ---------- Material 3 schemes ----------
private val Dark = darkColorScheme(
    primary = Seed.violet,
    onPrimary = Color(0xFF14104A),
    primaryContainer = Color(0xFF2C2667),
    onPrimaryContainer = Color(0xFFE3DFFF),
    secondary = Seed.cyan,
    onSecondary = Color(0xFF032B26),
    secondaryContainer = Color(0xFF12403A),
    onSecondaryContainer = Color(0xFFC2F5EC),
    tertiary = Seed.mint,
    onTertiary = Color(0xFF0B2A14),
    tertiaryContainer = Color(0xFF233A27),
    onTertiaryContainer = Color(0xFFC7F0CF),
    background = Seed.dBg,
    onBackground = Seed.dOnSurface,
    surface = Seed.dSurface,
    onSurface = Seed.dOnSurface,
    surfaceVariant = Seed.dSurfaceVariant,
    onSurfaceVariant = Seed.dOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF0A0B0E),
    surfaceContainerLow = Color(0xFF16171E),
    surfaceContainer = Color(0xFF1A1B23),
    surfaceContainerHigh = Color(0xFF20222B),
    surfaceContainerHighest = Color(0xFF292B36),
    surfaceBright = Color(0xFF292B36),
    surfaceDim = Color(0xFF0B0C10),
    inverseSurface = Color(0xFFE8E9F0),
    inverseOnSurface = Color(0xFF15161C),
    inversePrimary = Seed.violetDeep,
    outline = Seed.dOutline,
    outlineVariant = Color(0xFF262833),
    error = Seed.rose,
    onError = Color(0xFF2E0B0B),
    errorContainer = Color(0xFF4A2424),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)

private val Light = lightColorScheme(
    primary = Seed.violetDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE7E3FF),
    onPrimaryContainer = Color(0xFF1C1366),
    secondary = Seed.cyanDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDF4EE),
    onSecondaryContainer = Color(0xFF06372F),
    tertiary = Color(0xFF2E8A47),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD8F1DD),
    onTertiaryContainer = Color(0xFF0E3A1A),
    background = Seed.lBg,
    onBackground = Seed.lOnSurface,
    surface = Seed.lSurface,
    onSurface = Seed.lOnSurface,
    surfaceVariant = Seed.lSurfaceVariant,
    onSurfaceVariant = Seed.lOnSurfaceVariant,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F2F8),
    surfaceContainer = Color(0xFFECEEF5),
    surfaceContainerHigh = Color(0xFFE6E8F1),
    surfaceContainerHighest = Color(0xFFDDE0EB),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFDFE1EA),
    inverseSurface = Color(0xFF1E2030),
    inverseOnSurface = Color(0xFFF6F7FB),
    inversePrimary = Seed.violet,
    outline = Seed.lOutline,
    outlineVariant = Color(0xFFE2E4EE),
    error = Color(0xFFC23B3B),
    onError = Color.White,
    errorContainer = Color(0xFFFBE0DE),
    onErrorContainer = Color(0xFF5E1212),
    scrim = Color(0xFF000000),
)

/** JetBrains Mono (OFL, bundled since v0.14) for code, terminal output and token counts. */
val Mono = FontFamily(
    androidx.compose.ui.text.font.Font(com.inyogeshwar.agentmt.R.font.jetbrains_mono_regular, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(com.inyogeshwar.agentmt.R.font.jetbrains_mono_bold, FontWeight.Bold),
)

/** Inter (OFL, bundled since v0.14): the app's one sans-serif. Glyphs outside Latin fall back to the system font. */
val Sans = FontFamily(
    androidx.compose.ui.text.font.Font(com.inyogeshwar.agentmt.R.font.inter_regular, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(com.inyogeshwar.agentmt.R.font.inter_medium, FontWeight.Medium),
    androidx.compose.ui.text.font.Font(com.inyogeshwar.agentmt.R.font.inter_semibold, FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(com.inyogeshwar.agentmt.R.font.inter_bold, FontWeight.Bold),
)

/** Display face for headlines and the wordmark (no serif anywhere since v0.13). */
val Display = Sans

private val AppType = Typography().let { t0 ->
    val t = Typography(
        displayLarge = t0.displayLarge.copy(fontFamily = Sans), displayMedium = t0.displayMedium.copy(fontFamily = Sans),
        displaySmall = t0.displaySmall.copy(fontFamily = Sans), headlineLarge = t0.headlineLarge.copy(fontFamily = Sans),
        headlineMedium = t0.headlineMedium.copy(fontFamily = Sans), headlineSmall = t0.headlineSmall.copy(fontFamily = Sans),
        titleLarge = t0.titleLarge.copy(fontFamily = Sans), titleMedium = t0.titleMedium.copy(fontFamily = Sans),
        titleSmall = t0.titleSmall.copy(fontFamily = Sans), bodyLarge = t0.bodyLarge.copy(fontFamily = Sans),
        bodyMedium = t0.bodyMedium.copy(fontFamily = Sans), bodySmall = t0.bodySmall.copy(fontFamily = Sans),
        labelLarge = t0.labelLarge.copy(fontFamily = Sans), labelMedium = t0.labelMedium.copy(fontFamily = Sans),
        labelSmall = t0.labelSmall.copy(fontFamily = Sans),
    )
    t.copy(
        displayLarge = t.displayLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1.1).sp, lineHeight = 62.sp),
        displayMedium = t.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.9).sp, lineHeight = 50.sp),
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.7).sp, lineHeight = 42.sp),
        headlineLarge = t.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.7).sp, lineHeight = 38.sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.45).sp, lineHeight = 34.sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp, lineHeight = 30.sp),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = (-0.2).sp, lineHeight = 26.sp),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = (-0.1).sp, lineHeight = 22.sp),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
        bodyLarge = TextStyle(fontFamily = Sans, fontSize = 15.5.sp, lineHeight = 23.5.sp, letterSpacing = 0.sp),
        bodyMedium = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.05.sp),
        bodySmall = TextStyle(fontFamily = Sans, fontSize = 12.5.sp, lineHeight = 17.5.sp, letterSpacing = 0.1.sp),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, letterSpacing = 0.05.sp),
        labelMedium = t.labelMedium.copy(fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.15.sp),
        labelSmall = t.labelSmall.copy(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.25.sp),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private data class PaletteSpec(
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkPrimaryContainer: Color,
    val darkOnPrimaryContainer: Color,
    val lightPrimary: Color,
    val lightPrimaryContainer: Color,
    val lightOnPrimaryContainer: Color,
    val darkAction: Color,
    val darkBg: Color = Seed.dBg,
    val darkSurface: Color = Seed.dSurface,
    val darkSurfaceLow: Color = Color(0xFF16171E),
    val darkSurfaceHigh: Color = Color(0xFF20222B),
    val darkSurfaceHighest: Color = Color(0xFF292B36),
    val darkCode: Color = Color(0xFF0A0B0E),
    val darkOutlineVariant: Color = Color(0xFF262833),
    val lightBg: Color = Seed.lBg,
    val lightSurface: Color = Seed.lSurface,
    val lightSurfaceLow: Color = Color(0xFFF1F2F8),
    val lightSurfaceContainer: Color = Color(0xFFECEEF5),
    val lightSurfaceHigh: Color = Color(0xFFE6E8F1),
    val lightSurfaceHighest: Color = Color(0xFFDDE0EB),
    val lightOutlineVariant: Color = Color(0xFFE2E4EE),
    val lightOnSurface: Color = Seed.lOnSurface,
    val lightOnSurfaceVariant: Color = Seed.lOnSurfaceVariant,
)

private fun specFor(palette: AppPalette): PaletteSpec = when (palette) {
    AppPalette.Nova, AppPalette.Ember -> PaletteSpec(
        darkPrimary = Seed.violet,
        darkOnPrimary = Color(0xFF14104A),
        darkPrimaryContainer = Color(0xFF2C2667),
        darkOnPrimaryContainer = Color(0xFFE3DFFF),
        lightPrimary = Seed.violetDeep,
        lightPrimaryContainer = Color(0xFFE7E3FF),
        lightOnPrimaryContainer = Color(0xFF1C1366),
        darkAction = Seed.cyan,
    )
    AppPalette.Warm -> PaletteSpec(
        darkPrimary = Color(0xFFE08564),
        darkOnPrimary = Color(0xFF2C1208),
        darkPrimaryContainer = Color(0xFF4A2B20),
        darkOnPrimaryContainer = Color(0xFFFFDDD1),
        lightPrimary = Color(0xFFC45735),
        lightPrimaryContainer = Color(0xFFFBE8E1),
        lightOnPrimaryContainer = Color(0xFF5C210E),
        darkAction = Color(0xFFE08564),
        darkBg = Color(0xFF191815),
        darkSurface = Color(0xFF201F1B),
        darkSurfaceLow = Color(0xFF262520),
        darkSurfaceHigh = Color(0xFF2F2E28),
        darkSurfaceHighest = Color(0xFF3A3831),
        darkCode = Color(0xFF13120F),
        darkOutlineVariant = Color(0xFF3A3831),
        lightBg = Color(0xFFF9F7F3),
        lightSurface = Color(0xFFFFFFFF),
        lightSurfaceLow = Color(0xFFFFFFFF),
        lightSurfaceContainer = Color(0xFFF1EDE5),
        lightSurfaceHigh = Color(0xFFEAE5DC),
        lightSurfaceHighest = Color(0xFFE0DBD1),
        lightOutlineVariant = Color(0xFFE4DFD6),
        lightOnSurface = Color(0xFF181816),
        lightOnSurfaceVariant = Color(0xFF66625B),
    )
    AppPalette.AgentCyan -> PaletteSpec(
        darkPrimary = Color(0xFF56CCF2),
        darkOnPrimary = Color(0xFF042230),
        darkPrimaryContainer = Color(0xFF133A4B),
        darkOnPrimaryContainer = Color(0xFFC5F0FF),
        lightPrimary = Color(0xFF0284C7),
        lightPrimaryContainer = Color(0xFFE0F2FE),
        lightOnPrimaryContainer = Color(0xFF073B57),
        darkAction = Color(0xFF56CCF2),
        darkBg = Color(0xFF0F161D),
        darkSurface = Color(0xFF131C24),
        darkSurfaceLow = Color(0xFF17222B),
        darkSurfaceHigh = Color(0xFF1E2B36),
        darkSurfaceHighest = Color(0xFF263643),
        darkCode = Color(0xFF0B1117),
        darkOutlineVariant = Color(0xFF283846),
    )
    AppPalette.Midnight -> PaletteSpec(
        darkPrimary = Color(0xFFA78BFA),
        darkOnPrimary = Color(0xFF221048),
        darkPrimaryContainer = Color(0xFF372463),
        darkOnPrimaryContainer = Color(0xFFE9DDFF),
        lightPrimary = Color(0xFF6D28D9),
        lightPrimaryContainer = Color(0xFFEDE9FE),
        lightOnPrimaryContainer = Color(0xFF2E1065),
        darkAction = Color(0xFF818CF8),
        darkBg = Color(0xFF12111B),
        darkSurface = Color(0xFF181624),
        darkSurfaceLow = Color(0xFF1D1B2B),
        darkSurfaceHigh = Color(0xFF262338),
        darkSurfaceHighest = Color(0xFF302C46),
        darkCode = Color(0xFF0D0C14),
        darkOutlineVariant = Color(0xFF332F4A),
    )
    AppPalette.Matrix -> PaletteSpec(
        darkPrimary = Color(0xFF34D399),
        darkOnPrimary = Color(0xFF05291B),
        darkPrimaryContainer = Color(0xFF12412E),
        darkOnPrimaryContainer = Color(0xFFBDF7DF),
        lightPrimary = Color(0xFF059669),
        lightPrimaryContainer = Color(0xFFD1FAE5),
        lightOnPrimaryContainer = Color(0xFF064E3B),
        darkAction = Color(0xFF34D399),
        darkBg = Color(0xFF0E1613),
        darkSurface = Color(0xFF131D19),
        darkSurfaceLow = Color(0xFF17241F),
        darkSurfaceHigh = Color(0xFF1E2E28),
        darkSurfaceHighest = Color(0xFF273B33),
        darkCode = Color(0xFF0A100D),
        darkOutlineVariant = Color(0xFF273B33),
    )
    AppPalette.Ocean -> PaletteSpec(
        darkPrimary = Color(0xFF60A5FA),
        darkOnPrimary = Color(0xFF082246),
        darkPrimaryContainer = Color(0xFF17386B),
        darkOnPrimaryContainer = Color(0xFFD5E6FF),
        lightPrimary = Color(0xFF2563EB),
        lightPrimaryContainer = Color(0xFFDBEAFE),
        lightOnPrimaryContainer = Color(0xFF1E3A8A),
        darkAction = Color(0xFF38BDF8),
        darkBg = Color(0xFF0F1520),
        darkSurface = Color(0xFF141C29),
        darkSurfaceLow = Color(0xFF182231),
        darkSurfaceHigh = Color(0xFF202C3E),
        darkSurfaceHighest = Color(0xFF28364C),
        darkCode = Color(0xFF0B1018),
        darkOutlineVariant = Color(0xFF2B3A52),
    )
    AppPalette.Rose -> PaletteSpec(
        darkPrimary = Color(0xFFF472B6),
        darkOnPrimary = Color(0xFF3B0924),
        darkPrimaryContainer = Color(0xFF5A193B),
        darkOnPrimaryContainer = Color(0xFFFFD6EB),
        lightPrimary = Color(0xFFDB2777),
        lightPrimaryContainer = Color(0xFFFCE7F3),
        lightOnPrimaryContainer = Color(0xFF831843),
        darkAction = Color(0xFFF472B6),
        darkBg = Color(0xFF181217),
        darkSurface = Color(0xFF20181F),
        darkSurfaceLow = Color(0xFF261D25),
        darkSurfaceHigh = Color(0xFF312530),
        darkSurfaceHighest = Color(0xFF3C2D3B),
        darkCode = Color(0xFF120D11),
        darkOutlineVariant = Color(0xFF423140),
    )
}

@Composable
fun AgentMTTheme(
    mode: ThemeMode,
    dynamic: Boolean,
    palette: AppPalette = AppPalette.Nova,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
    }
    val spec = specFor(palette)
    val ctx = LocalContext.current
    val scheme = when {
        dynamic && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark.copy(
            primary = spec.darkPrimary,
            onPrimary = spec.darkOnPrimary,
            primaryContainer = spec.darkPrimaryContainer,
            onPrimaryContainer = spec.darkOnPrimaryContainer,
            secondary = spec.darkAction,
            secondaryContainer = spec.darkPrimaryContainer,
            onSecondaryContainer = spec.darkOnPrimaryContainer,
            background = spec.darkBg,
            surface = spec.darkSurface,
            surfaceContainerLowest = spec.darkCode,
            surfaceContainerLow = spec.darkSurfaceLow,
            surfaceContainer = spec.darkSurfaceLow,
            surfaceContainerHigh = spec.darkSurfaceHigh,
            surfaceContainerHighest = spec.darkSurfaceHighest,
            surfaceBright = spec.darkSurfaceHighest,
            surfaceDim = spec.darkCode,
            inversePrimary = spec.lightPrimary,
            outlineVariant = spec.darkOutlineVariant,
        )
        else -> Light.copy(
            primary = spec.lightPrimary,
            primaryContainer = spec.lightPrimaryContainer,
            onPrimaryContainer = spec.lightOnPrimaryContainer,
            secondary = spec.lightPrimary,
            secondaryContainer = spec.lightPrimaryContainer,
            onSecondaryContainer = spec.lightOnPrimaryContainer,
            inversePrimary = spec.darkPrimary,
            background = spec.lightBg,
            surface = spec.lightSurface,
            onBackground = spec.lightOnSurface,
            onSurface = spec.lightOnSurface,
            onSurfaceVariant = spec.lightOnSurfaceVariant,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = spec.lightSurfaceLow,
            surfaceContainer = spec.lightSurfaceContainer,
            surfaceContainerHigh = spec.lightSurfaceHigh,
            surfaceContainerHighest = spec.lightSurfaceHighest,
            outlineVariant = spec.lightOutlineVariant,
        )
    }
    val extra = if (dark) {
        DarkExtra.copy(
            code = spec.darkCode,
            userBubble = spec.darkSurfaceHigh,
            reasoning = spec.darkPrimary,
            action = spec.darkAction,
            link = spec.darkPrimary,
            toolRunning = spec.darkAction,
            surfaceRaised = spec.darkSurfaceHigh,
            border = spec.darkOutlineVariant,
            headerWash = spec.darkPrimary,
            headerWashDeep = spec.darkPrimaryContainer,
        )
    } else {
        LightExtra.copy(
            code = spec.lightSurfaceContainer,
            codeText = spec.lightOnSurface,
            userBubble = if (palette == AppPalette.Warm) Color(0xFFEDE8DF) else spec.lightSurfaceContainer,
            subtle = spec.lightOnSurfaceVariant,
            reasoning = spec.lightPrimary,
            action = spec.lightPrimary,
            link = spec.lightPrimary,
            toolRunning = spec.lightPrimary,
            surfaceRaised = spec.lightSurface,
            border = spec.lightOutlineVariant,
            headerWash = if (palette == AppPalette.Warm) Color(0xFFE47D59) else spec.lightPrimary,
            headerWashDeep = if (palette == AppPalette.Warm) Color(0xFFC15838) else spec.lightPrimary,
        )
    }
    // Keep status / navigation bar icons readable when the in-app theme differs from the system theme.
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) {
        androidx.compose.runtime.SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            val ctl = androidx.core.view.WindowCompat.getInsetsController(window, view)
            ctl.isAppearanceLightStatusBars = !dark
            ctl.isAppearanceLightNavigationBars = !dark
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalExtra provides extra) {
        MaterialTheme(colorScheme = scheme, typography = AppType, shapes = AppShapes, content = content)
    }
}
