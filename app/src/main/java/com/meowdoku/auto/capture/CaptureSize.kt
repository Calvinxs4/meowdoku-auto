package com.meowdoku.auto.capture

import kotlin.math.roundToInt

/** Resolução e densidade usadas pela tela virtual. */
data class CaptureSize(val width: Int, val height: Int, val densityDpi: Int) {

    companion object {
        /** Limite do maior lado: reduz memória e bateria sem perder a proporção. */
        const val MAX_LONG_SIDE = 1600

        fun fit(
            width: Int,
            height: Int,
            densityDpi: Int,
            maxLongSide: Int = MAX_LONG_SIDE,
        ): CaptureSize {
            require(width > 0 && height > 0 && densityDpi > 0) { "Dimensões inválidas" }
            val longSide = maxOf(width, height)
            if (longSide <= maxLongSide) return CaptureSize(width, height, densityDpi)
            val scale = maxLongSide.toDouble() / longSide
            fun even(value: Int) = ((value * scale).roundToInt() and 1.inv()).coerceAtLeast(2)
            return CaptureSize(
                even(width),
                even(height),
                (densityDpi * scale).roundToInt().coerceAtLeast(1),
            )
        }
    }
}
