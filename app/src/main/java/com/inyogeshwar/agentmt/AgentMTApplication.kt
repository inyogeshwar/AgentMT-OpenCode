package com.inyogeshwar.agentmt

import android.app.Application
import android.content.ComponentCallbacks2
import com.inyogeshwar.agentmt.app.AppContainer
import com.inyogeshwar.agentmt.core.CrashReporter

class AgentMTApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.inyogeshwar.agentmt.agent.attachments.Attachments.dir(this)
        com.inyogeshwar.agentmt.agent.ProviderCatalog.init { assets.open("catalog/providers.json").bufferedReader().use { it.readText() } }
        CrashReporter.install(this, com.inyogeshwar.agentmt.data.secure.SecretVault(this))
        com.inyogeshwar.agentmt.core.tasks.TaskScheduler(this).schedule() // no-op (and cancels the alarm) when no task exists
        container = AppContainer(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::container.isInitialized && level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            container.browser.trimMemory(deep = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        }
    }
}
