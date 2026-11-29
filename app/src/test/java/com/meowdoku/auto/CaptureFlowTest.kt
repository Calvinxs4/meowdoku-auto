package com.meowdoku.auto

import com.meowdoku.auto.automation.AutomationController
import com.meowdoku.auto.automation.AutomationState
import com.meowdoku.auto.automation.Cancellable
import com.meowdoku.auto.automation.CaptureEndReason
import com.meowdoku.auto.automation.CaptureEvents
import com.meowdoku.auto.automation.CaptureGateway
import com.meowdoku.auto.automation.TaskScheduler
import com.meowdoku.auto.capture.CaptureBroker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureFlowTest {

    private class FakeScheduler : TaskScheduler {
        val tasks = mutableListOf<Runnable>()

        override fun schedule(delayMs: Long, task: Runnable): Cancellable {
            tasks.add(task)
            return Cancellable { tasks.remove(task) }
        }

        fun runAll() = tasks.toList().forEach { it.run() }
    }

    /** Usa o CaptureBroker real; o teste faz o papel da tela e do serviço. */
    private class BrokerCapture : CaptureGateway {
        val broker = CaptureBroker()
        var lastId = 0L
        var starts = 0
        var stops = 0

        override fun start(events: CaptureEvents) {
            starts++
            lastId = broker.open(events)
        }

        override fun stop() {
            stops++
            broker.close()
        }
    }

    private val scheduler = FakeScheduler()
    private val capture = BrokerCapture()
    private val failures = mutableListOf<CaptureEndReason>()
    private val controller = AutomationController(scheduler, capture).apply {
        onCaptureFailed = { failures.add(it) }
    }

    @Test
    fun runsOnlyAfterFirstFrame() {
        controller.play()
        assertEquals(AutomationState.STARTING, controller.state)
        capture.broker.permissionScreenOpened(capture.lastId)
        assertEquals(AutomationState.STARTING, controller.state)
        capture.broker.started(capture.lastId)
        assertEquals(AutomationState.RUNNING, controller.state)
    }

    @Test
    fun playWhileStartingDoesNotAskTwice() {
        controller.play()
        assertFalse(controller.play())
        assertEquals(1, capture.starts)
    }

    @Test
    fun denialStopsAndReports() {
        controller.play()
        capture.broker.end(capture.lastId, CaptureEndReason.PERMISSION_DENIED)
        assertEquals(AutomationState.STOPPED, controller.state)
        assertEquals(listOf(CaptureEndReason.PERMISSION_DENIED), failures)
    }

    @Test
    fun systemEndWhileRunningStopsAndCancelsSession() {
        controller.play()
        capture.broker.started(capture.lastId)
        val session = controller.session!!
        capture.broker.end(capture.lastId, CaptureEndReason.SYSTEM_STOPPED)
        assertEquals(AutomationState.STOPPED, controller.state)
        assertFalse(session.isActive)
        assertTrue(capture.stops > 0)
    }

    @Test
    fun stopEndsCaptureAndIgnoresLateAnswers() {
        controller.play()
        val old = capture.lastId
        controller.stop()
        capture.broker.started(old)
        capture.broker.end(old, CaptureEndReason.ERROR)
        assertEquals(AutomationState.STOPPED, controller.state)
        assertFalse(capture.broker.isCurrent(old))
        assertEquals(1, capture.stops)
        assertTrue(failures.isEmpty())
    }

    @Test
    fun oldRequestDoesNotAffectNewOne() {
        controller.play()
        val old = capture.lastId
        controller.stop()
        controller.play()
        capture.broker.end(old, CaptureEndReason.PERMISSION_DENIED)
        capture.broker.started(old)
        assertEquals(AutomationState.STARTING, controller.state)
        assertTrue(capture.broker.isCurrent(capture.lastId))
    }

    @Test
    fun silentPermissionScreenTimesOut() {
        controller.play()
        scheduler.runAll()
        assertEquals(AutomationState.STOPPED, controller.state)
        assertEquals(listOf(CaptureEndReason.PERMISSION_SCREEN_UNAVAILABLE), failures)
    }

    @Test
    fun openedPermissionScreenDoesNotTimeOut() {
        controller.play()
        capture.broker.permissionScreenOpened(capture.lastId)
        scheduler.runAll()
        assertEquals(AutomationState.STARTING, controller.state)
    }

    @Test
    fun resetEndsCapture() {
        controller.play()
        capture.broker.started(capture.lastId)
        controller.reset()
        assertEquals(AutomationState.IDLE, controller.state)
        assertFalse(capture.broker.isCurrent(capture.lastId))
    }
}
