package com.inyogeshwar.agentmt.data.prefs

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsStore(context: Context) : SettingsSource {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE).also { migrate(it) }
    private val _state = MutableStateFlow(read())
    override val state: StateFlow<AppSettings> = _state.asStateFlow()

    private fun read() = AppSettings(
        theme = runCatching { ThemeMode.valueOf(p.getString("theme", "Light")!!) }.getOrDefault(ThemeMode.Light),
        dynamicColor = p.getBoolean("dynamic", false),
        approvalMode = runCatching { ApprovalMode.valueOf(p.getString("approval", "AskWrites")!!) }.getOrDefault(ApprovalMode.AskWrites),
        defaultProviderId = p.getString("defProvider", null),
        defaultModelId = p.getString("defModel", null),
        maxSteps = p.getInt("maxSteps", 200),
        compactAtTokens = p.getInt("compactAtTokens", 40_000),
        onboarded = p.getBoolean("onboarded", false),
        keepAwake = p.getBoolean("keepAwake", true),
        customInstructions = p.getString("instructions", "") ?: "",
        reasoning = p.getString("reasoning", "medium") ?: "medium",
        defaultProfileId = p.getString("defProfile", null),
        fallbackProfileId = p.getString("fallbackProfile", null),
        rotateKeys = p.getBoolean("rotateKeys", true),
        maxAttempts = p.getInt("maxAttempts", 4),
        disabledSkills = p.getStringSet("disabledSkills", emptySet())?.toSet() ?: emptySet(),
        githubTokenSet = p.getBoolean("githubToken", false),
        autoContinue = p.getBoolean("autoContinue", true),
        instaboxEnabled = p.getBoolean("instaboxEnabled", false),
        instaboxMachineId = p.getString("instaboxMachine", "") ?: "",
        instaboxApiBase = p.getString("instaboxBase", "https://api.instabox.sh/v1") ?: "https://api.instabox.sh/v1",
        instaboxConnections = p.getString("instaboxConnections", "[]") ?: "[]",
        instaboxDefaultId = p.getString("instaboxDefaultId", "") ?: "",
        searchEngine = p.getString("searchEngine", "Google") ?: "Google",
        userName = p.getString("userName", "") ?: "",
        userPhotoPath = p.getString("userPhoto", "") ?: "",
        customInstructionsOn = p.getBoolean("customInstructionsOn", true),
        secretGuard = p.getBoolean("secretGuard", true),
        vpsHost = p.getString("vpsHost", "") ?: "",
        vpsPort = p.getInt("vpsPort", 22),
        vpsUser = p.getString("vpsUser", "root") ?: "root",
        vpsKeyAuth = p.getBoolean("vpsKeyAuth", true),
        vpsHosts = p.getString("vpsHosts", "[]") ?: "[]",
        vpsDefaultId = p.getString("vpsDefaultId", "") ?: "",
        effort = p.getString("effort", "auto") ?: "auto",
        showThinking = p.getBoolean("showThinking", true),
        voiceDone = p.getBoolean("voiceDone", false),
        webSearchProvider = p.getString("webSearchProvider", "Auto") ?: "Auto",
        browserAiAccess = p.getBoolean("browserAiAccess", true),
        browserWatchLive = p.getBoolean("browserWatchLive", true),
        browserDesktopDefault = p.getBoolean("browserDesktopDefault", false),
        browserAdBlock = p.getBoolean("browserAdBlock", true),
        browserOneTab = p.getBoolean("browserOneTab", false),
        recentModels = p.getString("recentModels", "[]") ?: "[]",
        palette = parsePalette(p.getString("palette", AppPalette.Warm.name), AppPalette.Warm),
        browserAlways = p.getBoolean("browserAlways", false),
        pluginRepos = p.getString("pluginRepos", "[]") ?: "[]",
        reaEnabled = p.getBoolean("reaEnabled", false),
        reaJadx = p.getBoolean("reaJadx", true),
        reaGhidra = p.getBoolean("reaGhidra", true),
        reaExtras = p.getBoolean("reaExtras", false),
        craftEnabled = p.getBoolean("craftEnabled", false),
        labsEnabled = p.getBoolean("labsEnabled", false),
        imageGenProviderId = p.getString("imageGenProviderId", "gemini") ?: "gemini",
        imageGenModel = p.getString("imageGenModel", "gemini-nano-banana-2.1") ?: "gemini-nano-banana-2.1",
        imageGenFreeOnly = p.getBoolean("imageGenFreeOnly", false),
        agentEngineMode = p.getString("agentEngineMode", "on_device") ?: "on_device",
        openCodePort = p.getInt("openCodePort", 4096),
        openCodeAutoStart = p.getBoolean("openCodeAutoStart", true),
    )

    private companion object {
        const val DESIGN_VERSION = 14

        /**
         * v0.14.13 one-time move to the Warm Light Material 3 Expressive look and Auto reasoning effort.
         */
        fun migrate(p: android.content.SharedPreferences) {
            if (p.getInt("designVersion", 0) >= DESIGN_VERSION) return
            p.edit()
                .putString("theme", ThemeMode.Light.name)
                .putString("palette", AppPalette.Warm.name)
                .putString("effort", "auto")
                .putInt("designVersion", DESIGN_VERSION)
                .apply()
        }
    }

    override fun update(f: (AppSettings) -> AppSettings) {
        val n = f(_state.value)
        p.edit()
            .putString("theme", n.theme.name)
            .putBoolean("dynamic", n.dynamicColor)
            .putString("approval", n.approvalMode.name)
            .putString("defProvider", n.defaultProviderId)
            .putString("defModel", n.defaultModelId)
            .putInt("maxSteps", n.maxSteps).putInt("compactAtTokens", n.compactAtTokens)
            .putBoolean("onboarded", n.onboarded)
            .putBoolean("keepAwake", n.keepAwake)
            .putString("instructions", n.customInstructions)
            .putString("reasoning", n.reasoning)
            .putString("defProfile", n.defaultProfileId)
            .putString("fallbackProfile", n.fallbackProfileId)
            .putBoolean("rotateKeys", n.rotateKeys)
            .putInt("maxAttempts", n.maxAttempts)
            .putStringSet("disabledSkills", n.disabledSkills)
            .putBoolean("githubToken", n.githubTokenSet)
            .putBoolean("autoContinue", n.autoContinue)
            .putBoolean("instaboxEnabled", n.instaboxEnabled)
            .putString("instaboxMachine", n.instaboxMachineId)
            .putString("instaboxBase", n.instaboxApiBase)
            .putString("instaboxConnections", n.instaboxConnections)
            .putString("instaboxDefaultId", n.instaboxDefaultId)
            .putString("searchEngine", n.searchEngine)
            .putString("userName", n.userName).putString("userPhoto", n.userPhotoPath)
            .putBoolean("customInstructionsOn", n.customInstructionsOn)
            .putBoolean("secretGuard", n.secretGuard)
            .putString("vpsHost", n.vpsHost).putInt("vpsPort", n.vpsPort)
            .putString("vpsUser", n.vpsUser).putBoolean("vpsKeyAuth", n.vpsKeyAuth)
            .putString("vpsHosts", n.vpsHosts).putString("vpsDefaultId", n.vpsDefaultId)
            .putString("effort", n.effort)
            .putBoolean("showThinking", n.showThinking)
            .putBoolean("voiceDone", n.voiceDone)
            .putString("webSearchProvider", n.webSearchProvider)
            .putBoolean("browserAiAccess", n.browserAiAccess)
            .putBoolean("browserWatchLive", n.browserWatchLive)
            .putBoolean("browserDesktopDefault", n.browserDesktopDefault)
            .putBoolean("browserAdBlock", n.browserAdBlock)
            .putBoolean("browserOneTab", n.browserOneTab)
            .putString("recentModels", n.recentModels)
            .putString("palette", n.palette.name)
            .putBoolean("browserAlways", n.browserAlways)
            .putString("pluginRepos", n.pluginRepos)
            .putBoolean("reaEnabled", n.reaEnabled)
            .putBoolean("reaJadx", n.reaJadx)
            .putBoolean("reaGhidra", n.reaGhidra)
            .putBoolean("reaExtras", n.reaExtras)
            .putBoolean("craftEnabled", n.craftEnabled)
            .putBoolean("labsEnabled", n.labsEnabled)
            .putString("imageGenProviderId", n.imageGenProviderId)
            .putString("imageGenModel", n.imageGenModel)
            .putBoolean("imageGenFreeOnly", n.imageGenFreeOnly)
            .putString("agentEngineMode", n.agentEngineMode)
            .putInt("openCodePort", n.openCodePort)
            .putBoolean("openCodeAutoStart", n.openCodeAutoStart)
            .apply()
        _state.value = n
    }
}

