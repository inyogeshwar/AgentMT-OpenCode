package com.inyogeshwar.agentmt.data.prefs

import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode { System, Light, Dark }

enum class AppPalette(val label: String, val accentHex: Long) {
    /** v0.13 default: indigo-violet on cool neutrals. */
    Nova("Nova", 0xFF7C6CFF),
    /** Warm Claude-inspired ivory/stone light & charcoal dark with terracotta accent. */
    Warm("Warm", 0xFFD97757),
    /** Legacy warm palette, kept so old settings parse; not offered in the picker and mapped to Nova. */
    Ember("Ember", 0xFFE8875F),
    AgentCyan("Cyan", 0xFF38BDF8),
    Midnight("Midnight", 0xFFA78BFA),
    Matrix("Emerald", 0xFF34D399),
    Ocean("Ocean", 0xFF60A5FA),
    Rose("Rose", 0xFFF472B6),
}

fun parsePalette(raw: String?, fallback: AppPalette = AppPalette.Nova): AppPalette =
    if (raw.isNullOrBlank()) fallback else runCatching { AppPalette.valueOf(raw) }.getOrDefault(fallback)
        .let { if (it == AppPalette.Ember) AppPalette.Nova else it }

/** Palettes offered in Appearance. */
val PICKABLE_PALETTES: List<AppPalette> get() = AppPalette.entries.filter { it != AppPalette.Ember }

/** Default for tools that change things when no rule matches. */
enum class ApprovalMode(val label: String, val desc: String) {
    AskWrites("Ask before changes", "Reads run freely. Writes, edits and commands ask first."),
    AskAll("Ask for everything", "Every tool call asks first."),
    AutoEdits("Auto-approve edits", "File edits run freely. Commands and network still ask."),
    AutoAll("Auto-approve everything", "Every tool runs without asking. Deny rules still apply."),
}

/** Live settings. Android: SharedPreferences ([SettingsStore] in :app). Desktop: a JSON file. */
interface SettingsSource {
    val state: StateFlow<AppSettings>
    fun update(f: (AppSettings) -> AppSettings)
}

data class AppSettings(
    val theme: ThemeMode = ThemeMode.Light,
    val dynamicColor: Boolean = false,
    val approvalMode: ApprovalMode = ApprovalMode.AskWrites,
    val defaultProviderId: String? = null,
    val defaultModelId: String? = null,
    val maxSteps: Int = 200,
    val onboarded: Boolean = false,
    val keepAwake: Boolean = true,
    val customInstructions: String = "",
    val reasoning: String = "medium",
    /** Profile used for new chats instead of a single model. */
    val defaultProfileId: String? = null,
    /** Profile appended after a pinned model when it fails. */
    val fallbackProfileId: String? = null,
    /** On a rate limit, try the provider's other keys before moving on. */
    val rotateKeys: Boolean = true,
    /** Upstream calls per step, including the first. */
    val maxAttempts: Int = 4,
    val disabledSkills: Set<String> = emptySet(),
    val githubTokenSet: Boolean = false,
    /** Automatically continue for up to 3 extra turns when the step limit is hit. */
    val autoContinue: Boolean = true,
    /** Optional remote machine for heavy jobs (APK builds, video renders). Off by default. */
    val instaboxEnabled: Boolean = false,
    val instaboxMachineId: String = "",
    val instaboxApiBase: String = "https://api.instabox.sh/v1",
    /** JSON array of {id,name,machine,base}; keys live in the vault as instabox:<id>. */
    val instaboxConnections: String = "[]",
    val instaboxDefaultId: String = "",
    val searchEngine: String = "Google",
    val userName: String = "",
    val userPhotoPath: String = "",
    val customInstructionsOn: Boolean = true,
    /** Move keys pasted into chat to the vault and send a placeholder instead (v0.14). */
    val secretGuard: Boolean = true,
    val vpsHost: String = "",
    val vpsPort: Int = 22,
    val vpsUser: String = "root",
    val vpsKeyAuth: Boolean = true,
    /** JSON array of saved VPS hosts: [{id,name,group,host,port,user,keyAuth}]. Secrets stored in vault as vps:<id>. */
    val vpsHosts: String = "[]",
    val vpsDefaultId: String = "",
    /** Reasoning effort for models that support it: off, auto (don't send), low, medium, high. */
    val effort: String = "auto",
    /** Show the model's thinking/reasoning block in chat. */
    val showThinking: Boolean = true,
    /** Speak "Your task is completed" when a run finishes. */
    val voiceDone: Boolean = false,
    /** Web search provider: Auto (free built-in + configured key), Tavily, Exa, Firecrawl, Parallel or TinyFish. Key stored in vault as search:<provider>. */
    val webSearchProvider: String = "Auto",
    /** Summarize older steps when the conversation since the last summary passes about this many tokens. */
    val compactAtTokens: Int = 40_000,
    /** Allow the AI agent to control the built-in browser and trigger blind autofill. */
    val browserAiAccess: Boolean = true,
    /** Show a live mini browser preview in chat while the AI is driving the browser. */
    val browserWatchLive: Boolean = true,
    /** Open browser tabs in desktop/laptop mode by default. */
    val browserDesktopDefault: Boolean = false,
    /** Built-in Ad & Tracker blocker + MV3 declarativeNetRequest extension rules. */
    val browserAdBlock: Boolean = true,
    /** Open target=_blank / external links in new browser tabs (Chrome/Brave style); keep OAuth logins in popup overlay. */
    val browserOneTab: Boolean = false,
    /** JSON array of recently used "providerId\tmodelId" pairs shown in the model sheet. */
    val recentModels: String = "[]",
    /** Accent color palette for the app UI. */
    val palette: AppPalette = AppPalette.Warm,
    /** Browser tools are offered to the agent on every message (otherwise only when a message asks for web/browser work). */
    val browserAlways: Boolean = false,
    /** JSON array of saved GitHub plugin repositories. */
    val pluginRepos: String = "[]",
    /** Optional REA reverse-engineering CLI in Ubuntu Linux, and the engines its setup installs. */
    val reaEnabled: Boolean = false,
    val reaJadx: Boolean = true,
    val reaGhidra: Boolean = true,
    val reaExtras: Boolean = false,
    /** Optional Craft Anything CLI in Ubuntu Linux. */
    val craftEnabled: Boolean = false,
    /** Shows experimental Labs features (Instabox machines, REA/Craft, browser extensions) in Connections. */
    val labsEnabled: Boolean = false,
    /** Image generation provider ("gemini" or a connected provider ID). */
    val imageGenProviderId: String = "gemini",
    /** Image generation model ID (e.g. gemini-nano-banana-2.1, gemini-3-pro-image, gpt-image-1). */
    val imageGenModel: String = "gemini-nano-banana-2.1",
    /** When true, show only free image models in the picker chips. */
    val imageGenFreeOnly: Boolean = false,
    /** Agent engine: "on_device" (built-in Kotlin engine) or "opencode" (OpenCode CLI / opencode serve). */
    val agentEngineMode: String = "on_device",
    /** Port for local `opencode serve` HTTP/SSE server. */
    val openCodePort: Int = 4096,
    /** Auto-start `opencode serve` in the background when OpenCode engine mode is active. */
    val openCodeAutoStart: Boolean = true,
)

