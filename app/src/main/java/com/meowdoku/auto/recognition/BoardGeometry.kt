package com.meowdoku.auto.recognition

import kotlin.math.roundToInt

data class BoardBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

data class CellRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Linhas da grade em coordenadas da imagem capturada.
 *
 * [xLines] separa colunas e [yLines] separa linhas, ambas em ordem crescente, no meio do
 * espaço entre as casas. Cada casa (a peça colorida) ocupa o centro do seu espaço e mede
 * [tileWidth] × [tileHeight]; sem informação, ocupa o espaço inteiro.
 */
class BoardGeometry(
    val xLines: List<Float>,
    val yLines: List<Float>,
    tileWidth: Float? = null,
    tileHeight: Float? = null,
) {

    init {
        require(xLines.size >= 2 && yLines.size >= 2) { "A grade precisa de ao menos uma casa" }
        require(xLines.zipWithNext().all { (a, b) -> b > a }) { "Linhas verticais fora de ordem" }
        require(yLines.zipWithNext().all { (a, b) -> b > a }) { "Linhas horizontais fora de ordem" }
    }

    val columns: Int get() = xLines.size - 1
    val rows: Int get() = yLines.size - 1

    val tileWidth: Float = tileWidth ?: ((xLines.last() - xLines.first()) / columns)
    val tileHeight: Float = tileHeight ?: ((yLines.last() - yLines.first()) / rows)

    val bounds: BoardBounds
        get() = BoardBounds(
            xLines.first().roundToInt(),
            yLines.first().roundToInt(),
            xLines.last().roundToInt(),
            yLines.last().roundToInt(),
        )

    /** Espaço da casa, entre as linhas da grade. */
    fun cellRect(row: Int, column: Int): CellRect {
        checkCell(row, column)
        return CellRect(
            xLines[column].roundToInt(),
            yLines[row].roundToInt(),
            xLines[column + 1].roundToInt(),
            yLines[row + 1].roundToInt(),
        )
    }

    /** A peça colorida da casa, centrada no seu espaço. */
    fun tileRect(row: Int, column: Int): CellRect {
        checkCell(row, column)
        val left = (centerX(column) - tileWidth / 2f).roundToInt()
        val top = (centerY(row) - tileHeight / 2f).roundToInt()
        return CellRect(
            left,
            top,
            left + tileWidth.roundToInt(),
            top + tileHeight.roundToInt(),
        )
    }

    /** Centro da casa, nas coordenadas da imagem capturada. */
    fun centerX(column: Int): Float = (xLines[column] + xLines[column + 1]) / 2f

    fun centerY(row: Int): Float = (yLines[row] + yLines[row + 1]) / 2f

    private fun checkCell(row: Int, column: Int) {
        require(row in 0 until rows && column in 0 until columns) {
            "Casa fora da grade: $row,$column"
        }
    }
}
