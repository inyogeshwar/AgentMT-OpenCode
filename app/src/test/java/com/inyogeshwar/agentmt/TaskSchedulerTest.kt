package com.inyogeshwar.agentmt

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inyogeshwar.agentmt.core.tasks.TaskScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf

/** The 24x7 task alarm must exist while an enabled task exists, survive a boot, and stop when paused/empty. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF) // no conscrypt JNI for linux-aarch64 hosts
class TaskSchedulerTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private fun alarm() = shadowOf(ctx.getSystemService(AlarmManager::class.java)).nextScheduledAlarm

    @Test fun addArmsTheAlarmAndRemoveCancelsIt() {
        val s = TaskScheduler(ctx)
        s.all().forEach { s.remove(it.id) }

        val t = s.add("summarize the repo", 30)
        assertTrue("default scheduled tasks should be read-only", t.readOnly)
        assertTrue(t.enabled)
        assertEquals(1, s.all().size)
        s.schedule()
        assertNotNull("a task must arm the wakeup alarm", alarm())
        assertTrue(s.due(now = t.lastRunAt + 31 * 60_000L).any { it.id == t.id })

        s.markRun(t.id, 1_000L, ok = true, summary = "All good", sessionId = "s123")
        val updated = s.get(t.id)!!
        assertEquals("OK: All good", updated.lastStatus)
        assertEquals("s123", updated.lastSessionId)

        s.remove(t.id)
        assertTrue(s.all().isEmpty())
        s.schedule()
        assertEquals("no tasks left -> no wakeups", null, alarm())
    }

    @Test fun pauseEditAndValidateInterval() {
        val s = TaskScheduler(ctx)
        s.all().forEach { s.remove(it.id) }

        assertNull(TaskScheduler.validateInterval("14"))
        assertNull(TaskScheduler.validateInterval("1441"))
        assertNull(TaskScheduler.validateInterval("abc"))
        assertEquals(15, TaskScheduler.validateInterval("15"))
        assertEquals(1440, TaskScheduler.validateInterval("1440"))

        val t = s.add("check status", 60)
        s.setEnabled(t.id, false)
        assertFalse(s.get(t.id)!!.enabled)
        assertTrue(s.due(now = 999_999_999L).isEmpty())
        assertNull("pausing the only task must cancel the alarm", alarm())

        s.update(t.id, "updated prompt", 120, readOnly = false)
        val after = s.get(t.id)!!
        assertEquals("updated prompt", after.prompt)
        assertEquals(120, after.intervalMinutes)
        assertFalse(after.readOnly)

        s.setEnabled(t.id, true)
        assertNotNull("resuming must re-arm the alarm", alarm())
        s.remove(t.id)
    }

    @Test fun bootReceiverReschedules() {
        TaskScheduler(ctx).add("check the build", 60)
        TaskScheduler(ctx).schedule()
        ctx.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertNotNull("BOOT_COMPLETED must arm the alarm again", alarm())
    }
}
