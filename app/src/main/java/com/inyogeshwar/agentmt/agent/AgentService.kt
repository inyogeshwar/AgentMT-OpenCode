package com.inyogeshwar.agentmt.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.inyogeshwar.agentmt.MainActivity
import com.inyogeshwar.agentmt.R
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Keeps the process alive while an agent turn or a Linux job runs, with an ongoing notification.
 *
 * Android kills the app (ForegroundServiceDidNotStartInTimeException) if a service started with
 * startForegroundService() is stopped before it calls startForeground(). So every start reaches onStartCommand,
 * which always calls startForeground() first; stopping is a "stop" intent handled there, never stopService().
 * Several holders (agent runs, Linux jobs) share the service; it stops after a short grace window when the last
 * holder releases it (or immediately when the user taps Stop in the notification).
 */
class AgentService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        goForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        when (intent?.action) {
            ACTION_STOP_ALL -> {
                cancelPendingStop()
                sessionCount = 0
                holders.remove(HOLD_AGENT)
                stopAllRegisteredEngines()
                if (holders.isEmpty()) {
                    shutdownForeground()
                    return START_NOT_STICKY
                }
                goForeground()
                acquireLocks()
                return START_STICKY
            }
            ACTION_STOP -> {
                if (holders.isEmpty() && sessionCount <= 0) {
                    shutdownForeground()
                    return START_NOT_STICKY
                }
                acquireLocks()
                return START_STICKY
            }
        }
        active = true
        acquireLocks()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep active agent/Linux jobs alive across recents swipes until they release their holders.
        if (holders.isNotEmpty() || sessionCount > 0) goForeground()
        super.onTaskRemoved(rootIntent)
    }

    private fun shutdownForeground() {
        active = false
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireLocks() {
        if (wake == null || wake?.isHeld != true) wake = runCatching {
            getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "agentmt:run").apply {
                setReferenceCounted(false)
                acquire(4L * 60 * 60 * 1000L)
            }
        }.getOrNull()
        if (wifi == null || wifi?.isHeld != true) wifi = runCatching {
            val wm = applicationContext.getSystemService(WifiManager::class.java)
            val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            else @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF
            wm?.createWifiLock(mode, "agentmt:wifi")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
    }

    private fun releaseLocks() {
        wake?.takeIf { it.isHeld }?.release()
        wake = null
        wifi?.takeIf { it.isHeld }?.release()
        wifi = null
    }

    private fun goForeground() {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Agent activity", NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val sessions = sessionCount
            val hasJobs = holders.contains(HOLD_JOBS)
            val hasAgent = sessions > 0 || holders.contains(HOLD_AGENT)
            val builder = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle("AgentMT is working")
                .setContentText(buildNotificationText(sessions, hasAgent, hasJobs))
                .setOngoing(true).setContentIntent(open).setSilent(true)
            if (hasAgent) {
                val stopIntent = Intent(this, AgentService::class.java).setAction(ACTION_STOP_ALL)
                val stopPi = PendingIntent.getService(
                    this, 2, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                builder.addAction(0, "Stop", stopPi)
            }
            val n: Notification = builder.build()
            ServiceCompat.startForeground(this, 1, n, if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        }
    }

    override fun onDestroy() {
        releaseLocks()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "agent"
        private const val ACTION_STOP = "stop"
        internal const val ACTION_STOP_ALL = "stop_all"
        private const val ACTION_UPDATE = "update"
        private const val STOP_GRACE_MS = 5_000L

        const val HOLD_AGENT = "agent"
        const val HOLD_JOBS = "jobs"

        private val holders = java.util.Collections.synchronizedSet(HashSet<String>())
        private val engines = CopyOnWriteArrayList<WeakReference<AgentEngine>>()
        private val mainHandler = Handler(Looper.getMainLooper())
        private var pendingStop: Runnable? = null
        @Volatile private var sessionCount: Int = 0
        @Volatile private var active: Boolean = false

        internal fun buildNotificationText(sessions: Int, hasAgent: Boolean, hasJobs: Boolean): String = when {
            sessions > 0 -> {
                val countText = if (sessions == 1) "1 session running" else "$sessions sessions running"
                if (hasJobs) "$countText · Installing in Linux" else countText
            }
            hasJobs && !hasAgent -> "Installing in Linux"
            hasAgent -> "Your agent is running a task"
            else -> "Finished"
        }

        fun registerEngine(engine: AgentEngine) {
            engines.removeAll { it.get() == null }
            if (engines.none { it.get() === engine }) engines.add(WeakReference(engine))
        }

        private fun totalRunningSessions(): Int {
            engines.removeAll { it.get() == null }
            return engines.sumOf { it.get()?.runningCount() ?: 0 }
        }

        private fun stopAllRegisteredEngines() {
            engines.removeAll { it.get() == null }
            engines.forEach { ref -> ref.get()?.let { runCatching { it.stopAll() } } }
        }

        private fun cancelPendingStop() {
            synchronized(mainHandler) {
                pendingStop?.let { mainHandler.removeCallbacks(it) }
                pendingStop = null
            }
        }

        fun start(c: Context, holder: String = HOLD_AGENT) {
            cancelPendingStop()
            holders += holder
            if (holder == HOLD_AGENT) sessionCount = totalRunningSessions().coerceAtLeast(sessionCount)
            active = true
            runCatching { ContextCompat.startForegroundService(c, Intent(c, AgentService::class.java)) }
        }

        fun syncSessions(c: Context) = updateSessions(c, totalRunningSessions())

        fun updateSessions(c: Context, count: Int) {
            val next = count.coerceAtLeast(0)
            if (sessionCount == next) return
            sessionCount = next
            if (next > 0) {
                cancelPendingStop()
                holders += HOLD_AGENT
            }
            if (active || holders.isNotEmpty() || next > 0) {
                active = true
                runCatching { ContextCompat.startForegroundService(c, Intent(c, AgentService::class.java).setAction(ACTION_UPDATE)) }
            }
        }

        fun stop(c: Context, holder: String = HOLD_AGENT) {
            if (holder == HOLD_AGENT) {
                val running = totalRunningSessions()
                if (running > 0) {
                    updateSessions(c, running)
                    return
                }
                sessionCount = 0
            }
            holders -= holder
            if (holders.isNotEmpty()) {
                if (active) runCatching { ContextCompat.startForegroundService(c, Intent(c, AgentService::class.java).setAction(ACTION_UPDATE)) }
                return
            }
            if (!active) return
            // Update notification immediately ("Finished", no Stop action), then stop after a short grace window
            // so back-to-back turns keep locks and don't flicker the status bar icon.
            runCatching { ContextCompat.startForegroundService(c, Intent(c, AgentService::class.java).setAction(ACTION_UPDATE)) }
            val appCtx = c.applicationContext
            synchronized(mainHandler) {
                pendingStop?.let { mainHandler.removeCallbacks(it) }
                val r = Runnable {
                    synchronized(mainHandler) { pendingStop = null }
                    if (holders.isEmpty() && sessionCount <= 0) {
                        // Goes through onStartCommand so startForeground() always runs before the service stops.
                        runCatching { ContextCompat.startForegroundService(appCtx, Intent(appCtx, AgentService::class.java).setAction(ACTION_STOP)) }
                    }
                }
                pendingStop = r
                mainHandler.postDelayed(r, STOP_GRACE_MS)
            }
        }

        internal fun resetForTest() {
            cancelPendingStop()
            holders.clear()
            engines.clear()
            sessionCount = 0
            active = false
        }
    }
}
