package com.inyogeshwar.agentmt.core.tasks

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class TaskReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val scheduler = TaskScheduler(context)
        scheduler.schedule()
        // Only wake the service when something is due: the alarm fires every 15 minutes.
        if (scheduler.due().isEmpty()) return
        // Android 12+ refuses a foreground-service start from the background for an inexact alarm
        // (ForegroundServiceStartNotAllowedException); that must not crash the app. The task runs on a later wakeup
        // or when the app is next opened.
        try {
            ContextCompat.startForegroundService(context, Intent(context, TaskService::class.java))
        } catch (e: Exception) {
            runCatching { com.inyogeshwar.agentmt.diag.AppLog.info("tasks", "Scheduled task start deferred: ${e.javaClass.simpleName}") }
        }
    }
}
