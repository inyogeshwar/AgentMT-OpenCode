package com.inyogeshwar.agentmt

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.inyogeshwar.agentmt.agent.mcp.McpOAuth
import com.inyogeshwar.agentmt.app.AgentMTApp
import com.inyogeshwar.agentmt.app.AppContainer
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as AgentMTApplication).container
        setContent { AgentMTApp(container) }
        handleIntent(intent, container)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent, (application as AgentMTApplication).container)
    }

    private fun handleIntent(intent: Intent?, container: AppContainer) {
        val openSid = intent?.getStringExtra(com.inyogeshwar.agentmt.core.tasks.TaskService.EXTRA_OPEN_SESSION)
        if (!openSid.isNullOrBlank()) {
            intent.removeExtra(com.inyogeshwar.agentmt.core.tasks.TaskService.EXTRA_OPEN_SESSION)
            container.pendingOpenSession.value = openSid
        }
        val data = intent?.data ?: return
        if (data.scheme == McpOAuth.SCHEME && data.host == McpOAuth.HOST) {
            container.appScope.launch { container.mcpOAuth.handleRedirect(data) }
        }
    }
}
