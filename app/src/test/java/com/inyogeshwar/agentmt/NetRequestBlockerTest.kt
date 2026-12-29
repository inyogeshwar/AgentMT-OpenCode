package com.inyogeshwar.agentmt

import com.inyogeshwar.agentmt.feature.browser.BrowserExtension
import com.inyogeshwar.agentmt.feature.browser.BrowserController
import com.inyogeshwar.agentmt.feature.browser.ChromeExtInstaller
import com.inyogeshwar.agentmt.feature.browser.CookieImporter
import com.inyogeshwar.agentmt.feature.browser.ExtensionStore
import com.inyogeshwar.agentmt.feature.browser.NetRequestBlocker
import com.inyogeshwar.agentmt.feature.browser.UserScriptStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
@Config(sdk = [34])
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class NetRequestBlockerTest {

    @Test fun builtInBlockerBlocksThirdPartyAdHostsAndAllowsMainFrame() {
        val blocker = NetRequestBlocker()
        assertTrue(
            blocker.shouldBlock(
                requestUrl = "https://googleads.g.doubleclick.net/pagead/ads",
                pageUrl = "https://example.com/news",
                resourceType = "script",
                isMainFrame = false,
                builtInEnabled = true,
            ),
        )
        assertFalse(
            blocker.shouldBlock(
                requestUrl = "https://googleads.g.doubleclick.net/pagead/ads",
                pageUrl = "https://example.com/news",
                resourceType = "script",
                isMainFrame = false,
                builtInEnabled = false,
            ),
        )
        assertFalse(
            blocker.shouldBlock(
                requestUrl = "https://googleads.g.doubleclick.net/",
                pageUrl = "https://example.com/",
                resourceType = "main_frame",
                isMainFrame = true,
                builtInEnabled = true,
            ),
        )
        assertFalse(
            blocker.shouldBlock(
                requestUrl = "https://cdn.example.com/app.js",
                pageUrl = "https://example.com/home",
                resourceType = "script",
                isMainFrame = false,
                builtInEnabled = true,
            ),
        )
    }

    @Test fun loadsMv3DeclarativeNetRequestRulesWithAllowOverrideAndResourceTypes() {
        val tmpDir = kotlin.io.path.createTempDirectory("dnr-test").toFile()
        try {
            File(tmpDir, "manifest.json").writeText(
                """
                {
                  "manifest_version": 3,
                  "name": "uBlock Test",
                  "version": "1.0.0",
                  "permissions": ["declarativeNetRequest"],
                  "declarative_net_request": {
                    "rule_resources": [
                      { "id": "default", "enabled": true, "path": "rules/default.json" }
                    ]
                  }
                }
                """.trimIndent(),
            )
            File(tmpDir, "rules").mkdirs()
            File(tmpDir, "rules/default.json").writeText(
                """
                [
                  {
                    "id": 1,
                    "priority": 1,
                    "action": { "type": "block" },
                    "condition": {
                      "urlFilter": "||badtracker.example^",
                      "resourceTypes": ["script", "xmlhttprequest"],
                      "excludedInitiatorDomains": ["trusted.org"]
                    }
                  },
                  {
                    "id": 2,
                    "priority": 2,
                    "action": { "type": "allow" },
                    "condition": {
                      "urlFilter": "||good.badtracker.example^"
                    }
                  }
                ]
                """.trimIndent(),
            )
            val blocker = NetRequestBlocker()
            val ext = BrowserExtension(
                id = "ublock-test",
                name = "uBlock Test",
                version = "1.0.0",
                description = "",
                dir = tmpDir.absolutePath,
                enabled = true,
                dnrRulesCount = 2,
            )
            blocker.reloadFromExtensions(listOf(ext))
            assertEquals(2, blocker.loadedExtensionRuleCount)

            assertTrue(
                blocker.shouldBlock(
                    requestUrl = "https://sub.badtracker.example/beacon.js",
                    pageUrl = "https://news.site/article",
                    resourceType = "script",
                    isMainFrame = false,
                    builtInEnabled = false,
                ),
            )
            assertFalse(
                blocker.shouldBlock(
                    requestUrl = "https://sub.badtracker.example/logo.png",
                    pageUrl = "https://news.site/article",
                    resourceType = "image",
                    isMainFrame = false,
                    builtInEnabled = false,
                ),
            )
            assertFalse(
                blocker.shouldBlock(
                    requestUrl = "https://sub.badtracker.example/beacon.js",
                    pageUrl = "https://trusted.org/app",
                    resourceType = "script",
                    isMainFrame = false,
                    builtInEnabled = false,
                ),
            )
            assertFalse(
                blocker.shouldBlock(
                    requestUrl = "https://good.badtracker.example/ok.js",
                    pageUrl = "https://news.site/article",
                    resourceType = "script",
                    isMainFrame = false,
                    builtInEnabled = false,
                ),
            )
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test fun unpacksDnrAndPopupChromeExtensionFromZip() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val extStore = ExtensionStore(ctx)
        val userScripts = UserScriptStore(ctx)
        val prev = ChromeExtInstaller.extensionStore
        ChromeExtInstaller.extensionStore = extStore
        try {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("manifest.json"))
                z.write(
                    JSONObject()
                        .put("manifest_version", 3)
                        .put("name", "MiniBlocker")
                        .put("version", "0.1.0")
                        .put("action", JSONObject().put("default_popup", "popup.html"))
                        .put(
                            "declarative_net_request",
                            JSONObject().put(
                                "rule_resources",
                                org.json.JSONArray().put(
                                    JSONObject().put("id", "main").put("enabled", true).put("path", "rules.json"),
                                ),
                            ),
                        )
                        .toString()
                        .toByteArray(),
                )
                z.closeEntry()
                z.putNextEntry(ZipEntry("popup.html"))
                z.write("<html><body><h3>MiniBlocker</h3></body></html>".toByteArray())
                z.closeEntry()
                z.putNextEntry(ZipEntry("rules.json"))
                z.write("""[{"id":1,"action":{"type":"block"},"condition":{"urlFilter":"||ads.invalid^"}}]""".toByteArray())
                z.closeEntry()
            }
            val report = ChromeExtInstaller.installFromBytes(out.toByteArray(), "test-miniblocker.zip", userScripts)
            assertEquals("MiniBlocker", report.extensionName)
            val ext = report.extension
            assertNotNull(ext)
            assertTrue(ext!!.enabled)
            assertEquals("popup.html", ext.defaultPopup)
            assertEquals(1, ext.dnrRulesCount)
            assertTrue(File(ext.dir, "popup.html").isFile)
            assertTrue(File(ext.dir, "rules.json").isFile)
        } finally {
            ChromeExtInstaller.extensionStore = prev
        }
    }

    @Test fun resolvesI18nExtensionNamesAndSkipsPluginDoubleRegister() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val extStore = ExtensionStore(ctx)
        val userScripts = UserScriptStore(ctx)
        val prev = ChromeExtInstaller.extensionStore
        ChromeExtInstaller.extensionStore = extStore
        try {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("manifest.json"))
                z.write(
                    JSONObject()
                        .put("manifest_version", 3)
                        .put("name", "__MSG_extensionName__")
                        .put("version", "2.1")
                        .put("action", JSONObject().put("default_popup", "popup.html"))
                        .put(
                            "content_scripts",
                            org.json.JSONArray().put(
                                JSONObject()
                                    .put("matches", org.json.JSONArray().put("<all_urls>"))
                                    .put("js", org.json.JSONArray().put("content.js")),
                            ),
                        )
                        .toString()
                        .toByteArray(),
                )
                z.closeEntry()
                z.putNextEntry(ZipEntry("_locales/en/messages.json"))
                z.write("""{"extensionName":{"message":"Ad Block Ghost"}}""".toByteArray())
                z.closeEntry()
                z.putNextEntry(ZipEntry("popup.html"))
                z.write("<html><body>ok</body></html>".toByteArray())
                z.closeEntry()
                z.putNextEntry(ZipEntry("content.js"))
                z.write("console.log('hi');".toByteArray())
                z.closeEntry()
            }
            val zipBytes = out.toByteArray()
            val cwsReport = ChromeExtInstaller.installFromBytes(zipBytes, "cws:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", userScripts)
            assertEquals("Ad Block Ghost", cwsReport.extension?.name)

            val beforeCount = extStore.extensions.value.size
            val pluginReport = ChromeExtInstaller.installFromBytes(zipBytes, "plugin:demo-plugin:manifest.json", userScripts)
            assertEquals(null, pluginReport.extension)
            assertEquals(beforeCount, extStore.extensions.value.size)
        } finally {
            ChromeExtInstaller.extensionStore = prev
        }
    }

    @Test fun parsesNetscapeJsonAndHeaderCookiesCorrectly() {
        val netscape = """
            # Netscape HTTP Cookie File
            #HttpOnly_.google.com	TRUE	/	TRUE	1893456000	SID	abc123
            accounts.google.com	FALSE	/	TRUE	1893456000	__Host-1PSID	token99
        """.trimIndent()
        val parsedNetscape = CookieImporter.parseCookies(netscape)
        assertEquals(2, parsedNetscape.size)
        assertTrue(parsedNetscape[0].setCookieHeader.contains("HttpOnly"))
        assertTrue(parsedNetscape[0].setCookieHeader.contains("Domain=google.com"))
        assertTrue(parsedNetscape[0].setCookieHeader.contains("Expires="))
        assertTrue(parsedNetscape[0].setCookieHeader.contains("GMT"))
        assertFalse(parsedNetscape[1].setCookieHeader.contains("Domain="))
        assertTrue(parsedNetscape[1].setCookieHeader.contains("; Secure"))

        val json = """
            [
              {"name":"LSID","value":"v1","domain":".google.com","path":"/","secure":false,"httpOnly":true,"sameSite":"no_restriction","expirationDate":1893456000},
              {"name":"__Host-GAPS","value":"v2","domain":"accounts.google.com","path":"/o","secure":true,"hostOnly":true}
            ]
        """.trimIndent()
        val parsedJson = CookieImporter.parseCookies(json)
        assertEquals(2, parsedJson.size)
        assertTrue(parsedJson[0].setCookieHeader.contains("SameSite=None"))
        assertTrue(parsedJson[0].setCookieHeader.contains("; Secure"))
        assertTrue(parsedJson[0].setCookieHeader.contains("; HttpOnly"))
        assertTrue(parsedJson[1].setCookieHeader.contains("Path=/"))
        assertFalse(parsedJson[1].setCookieHeader.contains("Domain="))

        val parsedHeader = CookieImporter.parseCookies("Cookie: a=1; __Host-x=2", "https://accounts.google.com/v3/signin")
        assertEquals(2, parsedHeader.size)
        assertEquals("https://accounts.google.com", parsedHeader[0].targetUrl)
    }

    @Test fun detectsGoogleSignInHostsAcrossRegions() {
        assertTrue(BrowserController.isGoogleSignIn("https://accounts.google.com/v3/signin/identifier"))
        assertTrue(BrowserController.isGoogleSignIn("https://accounts.google.co.in/ServiceLogin"))
        assertTrue(BrowserController.isGoogleSignIn("https://accounts.youtube.com/accounts/SetSID"))
        assertTrue(BrowserController.isGoogleSignIn("https://myaccount.google.com/"))
        assertFalse(BrowserController.isGoogleSignIn("https://www.google.com/search?q=test"))
        assertFalse(BrowserController.isGoogleSignIn("https://github.com/login"))

        assertTrue(BrowserController.isGoogleAuthSupportUrl("https://ogs.google.com/u/0/widget/app"))
        assertTrue(BrowserController.isGoogleAuthSupportUrl("https://consent.google.com/m"))
        assertFalse(BrowserController.isGoogleAuthSupportUrl("https://example.com"))

        assertEquals(
            "https://apkcube.com/app",
            BrowserController.unwrapRedirectUrl("https://www.google.com/url?q=https%3A%2F%2Fapkcube.com%2Fapp%3Futm_source%3Dgoogle&sa=U&ved=2ahU"),
        )
        assertEquals(
            "https://github.com/openai/codex",
            BrowserController.unwrapRedirectUrl("https://www.google.com/goto?url=https%3A%2F%2Fgithub.com%2Fopenai%2Fcodex"),
        )
        assertEquals(
            "https://www.qwant.com/?q=agentmt%20app",
            BrowserController.normalizeUrl("agentmt app", "Qwant"),
        )
    }
}
