package com.meowdoku.auto.overlay

data class Position(val x: Int, val y: Int)

object OverlayGeometry {
    /** Mantém a janela inteira dentro da área útil da tela. */
    fun clamp(
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        screenWidth: Int,
        screenHeight: Int,
    ): Position = Position(
        x.coerceIn(0, maxOf(0, screenWidth - width)),
        y.coerceIn(0, maxOf(0, screenHeight - height)),
    )
}
