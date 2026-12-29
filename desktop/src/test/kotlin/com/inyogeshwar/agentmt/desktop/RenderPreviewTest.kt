package com.inyogeshwar.agentmt.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.inyogeshwar.agentmt.data.db.MessageEntity
import com.inyogeshwar.agentmt.data.db.ProviderEntity
import com.inyogeshwar.agentmt.desktop.ui.App
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Renders the app offscreen to PNG for a visual check. Runs only with -Dagentmt.render=<dir>. */
class RenderPreviewTest {
    @Test
    fun renderChat() {
        val out = System.getProperty("agentmt.render").orEmpty()
        assumeTrue(out.isNotBlank())
        val home = Files.createTempDirectory("agentmt-render").toFile()
        val c = DesktopContainer(home)
        runBlocking {
            c.db.providers().upsert(ProviderEntity("openrouter", "OpenRouter", "openai", "https://openrouter.ai/api/v1",
                "anthropic/claude-sonnet-4.5\nopenai/gpt-4.1", "anthropic/claude-sonnet-4.5"))
            c.settings.update { it.copy(defaultProviderId = "openrouter", defaultModelId = "anthropic/claude-sonnet-4.5") }
            val p = c.defaultProject()
            val sid = c.newSession(p.id)
            c.db.sessions().rename(sid, "Add a dark mode toggle", System.currentTimeMillis())
            val now = System.currentTimeMillis()
            c.db.messages().insert(MessageEntity(sessionId = sid, role = "user", text = "Add a dark mode toggle to the settings page", createdAt = now))
            c.db.messages().insert(MessageEntity(sessionId = sid, role = "assistant", text = "I'll look at the settings page first.", createdAt = now,
                toolCallsJson = "[{\"id\":\"1\",\"name\":\"run_command\",\"arguments\":\"{\\\"command\\\":\\\"git status\\\"}\"}]"))
            c.db.messages().insert(MessageEntity(sessionId = sid, role = "tool", text = "On branch main\nnothing to commit\n[exit 0]", toolCallId = "1",
                toolName = "run_command", toolArgs = "{\"command\":\"git status\"}", status = "ok", createdAt = now))
            c.db.messages().insert(MessageEntity(sessionId = sid, role = "assistant", createdAt = now, routeNote = "OpenRouter · Main · anthropic/claude-sonnet-4.5",
                text = "## Done\nAdded a **Dark mode** switch to `Settings.tsx`:\n```tsx\n<Switch checked={dark} onChange={setDark} />\n```\n- persisted in localStorage\n- follows the system theme by default"))
        }
        val scene = ImageComposeScene(1280, 820, Density(1f)) { App(c) }
        var t = 0L
        repeat(40) { scene.render(t); t += 50_000_000; Thread.sleep(50) }
        val img = scene.render(t)
        File(out).mkdirs()
        File(out, "chat.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
        val screens = mapOf<String, @androidx.compose.runtime.Composable () -> Unit>(
            "providers" to { com.inyogeshwar.agentmt.desktop.ui.ProvidersScreen(c) },
            "routing" to { com.inyogeshwar.agentmt.desktop.ui.RoutingScreen(c) },
            "approvals" to { com.inyogeshwar.agentmt.desktop.ui.ApprovalsScreen(c) },
            "mcp" to { com.inyogeshwar.agentmt.desktop.ui.McpScreen(c) },
            "skills" to { com.inyogeshwar.agentmt.desktop.ui.SkillsScreen(c) },
            "settings" to { com.inyogeshwar.agentmt.desktop.ui.SettingsScreen(c) },
        )
        screens.forEach { (name, ui) ->
            val sc = ImageComposeScene(1000, 820, Density(1f)) {
                com.inyogeshwar.agentmt.desktop.ui.NovaTheme(com.inyogeshwar.agentmt.data.prefs.ThemeMode.Dark) {
                    androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) { ui() }
                }
            }
            var tt = 0L
            repeat(30) { sc.render(tt); tt += 50_000_000; Thread.sleep(40) }
            File(out, "$name.png").writeBytes(sc.render(tt).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            sc.close()
        }
    }
}
