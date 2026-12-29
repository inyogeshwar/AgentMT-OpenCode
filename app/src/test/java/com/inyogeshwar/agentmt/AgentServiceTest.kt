package com.inyogeshwar.agentmt

import android.app.Notification
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inyogeshwar.agentmt.agent.AgentService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class AgentServiceTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() { AgentService.resetForTest() }
    @After fun tearDown() { AgentService.resetForTest() }

    @Test fun notificationTextCoversAllStates() {
        assertEquals("1 session running", AgentService.buildNotificationText(1, hasAgent = true, hasJobs = false))
        assertEquals("3 sessions running", AgentService.buildNotificationText(3, hasAgent = true, hasJobs = false))
        assertEquals("2 sessions running · Installing in Linux", AgentService.buildNotificationText(2, hasAgent = true, hasJobs = true))
        assertEquals("Installing in Linux", AgentService.buildNotificationText(0, hasAgent = false, hasJobs = true))
        assertEquals("Your agent is running a task", AgentService.buildNotificationText(0, hasAgent = true, hasJobs = false))
        assertEquals("Finished", AgentService.buildNotificationText(0, hasAgent = false, hasJobs = false))
    }

    @Test fun notificationShowsSessionCountAndStopButton() {
        AgentService.start(ctx, AgentService.HOLD_AGENT)
        AgentService.updateSessions(ctx, 2)
        val ctl = Robolectric.buildService(AgentService::class.java).create().startCommand(0, 1)
        val n = Shadows.shadowOf(ctl.get()).lastForegroundNotification
        assertEquals("AgentMT is working", n.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("2 sessions running", n.extras.getString(Notification.EXTRA_TEXT))
        assertTrue(n.actions.any { it.title == "Stop" })
    }

    @Test fun stopAllActionStopsServiceImmediatelyWhenNoLinuxJob() {
        AgentService.start(ctx, AgentService.HOLD_AGENT)
        AgentService.updateSessions(ctx, 1)
        val stopAll = Intent(ctx, AgentService::class.java).setAction(AgentService.ACTION_STOP_ALL)
        val ctl = Robolectric.buildService(AgentService::class.java, stopAll).create().startCommand(0, 1)
        assertTrue(Shadows.shadowOf(ctl.get()).isStoppedBySelf)
    }

    @Test fun stopAllActionKeepsLinuxJobAliveWithoutStopButton() {
        AgentService.start(ctx, AgentService.HOLD_AGENT)
        AgentService.start(ctx, AgentService.HOLD_JOBS)
        AgentService.updateSessions(ctx, 1)
        val stopAll = Intent(ctx, AgentService::class.java).setAction(AgentService.ACTION_STOP_ALL)
        val ctl = Robolectric.buildService(AgentService::class.java, stopAll).create().startCommand(0, 1)
        val svc = ctl.get()
        assertFalse(Shadows.shadowOf(svc).isStoppedBySelf)
        val n = Shadows.shadowOf(svc).lastForegroundNotification
        assertEquals("Installing in Linux", n.extras.getString(Notification.EXTRA_TEXT))
        assertTrue(n.actions.isNullOrEmpty())
    }
}
