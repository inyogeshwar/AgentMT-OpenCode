package com.inyogeshwar.agentmt.agent.tools

import com.inyogeshwar.agentmt.feature.browser.BrowserController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** The in-app browser the agent shares with the user. Set by AppContainer. */
object BrowserHub { @Volatile var controller: BrowserController? = null }

private fun ctl() = BrowserHub.controller ?: error("Browser is not available")

/** Reads the current page. Read-only, so it runs without approval in the default mode. */
class BrowserReadTool : Tool {
    override val name = "browser_read"
    override val kind = ToolKind.Read
    override val description = "Only for website/browser tasks the user asked for. Read the page open in the built-in browser: URL, title, visible text and numbered interactive elements " +
        "(links, buttons, inputs). Numbers change after every navigation, so read again before clicking."
    override val schema = schema(
        p("max_chars", "integer", "Max page text, default 12000"),
        p("tab_id", "string", "Optional tab ID from list_tabs"),
    )
    override fun target(args: JSONObject) = BrowserHub.controller?.url?.value.orEmpty()
    override fun summary(args: JSONObject) = "Read browser page"
    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult {
        val c = ctl()
        if (!c.isAiAccessAllowed()) return ToolResult("Browser AI access is disabled in Settings → Browser.", true)
        if (!c.created || c.url.value.isBlank()) return ToolResult("The browser has no page open. Use browser with action open first.")
        val tabId = args.optString("tab_id").takeIf { it.isNotBlank() }
        return ToolResult(c.snapshot(args.optInt("max_chars", 12_000).coerceIn(1_000, 40_000), tabId))
    }
}

