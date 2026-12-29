package com.inyogeshwar.agentmt

import android.content.Context
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inyogeshwar.agentmt.data.db.AppDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Launches the real app on the JVM (Robolectric) to catch start-up and navigation crashes without a phone. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class AppLaunchTest {

    @get:Rule val compose = createEmptyComposeRule()
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private fun onboarded() = (ctx as AgentMTApplication).container.settings.update { it.copy(onboarded = true) }
    private fun tap(text: String) {
        if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()) {
            val scrollables = compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).fetchSemanticsNodes()
            for (i in scrollables.indices) {
                runCatching { compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[i].performScrollToNode(hasText(text)) }
                if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) break
            }
        }
        if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()) dump("missing-$text")
        val n = compose.onAllNodesWithText(text)[0]
        runCatching { n.performScrollTo() }
        n.performClick(); compose.waitForIdle()
    }
    private fun dump(tag: String) = println("TREE[$tag]\n" + compose.onRoot().printToString(maxDepth = 30))

    @Test fun freshInstallOnboardingFlow() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            compose.onNodeWithText("Get started").performClick()
            compose.waitForIdle()
            // Model step is skippable; the step change animates, so tap until the last step shows.
            repeat(4) {
                if (compose.onAllNodesWithText("Start building", substring = true).fetchSemanticsNodes().isEmpty()) {
                    compose.mainClock.advanceTimeBy(1000)
                    compose.onAllNodesWithText("Skip").fetchSemanticsNodes().takeIf { it.isNotEmpty() }?.let { compose.onAllNodesWithText("Skip")[0].performClick() }
                    compose.waitForIdle()
                }
            }
            if (compose.onAllNodesWithText("Start building", substring = true).fetchSemanticsNodes().isEmpty()) dump("before-start")
            val n = compose.onAllNodesWithText("Start building", substring = true)[0]
            runCatching { n.performScrollTo() }; n.performClick(); compose.waitForIdle()
            compose.mainClock.advanceTimeBy(1000); compose.waitForIdle()
            compose.onNodeWithText("Ask or instruct agent · / cmd · @ file").assertExists()
        }
    }

    @Test fun everyMainScreenOpens() {
        onboarded()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            // v0.13: the drawer has Tasks / Terminal / Browser / Runs tiles and one Settings entry (the footer).
            fun openDrawerAnd(label: String) {
                compose.onNodeWithContentDescription("Menu").performClick()
                compose.mainClock.advanceTimeBy(600); compose.waitForIdle()
                if (compose.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty() &&
                    label in setOf("Tasks", "Runs", "Dev", "Browser")) {
                    compose.onAllNodesWithText("More")[0].performClick()
                    compose.mainClock.advanceTimeBy(300); compose.waitForIdle()
                }
                if (compose.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty()) dump("drawer-missing-$label")
                compose.onAllNodesWithText(label)[0].performClick()
                compose.mainClock.advanceTimeBy(400); compose.waitForIdle()
            }
            openDrawerAnd("Tasks"); compose.onNodeWithText("New task", useUnmergedTree = true).performClick(); compose.waitForIdle()
            compose.onNodeWithText("Build a website").performClick(); compose.waitForIdle()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            openDrawerAnd("Runs"); it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            openDrawerAnd("Dev"); compose.onNodeWithContentDescription("Detect again").assertExists()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            openDrawerAnd("Settings")
            // Clean categorized Settings: every category opens its own single-purpose screen (zero duplicates).
            listOf("Account", "Models", "Agent", "Computers and code", "Web and integrations", "App", "Help").forEach {
                if (compose.onAllNodesWithText(it).fetchSemanticsNodes().isEmpty())
                    runCatching { compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0].performScrollToNode(hasText(it)) }
                compose.onAllNodesWithText(it)[0].assertExists()
            }
            tap("Profile")
            compose.onNodeWithText("Custom instructions").assertExists()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("Permissions and rules")
            compose.onNodeWithText("Approval mode").assertExists()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("GitHub")
            compose.onNodeWithText("Connection status").assertExists()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("Service keys")
            compose.onNodeWithText("Jina Reader").assertExists()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("Appearance")
            compose.onNodeWithText("Warm").assertExists()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("OpenCode CLI agent")
            compose.onNodeWithText("opencode serve").assertExists()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("PC connector")
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("VPS servers")
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("Tools and extensions")
            listOf("MCP", "Skills", "Plugins", "Built-in").forEach { t -> compose.onNodeWithText(t).performClick(); compose.waitForIdle() }
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("Routing and fallback")
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("Providers and API keys")
            compose.onAllNodesWithText("OpenRouter")[0].performClick(); compose.waitForIdle()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("Backup and restore")
            compose.onNodeWithText("Export workspace").assertExists()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            tap("Troubleshoot and logs")
            compose.onNodeWithContentDescription("Export logs").assertExists()
            compose.onNodeWithText("Installed").performClick(); compose.waitForIdle()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            compose.onNodeWithText("New session", useUnmergedTree = true).performClick(); compose.waitForIdle()
            compose.onNodeWithText("Start").performClick(); compose.waitForIdle()
            compose.onAllNodesWithText("Choose model")[0].performClick(); compose.waitForIdle()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            compose.onNodeWithContentDescription("More").assertExists()
        }
    }

    @Test fun linuxBrowserAndExtensionsOpen() {
        onboarded()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Menu").performClick(); compose.waitForIdle()
            compose.onAllNodesWithText("Settings")[0].performClick(); compose.waitForIdle()
            tap("Linux and terminal")
            compose.onNodeWithText("Inbuilt Linux").assertExists()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            it.onActivity { a -> a.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            compose.onNodeWithContentDescription("Menu").performClick(); compose.waitForIdle()
            compose.onAllNodesWithText("More")[0].performClick(); compose.waitForIdle()
            compose.onAllNodesWithText("Browser")[0].performClick(); compose.waitForIdle()
            compose.onNodeWithContentDescription("More").performClick(); compose.waitForIdle()
            compose.onAllNodesWithText("Extensions (0)")[0].performClick(); compose.waitForIdle()
            compose.onNodeWithText("Add extension", useUnmergedTree = true).performClick(); compose.waitForIdle()
            compose.onNodeWithText("Paste code").assertExists()
        }
    }

    /** Regression for v0.5.0: a stop right after a start must still call startForeground (ForegroundServiceDidNotStartInTime). */
    @Test fun serviceStopRightAfterStartGoesForegroundFirst() {
        val stop = android.content.Intent(ctx, com.inyogeshwar.agentmt.agent.AgentService::class.java).setAction("stop")
        val ctl = org.robolectric.Robolectric.buildService(com.inyogeshwar.agentmt.agent.AgentService::class.java, stop).create()
        val svc = ctl.get()
        org.junit.Assert.assertTrue(org.robolectric.Shadows.shadowOf(svc).isLastForegroundNotificationAttached || org.robolectric.Shadows.shadowOf(svc).lastForegroundNotification != null)
        ctl.startCommand(0, 1)
        org.junit.Assert.assertTrue(org.robolectric.Shadows.shadowOf(svc).isStoppedBySelf)
    }

    /** Regression for the v0.4.0 crash: TerminalView NPE when the typeface was set before the text size. */
    @Test fun terminalViewCreates() {
        val v = com.inyogeshwar.agentmt.feature.terminal.newTerminalView(ctx, 36)
        v.setTextSize(48)
    }

    /** Builds a v0.2.0 (schema 1) database, then lets v0.3 open it: Room validates the migrated schema. */
    @Test fun upgradeFromV1Database() {
        val schema = JSONObject(File("schemas/com.inyogeshwar.agentmt.data.db.AppDatabase/1.json").readText()).getJSONObject("database")
        val f = ctx.getDatabasePath("upgrade-test.db"); f.parentFile!!.mkdirs(); f.delete()
        val conn = androidx.sqlite.driver.bundled.BundledSQLiteDriver().open(f.path)
        fun exec(sql: String) = conn.prepare(sql).use { it.step() }
        run {
            val ents = schema.getJSONArray("entities")
            for (i in 0 until ents.length()) {
                val e = ents.getJSONObject(i); val t = e.getString("tableName")
                exec(e.getString("createSql").replace("\${TABLE_NAME}", t))
                e.optJSONArray("indices")?.let { ix -> for (k in 0 until ix.length()) exec(ix.getJSONObject(k).getString("createSql").replace("\${TABLE_NAME}", t)) }
            }
            val setup = schema.getJSONArray("setupQueries"); for (i in 0 until setup.length()) exec(setup.getString(i))
            exec("INSERT INTO projects (id, name, path, createdAt, lastOpenedAt) VALUES ('p1','Playground','/tmp/x',1,1)")
            exec("INSERT INTO sessions (id, projectId, title, providerId, modelId, createdAt, updatedAt, pinned) VALUES ('s1','p1','Old chat',NULL,NULL,1,1,0)")
            exec("INSERT INTO messages (sessionId, role, text, createdAt) VALUES ('s1','user','hello',1)")
            exec("PRAGMA user_version = 1")
        }
        conn.close()
        val room = AppDatabase.build(ctx, "upgrade-test.db")
        runBlocking {
            assertEquals("chat", room.sessions().all().single().kind)
            assertEquals(1, room.messages().list("s1").size)
            assertEquals(0L, room.messages().list("s1").single().inputTokens)
            assertEquals(0, room.credentials().all().size)
        }
        room.close()
    }
}
