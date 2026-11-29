package com.meowdoku.auto.automation

/**
 * Uma execução, do PLAY ao STOP. Todo trabalho futuro da automação deve ser
 * agendado por aqui. Depois de cancelada, a sessão nunca volta a ficar ativa.
 *
 * Uso restrito à thread principal.
 */
class AutomationSession internal constructor(private val scheduler: TaskScheduler) {

    private class Pending {
        var handle: Cancellable? = null
    }

    private val pending = LinkedHashSet<Pending>()

    var isActive: Boolean = true
        private set

    val pendingCount: Int
        get() = pending.size

    /** Retorna false, sem agendar nada, se a sessão já foi cancelada. */
    fun schedule(delayMs: Long, block: () -> Unit): Boolean {
        if (!isActive) return false
        val entry = Pending()
        pending.add(entry)
        entry.handle = scheduler.schedule(delayMs, Runnable {
            // Checagem dupla: protege mesmo se o agendador não conseguir remover a tarefa.
            if (pending.remove(entry) && isActive) block()
        })
        return true
    }

    internal fun cancel() {
        isActive = false
        val toCancel = pending.toList()
        pending.clear()
        toCancel.forEach { it.handle?.cancel() }
    }
}