/** Drives the browser: open, click, type, scroll, back, run_js. Uses the user's logged-in sessions. */
class BrowserTool : Tool {
    override val name = "browser"
    override val kind = ToolKind.Network
    override val description = "Use ONLY when the user asks you to open, use or automate a website (never for chat, coding or facts; use web_search/web_fetch for information). Control the multi-tab built-in browser (real Chrome WebViews sharing cookies and logins, JavaScript on). " +
        "Actions: open (url or search words), new_tab (optional url), list_tabs, switch_tab (tab_id), close_tab (tab_id), " +
        "click (index, force?), dismiss_overlay, type (index, text, submit), scroll (down|up), back, wait (ms), " +
        "list_logins (shows saved login IDs/domains without revealing passwords), autofill (credential_id?, username_index?, password_index?, submit? — blind-injects saved login and syncs React/controlled inputs), run_js (code — action of browser tool, supports await). " +
        "Optional tab_id targets a specific tab. Verify login via page/DOM or fetch session API (httpOnly cookies are hidden from document.cookie). If [GATE_DETECTED] appears (CAPTCHA or Google WebView block), stop retrying and ask the user to open Browser or Chrome Tab."
    override val schema: JSONObject = JSONObject("""{"type":"object","properties":{
        "action":{"type":"string","enum":["open","new_tab","list_tabs","switch_tab","close_tab","click","dismiss_overlay","type","scroll","back","wait","list_logins","autofill","run_js"]},
        "url":{"type":"string","description":"For open/new_tab: URL or search words"},
        "tab_id":{"type":"string","description":"Target tab ID from list_tabs (optional for most actions; required for switch_tab/close_tab)"},
        "index":{"type":"integer","description":"Element number from the last page read"},
        "force":{"type":"boolean","description":"For click: bypass covering overlay check and dispatch click directly"},
        "text":{"type":"string","description":"For type: text to enter"},
        "submit":{"type":"boolean","description":"For type/autofill: press Enter / submit the form after filling"},
        "direction":{"type":"string","enum":["down","up"]},
        "ms":{"type":"integer","description":"For wait: milliseconds to wait (200-10000)"},
        "credential_id":{"type":"string","description":"For autofill: optional saved login ID from list_logins; omit to auto-match current page domain"},
        "username_index":{"type":"integer","description":"For autofill: optional element index for username/email input"},
        "password_index":{"type":"integer","description":"For autofill: optional element index for password input"},
        "code":{"type":"string","description":"For run_js: async JavaScript function body (await supported), e.g. return document.title"}
        },"required":["action"]}""")
    override fun target(args: JSONObject) = when (args.optString("action")) {
        "open", "new_tab" -> args.optString("url")
        "run_js" -> "js:" + args.optString("code").take(60)
        "autofill" -> BrowserHub.controller?.url?.value.orEmpty()
        else -> BrowserHub.controller?.url?.value.orEmpty()
    }
    override fun summary(args: JSONObject) = when (args.optString("action")) {
        "open" -> "Opened ${args.optString("url").take(80)}"
        "new_tab" -> "New tab ${args.optString("url").take(60)}"
        "list_tabs" -> "Listed browser tabs"
        "switch_tab" -> "Switched to ${args.optString("tab_id")}"
        "close_tab" -> "Closed ${args.optString("tab_id")}"
        "click" -> "Clicked [${args.optInt("index")}]"
        "dismiss_overlay" -> "Dismissed overlay"
        "type" -> "Typed into [${args.optInt("index")}]"
        "scroll" -> "Scrolled ${args.optString("direction", "down")}"
        "back" -> "Went back"
        "wait" -> "Waited ${args.optInt("ms", 1500)}ms"
        "list_logins" -> "Checked saved logins"
        "autofill" -> "Autofilled saved login"
        "run_js" -> "Ran script on page"
        else -> "Browser"
    }
    override fun preview(args: JSONObject, ctx: ToolContext): String? = when (args.optString("action")) {
        "type" -> "Type into [${args.optInt("index")}]: " + args.optString("text").take(200) + if (args.optBoolean("submit")) "\n(then submit)" else ""
        "autofill" -> "Blind-autofill saved login" + args.optString("credential_id").takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        "run_js" -> args.optString("code").take(2000)
        "open", "new_tab" -> args.optString("url")
        else -> null
    }
    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult {
        val c = ctl()
        if (!c.isAiAccessAllowed()) return ToolResult("Browser AI access is disabled in Settings → Browser.", true)
        val tabId = args.optString("tab_id").takeIf { it.isNotBlank() }
        val out = when (args.optString("action")) {
            "open" -> args.optString("url").takeIf { it.isNotBlank() }?.let { c.open(it, tabId) } ?: return ToolResult("open needs url", true)
            "new_tab" -> c.openNewTab(args.optString("url").takeIf { it.isNotBlank() })
            "list_tabs" -> c.listTabsSummary()
            "switch_tab" -> {
                val id = tabId ?: return ToolResult("switch_tab needs tab_id", true)
                val ok = withContext(Dispatchers.Main) { c.switchTab(id) }
                if (!ok) return ToolResult("No tab with id '$id'. Call list_tabs.", true)
                c.snapshot()
            }
            "close_tab" -> {
                val id = tabId ?: return ToolResult("close_tab needs tab_id", true)
                val ok = withContext(Dispatchers.Main) { c.closeTab(id) }
                if (!ok) return ToolResult("No tab with id '$id'.", true)
                c.listTabsSummary()
            }
            "click" -> if (args.has("index")) c.click(args.getInt("index"), tabId, args.optBoolean("force", false)) else return ToolResult("click needs index", true)
            "dismiss_overlay" -> c.dismissOverlay(tabId)
            "type" -> if (args.has("index")) c.type(args.getInt("index"), args.optString("text"), args.optBoolean("submit"), tabId) else return ToolResult("type needs index", true)
            "scroll" -> c.scroll(args.optString("direction", "down") != "up", tabId)
            "back" -> c.back(tabId)
            "wait" -> c.waitMs(args.optLong("ms", 1500L), tabId)
            "list_logins" -> {
                val list = c.credentials?.logins?.value.orEmpty()
                if (list.isEmpty()) "No saved logins configured. The user can add them in Settings -> Browser -> Saved logins."
                else "Saved logins (passwords are hidden and injected blindly via autofill):\n" +
                    list.joinToString("\n") { "- id=${it.id} | domain=${it.domain} | label=${it.label} | user=${it.usernameMask}" }
            }
            "autofill" -> c.autofill(
                credentialId = args.optString("credential_id").takeIf { it.isNotBlank() },
                usernameIndex = if (args.has("username_index")) args.getInt("username_index") else null,
                passwordIndex = if (args.has("password_index")) args.getInt("password_index") else null,
                submit = args.optBoolean("submit", false),
                tabId = tabId,
            )
            "run_js" -> c.runJs(args.optString("code"), tabId)
            else -> return ToolResult("Unknown action.", true)
        }
        return ToolResult(out)
    }
}