/** Settings as JSON for workspace export (no secrets live here). */
fun AppSettings.toJson(): org.json.JSONObject = org.json.JSONObject()
    .put("theme", theme.name).put("dynamicColor", dynamicColor).put("approvalMode", approvalMode.name)
    .put("defaultProviderId", defaultProviderId).put("defaultModelId", defaultModelId).put("maxSteps", maxSteps).put("compactAtTokens", compactAtTokens)
    .put("keepAwake", keepAwake).put("customInstructions", customInstructions)
    .put("defaultProfileId", defaultProfileId).put("fallbackProfileId", fallbackProfileId)
    .put("rotateKeys", rotateKeys).put("maxAttempts", maxAttempts)
    .put("disabledSkills", org.json.JSONArray(disabledSkills.toList()))
    .put("autoContinue", autoContinue).put("instaboxEnabled", instaboxEnabled)
    .put("instaboxMachineId", instaboxMachineId).put("instaboxApiBase", instaboxApiBase)
    .put("instaboxConnections", instaboxConnections).put("instaboxDefaultId", instaboxDefaultId)
    .put("searchEngine", searchEngine).put("userName", userName).put("userPhotoPath", userPhotoPath)
    .put("customInstructionsOn", customInstructionsOn)
    .put("secretGuard", secretGuard)
    .put("vpsHost", vpsHost).put("vpsPort", vpsPort).put("vpsUser", vpsUser).put("vpsKeyAuth", vpsKeyAuth)
    .put("vpsHosts", vpsHosts).put("vpsDefaultId", vpsDefaultId)
    .put("effort", effort).put("showThinking", showThinking).put("voiceDone", voiceDone).put("webSearchProvider", webSearchProvider)
    .put("browserAiAccess", browserAiAccess).put("browserWatchLive", browserWatchLive)
    .put("browserDesktopDefault", browserDesktopDefault)
    .put("browserAdBlock", browserAdBlock)
    .put("browserOneTab", browserOneTab)
    .put("recentModels", recentModels)
    .put("palette", palette.name)
    .put("browserAlways", browserAlways)
    .put("pluginRepos", pluginRepos)
    .put("reaEnabled", reaEnabled).put("reaJadx", reaJadx).put("reaGhidra", reaGhidra).put("reaExtras", reaExtras)
    .put("craftEnabled", craftEnabled)
    .put("labsEnabled", labsEnabled)
    .put("imageGenProviderId", imageGenProviderId)
    .put("imageGenModel", imageGenModel)
    .put("imageGenFreeOnly", imageGenFreeOnly)
    .put("agentEngineMode", agentEngineMode)
    .put("openCodePort", openCodePort)
    .put("openCodeAutoStart", openCodeAutoStart)

