package com.meowdoku.auto.capture

import com.meowdoku.auto.automation.CaptureEndReason
import com.meowdoku.auto.automation.CaptureEvents

/**
 * Liga o pedido feito pelo overlay à tela de autorização e ao serviço de captura.
 * Cada pedido tem um id; respostas de pedidos antigos são ignoradas.
 *
 * Uso restrito à thread principal.
 */
class CaptureBroker {

    private var lastId = 0L
    private var events: CaptureEvents? = null

    fun open(events: CaptureEvents): Long {
        this.events = events
        return ++lastId
    }

    fun isCurrent(id: Long): Boolean = events != null && id == lastId

    fun permissionScreenOpened(id: Long) {
        if (isCurrent(id)) events?.onPermissionScreenOpened()
    }

    fun started(id: Long) {
        if (isCurrent(id)) events?.onStarted()
    }

    fun end(id: Long, reason: CaptureEndReason) {
        if (!isCurrent(id)) return
        val target = events
        events = null
        target?.onEnded(reason)
    }

    /** Descarta o pedido atual sem avisar ninguém. */
    fun close() {
        events = null
    }

    companion object {
        val shared = CaptureBroker()
    }
}
