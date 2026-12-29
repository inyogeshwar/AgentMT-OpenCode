package com.inyogeshwar.agentmt.core.tasks

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ScheduledTask(
    val id: String,
    val prompt: String,
    val intervalMinutes: Int,
    val lastRunAt: Long = 0L,
    /** Safe default: runs in read-only Plan mode so background tasks cannot hang waiting for hidden approvals. */
    val readOnly: Boolean = true,
    val enabled: Boolean = true,
    val lastStatus: String = "",
    val lastSessionId: String = "",
) {
    fun toJson() = JSONObject()
        .put("id", id)
        .put("prompt", prompt)
        .put("intervalMinutes", intervalMinutes)
        .put("lastRunAt", lastRunAt)
        .put("readOnly", readOnly)
        .put("enabled", enabled)
        .put("lastStatus", lastStatus)
        .put("lastSessionId", lastSessionId)

    companion object {
        fun from(o: JSONObject) = ScheduledTask(
            id = o.optString("id"),
            prompt = o.optString("prompt"),
            intervalMinutes = o.optInt("intervalMinutes", 60),
            lastRunAt = o.optLong("lastRunAt", 0L),
            readOnly = o.optBoolean("readOnly", true),
            enabled = o.optBoolean("enabled", true),
            lastStatus = o.optString("lastStatus", ""),
            lastSessionId = o.optString("lastSessionId", ""),
        )
    }
}

/** Tiny prefs-backed store for 24x7 scheduled agent tasks (no migration needed). */
class TaskScheduler(private val context: Context) {
    private val p = context.getSharedPreferences("scheduled_tasks", Context.MODE_PRIVATE)
    fun all(): List<ScheduledTask> = runCatching {
        val a = JSONArray(p.getString("tasks", "[]") ?: "[]")
        (0 until a.length()).map { ScheduledTask.from(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun get(id: String): ScheduledTask? = all().firstOrNull { it.id == id }

    private fun save(list: List<ScheduledTask>) = p.edit().putString("tasks",
        JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()).apply()

    fun add(prompt: String, minutes: Int, readOnly: Boolean = true): ScheduledTask {
        require(minutes in MIN_MINUTES..MAX_MINUTES) { "Interval must be between $MIN_MINUTES and $MAX_MINUTES minutes." }
        val t = ScheduledTask(
            id = UUID.randomUUID().toString().take(8),
            prompt = prompt.trim(),
            intervalMinutes = minutes,
            lastRunAt = 0L,
            readOnly = readOnly,
            enabled = true,
        )
        save(all() + t)
        schedule() // arm the wakeup now: with no task it was cancelled
        return t
    }

    fun update(id: String, prompt: String, minutes: Int, readOnly: Boolean) {
        require(minutes in MIN_MINUTES..MAX_MINUTES) { "Interval must be between $MIN_MINUTES and $MAX_MINUTES minutes." }
        save(all().map { if (it.id == id) it.copy(prompt = prompt.trim(), intervalMinutes = minutes, readOnly = readOnly) else it })
        schedule()
    }

    fun setEnabled(id: String, enabled: Boolean) {
        save(all().map { if (it.id == id) it.copy(enabled = enabled) else it })
        schedule()
    }

    fun remove(id: String) { save(all().filterNot { it.id == id }); schedule() }

    fun markRun(id: String, at: Long, ok: Boolean = true, summary: String = "", sessionId: String = "") {
        val status = if (summary.isBlank()) "" else (if (ok) "OK: " else "Failed: ") + summary.lineSequence().firstOrNull().orEmpty().take(120)
        save(all().map { if (it.id == id) it.copy(lastRunAt = at, lastStatus = status, lastSessionId = sessionId.ifBlank { it.lastSessionId }) else it })
    }

    fun due(now: Long = System.currentTimeMillis()) =
        all().filter { it.enabled && now - it.lastRunAt >= it.intervalMinutes * 60_000L }

    /**
     * One inexact wakeup every 15 minutes while at least one enabled task exists; the service checks which tasks are
     * actually due. With no enabled task the alarm is cancelled, so an idle install does not wake up forever.
     */
    fun schedule() {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(context, 771, Intent(context, TaskReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (all().none { it.enabled }) {
            runCatching { am.cancel(pi) }
            return
        }
        runCatching { am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + 60_000L, 15 * 60_000L, pi) }
    }

    companion object {
        const val MIN_MINUTES = 15
        const val MAX_MINUTES = 1440

        /** Parses and validates an interval in minutes without silently clamping out-of-range values. */
        fun validateInterval(raw: String): Int? = raw.trim().toIntOrNull()?.takeIf { it in MIN_MINUTES..MAX_MINUTES }

        fun runNow(context: Context, id: String) {
            val intent = Intent(context, TaskService::class.java)
                .setAction(TaskService.ACTION_RUN_NOW)
                .putExtra(TaskService.EXTRA_TASK_ID, id)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
