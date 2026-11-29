package com.meowdoku.auto.automation

import android.os.Handler
import android.os.Looper

/** Executa as tarefas na thread principal. */
class HandlerTaskScheduler(
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : TaskScheduler {

    override fun schedule(delayMs: Long, task: Runnable): Cancellable {
        handler.postDelayed(task, delayMs)
        return Cancellable { handler.removeCallbacks(task) }
    }
}
