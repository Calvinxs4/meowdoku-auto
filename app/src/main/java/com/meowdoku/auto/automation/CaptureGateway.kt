package com.meowdoku.auto.automation

/** Motivo pelo qual a captura terminou sem o usuário apertar STOP. */
enum class CaptureEndReason {
    PERMISSION_DENIED,
    PERMISSION_SCREEN_UNAVAILABLE,
    SYSTEM_STOPPED,
    NO_FRAMES,
    ERROR,
}

/** Avisos de uma tentativa de captura. Sempre entregues na thread principal. */
interface CaptureEvents {
    /** O pedido de autorização chegou à tela. */
    fun onPermissionScreenOpened()

    /** O primeiro frame foi recebido. */
    fun onStarted()

    fun onEnded(reason: CaptureEndReason)
}

/** O que a automação precisa da captura de tela. */
interface CaptureGateway {
    /** Pede autorização ao usuário e, se concedida, começa a capturar. */
    fun start(events: CaptureEvents)

    /** Encerra a captura ou o pedido pendente. Seguro chamar mais de uma vez. */
    fun stop()
}
