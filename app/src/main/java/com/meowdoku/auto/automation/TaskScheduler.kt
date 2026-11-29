package com.meowdoku.auto.automation

fun interface Cancellable {
    fun cancel()
}

/** Agenda tarefas. A implementação deve executá-las na mesma thread que chama STOP. */
fun interface TaskScheduler {
    fun schedule(delayMs: Long, task: Runnable): Cancellable
}
