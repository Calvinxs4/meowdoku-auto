package com.meowdoku.auto.capture

/**
 * Guarda em memória somente o último frame e um frame congelado para a prévia.
 * Nada é gravado em disco.
 *
 * Uso restrito à thread principal.
 */
class FrameStore<T : Any> {

    var latest: T? = null
        private set

    var pinned: T? = null
        private set

    private val listeners = LinkedHashSet<() -> Unit>()

    fun publish(frame: T) {
        latest = frame
        notifyListeners()
    }

    /** Congela o último frame. */
    fun pin() {
        pinned = latest
    }

    fun unpin() {
        pinned = null
    }

    /** Frame que a prévia deve mostrar. */
    fun visible(live: Boolean): T? = if (live) latest else pinned ?: latest

    fun clear() {
        latest = null
        pinned = null
        notifyListeners()
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        listeners.toList().forEach { it() }
    }
}
