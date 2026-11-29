package com.meowdoku.auto.automation

/**
 * Dono do estado da automação. Na Fase 1 apenas controla estado e cancelamento:
 * nenhum reconhecimento, cálculo ou toque é executado.
 *
 * Uso restrito à thread principal.
 */
class AutomationController(private val scheduler: TaskScheduler) {

    var state: AutomationState = AutomationState.IDLE
        private set

    var session: AutomationSession? = null
        private set

    /** Chamado a cada mudança de estado. */
    var onStateChanged: ((AutomationState) -> Unit)? = null

    /** Retorna false se já havia uma execução ativa. */
    fun play(): Boolean {
        if (state == AutomationState.RUNNING) return false
        session = AutomationSession(scheduler)
        moveTo(AutomationState.RUNNING)
        // TODO(Fase 2): iniciar o ciclo detectar -> resolver -> tocar usando a sessão.
        return true
    }

    /** Sempre permitido. Cancela as tarefas antes de avisar a interface. */
    fun stop() {
        endSession()
        moveTo(AutomationState.STOPPED)
    }

    /** Volta ao estado inicial, usado ao fechar o overlay. */
    fun reset() {
        endSession()
        moveTo(AutomationState.IDLE)
    }

    private fun endSession() {
        session?.cancel()
        session = null
    }

    private fun moveTo(next: AutomationState) {
        if (state == next) return
        state = next
        onStateChanged?.invoke(next)
    }
}