fun AppSettings.mergeJson(o: org.json.JSONObject): AppSettings = copy(
    theme = runCatching { ThemeMode.valueOf(o.getString("theme")) }.getOrDefault(theme),
    dynamicColor = o.optBoolean("dynamicColor", dynamicColor),
    approvalMode = runCatching { ApprovalMode.valueOf(o.getString("approvalMode")) }.getOrDefault(approvalMode),
    defaultProviderId = o.optString("defaultProviderId").ifBlank { null } ?: defaultProviderId,
    defaultModelId = o.optString("defaultModelId").ifBlank { null } ?: defaultModelId,
    maxSteps = o.optInt("maxSteps", maxSteps),
    compactAtTokens = o.optInt("compactAtTokens", compactAtTokens),
    keepAwake = o.optBoolean("keepAwake", keepAwake),
    customInstructions = o.optString("customInstructions", customInstructions),
    defaultProfileId = o.optString("defaultProfileId").ifBlank { null } ?: defaultProfileId,
    fallbackProfileId = o.optString("fallbackProfileId").ifBlank { null } ?: fallbackProfileId,
    rotateKeys = o.optBoolean("rotateKeys", rotateKeys),
    maxAttempts = o.optInt("maxAttempts", maxAttempts),
    disabledSkills = o.optJSONArray("disabledSkills")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: disabledSkills,
    autoContinue = o.optBoolean("autoContinue", autoContinue),
    instaboxEnabled = o.optBoolean("instaboxEnabled", instaboxEnabled),
    instaboxMachineId = o.optString("instaboxMachineId", instaboxMachineId),
    instaboxApiBase = o.optString("instaboxApiBase", instaboxApiBase),
    instaboxConnections = o.optString("instaboxConnections", instaboxConnections),
    instaboxDefaultId = o.optString("instaboxDefaultId", instaboxDefaultId),
    searchEngine = o.optString("searchEngine", searchEngine),
    userName = o.optString("userName", userName),
    userPhotoPath = o.optString("userPhotoPath", userPhotoPath),
    customInstructionsOn = o.optBoolean("customInstructionsOn", customInstructionsOn),
    secretGuard = o.optBoolean("secretGuard", secretGuard),
    vpsHost = o.optString("vpsHost", vpsHost),
    vpsPort = o.optInt("vpsPort", vpsPort),
    vpsUser = o.optString("vpsUser", vpsUser),
    vpsKeyAuth = o.optBoolean("vpsKeyAuth", vpsKeyAuth),
    vpsHosts = o.optString("vpsHosts", vpsHosts),
    vpsDefaultId = o.optString("vpsDefaultId", vpsDefaultId),
    effort = o.optString("effort", effort).ifBlank { effort },
    showThinking = o.optBoolean("showThinking", showThinking),
    voiceDone = o.optBoolean("voiceDone", voiceDone),
    webSearchProvider = o.optString("webSearchProvider", webSearchProvider).ifBlank { webSearchProvider },
    browserAiAccess = o.optBoolean("browserAiAccess", browserAiAccess),
    browserWatchLive = o.optBoolean("browserWatchLive", browserWatchLive),
    browserDesktopDefault = o.optBoolean("browserDesktopDefault", browserDesktopDefault),
    browserAdBlock = o.optBoolean("browserAdBlock", browserAdBlock),
    browserOneTab = o.optBoolean("browserOneTab", browserOneTab),
    recentModels = o.optString("recentModels", recentModels),
    palette = parsePalette(o.optString("palette", palette.name), palette),
    browserAlways = o.optBoolean("browserAlways", browserAlways),
    pluginRepos = o.optString("pluginRepos", pluginRepos),
    reaEnabled = o.optBoolean("reaEnabled", reaEnabled),
    reaJadx = o.optBoolean("reaJadx", reaJadx),
    reaGhidra = o.optBoolean("reaGhidra", reaGhidra),
    reaExtras = o.optBoolean("reaExtras", reaExtras),
    craftEnabled = o.optBoolean("craftEnabled", craftEnabled),
    labsEnabled = o.optBoolean("labsEnabled", labsEnabled),
    imageGenProviderId = o.optString("imageGenProviderId", imageGenProviderId).ifBlank { "gemini" },
    imageGenModel = o.optString("imageGenModel", imageGenModel).ifBlank { "gemini-nano-banana-2.1" },
    imageGenFreeOnly = o.optBoolean("imageGenFreeOnly", imageGenFreeOnly),
    agentEngineMode = o.optString("agentEngineMode", agentEngineMode).ifBlank { "on_device" },
    openCodePort = o.optInt("openCodePort", openCodePort).coerceIn(1024, 65535),
    openCodeAutoStart = o.optBoolean("openCodeAutoStart", openCodeAutoStart),
    onboarded = true,
)
