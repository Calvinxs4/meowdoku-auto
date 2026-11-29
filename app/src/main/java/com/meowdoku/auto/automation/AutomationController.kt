package com.meowdoku.auto.automation

/**
 * Dono do estado da automação. Controla a sessão e a captura de tela.
 * Ainda não há reconhecimento, cálculo nem toques.
 *
 * Uso restrito à thread principal.
 */
class AutomationController(
    private val scheduler: TaskScheduler,
    private val capture: CaptureGateway,
) {

    var state: AutomationState = AutomationState.IDLE
        private set

    var session: AutomationSession? = null
        private set

    /** Chamado a cada mudança de estado. */
    var onStateChanged: ((AutomationState) -> Unit)? = null

    /** Chamado quando a captura termina sem ter sido pedida a parada. */
    var onCaptureFailed: ((CaptureEndReason) -> Unit)? = null

    /** Retorna false se já havia uma execução iniciando ou ativa. */
    fun play(): Boolean {
        if (state == AutomationState.STARTING || state == AutomationState.RUNNING) return false
        val current = AutomationSession(scheduler)
        session = current
        moveTo(AutomationState.STARTING)
        if (!current.isActive) return true

        var answered = false
        capture.start(object : CaptureEvents {
            override fun onPermissionScreenOpened() {
                answered = true
            }

            override fun onStarted() {
                answered = true
                // TODO(próxima fase): iniciar o ciclo detectar -> resolver -> tocar.
                if (current.isActive) moveTo(AutomationState.RUNNING)
            }

            override fun onEnded(reason: CaptureEndReason) {
                answered = true
                if (current.isActive) fail(reason)
            }
        })

        // O Android pode bloquear a abertura da tela sem avisar: não ficar preso em STARTING.
        if (!answered) {
            current.schedule(PERMISSION_SCREEN_TIMEOUT_MS) {
                if (!answered) fail(CaptureEndReason.PERMISSION_SCREEN_UNAVAILABLE)
            }
        }
        return true
    }

    /** Sempre permitido. Cancela as tarefas e a captura antes de avisar a interface. */
    fun stop() {
        endSession()
        moveTo(AutomationState.STOPPED)
    }

    /** Volta ao estado inicial, usado ao fechar o overlay. */
    fun reset() {
        endSession()
        moveTo(AutomationState.IDLE)
    }

    private fun fail(reason: CaptureEndReason) {
        stop()
        onCaptureFailed?.invoke(reason)
    }

    private fun endSession() {
        // A sessão é cancelada primeiro, para ignorar avisos disparados pelo encerramento.
        session?.cancel()
        session = null
        capture.stop()
    }

    private fun moveTo(next: AutomationState) {
        if (state == next) return
        state = next
        onStateChanged?.invoke(next)
    }

    companion object {
        const val PERMISSION_SCREEN_TIMEOUT_MS = 5_000L
    }
}
