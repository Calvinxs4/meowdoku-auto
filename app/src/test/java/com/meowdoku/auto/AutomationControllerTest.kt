package com.meowdoku.auto

import com.meowdoku.auto.automation.AutomationController
import com.meowdoku.auto.automation.AutomationState
import com.meowdoku.auto.automation.Cancellable
import com.meowdoku.auto.automation.CaptureEvents
import com.meowdoku.auto.automation.CaptureGateway
import com.meowdoku.auto.automation.TaskScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationControllerTest {

    /** Guarda as tarefas e permite executá-las mesmo depois de canceladas. */
    private class FakeScheduler : TaskScheduler {
        val tasks = mutableListOf<Runnable>()
        var cancelled = 0

        override fun schedule(delayMs: Long, task: Runnable): Cancellable {
            tasks.add(task)
            return Cancellable { cancelled++ }
        }

        fun runAll() = tasks.toList().forEach { it.run() }
    }

    /** Captura que começa imediatamente. */
    private class InstantCapture : CaptureGateway {
        override fun start(events: CaptureEvents) = events.onStarted()
        override fun stop() = Unit
    }

    private val scheduler = FakeScheduler()
    private val controller = AutomationController(scheduler, InstantCapture())

    @Test
    fun startsIdleWithoutSession() {
        assertEquals(AutomationState.IDLE, controller.state)
        assertNull(controller.session)
        assertTrue(scheduler.tasks.isEmpty())
    }

    @Test
    fun playStartsOnlyOnce() {
        assertTrue(controller.play())
        val first = controller.session
        assertFalse(controller.play())
        assertTrue(first === controller.session)
        assertEquals(AutomationState.RUNNING, controller.state)
    }

    @Test
    fun stopCancelsPendingTasks() {
        controller.play()
        val session = controller.session!!
        var runs = 0
        session.schedule(100) { runs++ }
        session.schedule(200) { runs++ }

        controller.stop()
        scheduler.runAll()

        assertEquals(0, runs)
        assertEquals(2, scheduler.cancelled)
        assertEquals(0, session.pendingCount)
        assertEquals(AutomationState.STOPPED, controller.state)
    }

    @Test
    fun cancelledSessionRejectsNewTasks() {
        controller.play()
        val old = controller.session!!
        controller.stop()
        controller.play()

        assertFalse(old.schedule(0) {})
        assertFalse(old.isActive)
        assertTrue(controller.session!!.isActive)
        assertTrue(scheduler.tasks.isEmpty())
    }

    @Test
    fun taskRunsOnceWhileActive() {
        controller.play()
        var runs = 0
        controller.session!!.schedule(0) { runs++ }
        scheduler.runAll()
        scheduler.runAll()
        assertEquals(1, runs)
        assertEquals(0, controller.session!!.pendingCount)
    }

    @Test
    fun stopFromInsideTaskBlocksTheNextOnes() {
        controller.play()
        var runs = 0
        controller.session!!.schedule(0) { controller.stop() }
        controller.session!!.schedule(0) { runs++ }
        scheduler.runAll()
        assertEquals(0, runs)
    }

    @Test
    fun tasksAreAlreadyCancelledWhenListenerIsNotified() {
        controller.play()
        val session = controller.session!!
        session.schedule(100) {}
        var activeAtNotification = true
        controller.onStateChanged = { activeAtNotification = session.isActive }
        controller.stop()
        assertFalse(activeAtNotification)
    }

    @Test
    fun repeatedStopNotifiesOnce() {
        val seen = mutableListOf<AutomationState>()
        controller.onStateChanged = { seen.add(it) }
        controller.stop()
        controller.stop()
        assertEquals(listOf(AutomationState.STOPPED), seen)
    }

    @Test
    fun resetReturnsToIdleAndCancels() {
        controller.play()
        val session = controller.session!!
        controller.reset()
        assertEquals(AutomationState.IDLE, controller.state)
        assertFalse(session.isActive)
    }
}
