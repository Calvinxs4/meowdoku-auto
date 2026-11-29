package com.meowdoku.auto.capture

/** Limita a frequência de conversão dos frames. */
class FrameThrottle(private val intervalMs: Long) {

    private var lastMs: Long? = null

    /** Quanto esperar, a partir de [nowMs], para converter o próximo frame. */
    fun delayFor(nowMs: Long): Long {
        val last = lastMs ?: return 0L
        return (last + intervalMs - nowMs).coerceAtLeast(0L)
    }

    fun mark(nowMs: Long) {
        lastMs = nowMs
    }
}
