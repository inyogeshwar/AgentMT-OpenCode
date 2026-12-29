package com.inyogeshwar.agentmt.core.tasks

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.inyogeshwar.agentmt.AgentMTApplication
import com.inyogeshwar.agentmt.MainActivity
import com.inyogeshwar.agentmt.R
import com.inyogeshwar.agentmt.agent.AgentService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private data class TaskRunResult(val ok: Boolean, val sessionId: String?, val summary: String)

/** Runs due scheduled tasks in the background using the shared [AgentMTApplication.container]. */
class TaskService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A plain service must still call startForeground() once it was started with startForegroundService().
        foreground("AgentMT is running scheduled tasks")
        val runNowId = if (intent?.action == ACTION_RUN_NOW) intent.getStringExtra(EXTRA_TASK_ID) else null
        scope.launch {
            val scheduler = TaskScheduler(this@TaskService)
            val tasks = if (!runNowId.isNullOrBlank()) listOfNotNull(scheduler.get(runNowId)) else scheduler.due()
            for (task in tasks) {
                progress("Running: ${task.prompt.take(60)}")
                val res = runTask(task)
                scheduler.markRun(task.id, System.currentTimeMillis(), res.ok, res.summary, res.sessionId.orEmpty())
                notifyResult(task, res)
                delay(1500)
            }
            scheduler.schedule()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private suspend fun runTask(task: ScheduledTask): TaskRunResult {
        var sid: String? = null
        return try {
            val c = (application as AgentMTApplication).container
            val project = c.defaultProject()
            val sessionId = c.newSession(project.id)
            sid = sessionId
            // The turn runs here, so hold the same foreground service (and wake lock) a chat turn holds.
            AgentService.start(this, AgentService.HOLD_AGENT)
            val approvalNotifId = APPROVAL_BASE_ID + (task.id.hashCode() and 0x7fff)
            val approvalWatcher = scope.launch {
                c.engine.live.collect { map ->
                    val pending = map[sessionId]?.approval
                    if (pending != null) {
                        notifyApproval(approvalNotifId, sessionId, pending.summary)
                    } else {
                        cancelNotif(approvalNotifId)
                    }
                }
            }
            try {
                c.engine.send(sessionId, task.prompt, plan = task.readOnly)
                val finished = withTimeoutOrNull(25 * 60_000L) {
                    c.engine.live.first { it[sessionId]?.running == true }
                    c.engine.live.first { it[sessionId]?.running == false }
                }
                if (finished == null) {
                    c.engine.stop(sessionId)
                    return TaskRunResult(false, sessionId, "Timed out after 25 minutes.")
                }
                val err = c.engine.live.value[sessionId]?.error
                if (!err.isNullOrBlank()) {
                    return TaskRunResult(false, sessionId, err.take(300))
                }
                val answer = c.db.messages().list(sessionId).lastOrNull { it.role == "assistant" && it.text.isNotBlank() }?.text?.take(3500)
                if (answer.isNullOrBlank()) TaskRunResult(false, sessionId, "Finished without a text answer.")
                else TaskRunResult(true, sessionId, answer)
            } finally {
                approvalWatcher.cancel()
                cancelNotif(approvalNotifId)
                AgentService.stop(this, AgentService.HOLD_AGENT)
            }
        } catch (e: Exception) {
            TaskRunResult(false, sid, "Scheduled task failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** This service's own foreground notification; [AgentService] holds the slot while a task's turn runs. */
    private fun foreground(text: String) {
        runCatching {
            val n = ongoingNotification(text)
            androidx.core.app.ServiceCompat.startForeground(this, FOREGROUND_ID, n,
                if (Build.VERSION.SDK_INT >= 29) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        }
    }

    /** Progress update without taking the foreground slot away from [AgentService]. */
    private fun progress(text: String) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.areNotificationsEnabled()) nm.notify(PROGRESS_ID, ongoingNotification(text))
        }
    }

    private fun openIntent(sessionId: String?, requestCode: Int): PendingIntent {
        val i = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!sessionId.isNullOrBlank()) putExtra(EXTRA_OPEN_SESSION, sessionId)
        }
        return PendingIntent.getActivity(this, requestCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun notifyApproval(id: Int, sessionId: String, summary: String) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (!nm.areNotificationsEnabled()) return
            val n = NotificationCompat.Builder(this, resultsChannel())
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle("Approval needed for scheduled task")
                .setContentText(summary.take(180))
                .setOngoing(true)
                .setAutoCancel(false)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(openIntent(sessionId, id))
                .build()
            nm.notify(id, n)
        }
    }

    private fun notifyResult(task: ScheduledTask, res: TaskRunResult) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (!nm.areNotificationsEnabled()) return
            val id = RESULT_BASE_ID + (task.id.hashCode() and 0x7fff)
            val title = if (res.ok) "Task completed" else "Task failed"
            val body = res.summary.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().ifBlank { task.prompt }.take(180)
            val n = NotificationCompat.Builder(this, resultsChannel())
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(openIntent(res.sessionId, id))
                .build()
            nm.notify(id, n)
        }
    }

    private fun cancelNotif(id: Int) {
        runCatching { getSystemService(NotificationManager::class.java)?.cancel(id) }
    }

    private fun ongoingNotification(text: String) = NotificationCompat.Builder(this, channel()).setSmallIcon(R.drawable.ic_launcher_monochrome)
        .setContentTitle("AgentMT").setContentText(text).setOngoing(true).setSilent(true)
        .setContentIntent(openIntent(null, 0))
        .build()

    private fun channel(): String {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Scheduled tasks", NotificationManager.IMPORTANCE_LOW))
        }
        return CHANNEL
    }

    private fun resultsChannel(): String {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(RESULTS_CHANNEL, "Scheduled task results", NotificationManager.IMPORTANCE_DEFAULT))
        }
        return RESULTS_CHANNEL
    }

    override fun onDestroy() {
        getSystemService(NotificationManager::class.java)?.cancel(PROGRESS_ID)
        androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "scheduled"
        const val RESULTS_CHANNEL = "scheduled_results"
        const val ACTION_RUN_NOW = "com.inyogeshwar.agentmt.action.RUN_TASK_NOW"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_OPEN_SESSION = "open_session_id"
        private const val FOREGROUND_ID = 2
        private const val PROGRESS_ID = 3
        private const val RESULT_BASE_ID = 20_000
        private const val APPROVAL_BASE_ID = 40_000
    }
}
