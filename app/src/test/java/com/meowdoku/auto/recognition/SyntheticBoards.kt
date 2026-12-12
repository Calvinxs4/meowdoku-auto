package com.meowdoku.auto.recognition

import java.util.Random

/**
 * Tabuleiros desenhados por código, para testar tamanhos e posições que as capturas reais não
 * cobrem. Valem para a lógica; NÃO provam nada sobre imagens reais do jogo.
 *
 * @property regions número da região de cada casa. @property marks C, X ou . por casa.
 */
class SyntheticSpec(val tile: Int, val gap: Int, val regions: List<IntArray>, val marks: List<String>) {
    val rows: Int get() = regions.size
    val columns: Int get() = regions[0].size
    val pitch: Int get() = tile + gap
}

object SyntheticBoards {

    val PALETTE: IntArray = longArrayOf(
        0xFFF89AE8, 0xFF88D488, 0xFFA86C48, 0xFFC8A800, 0xFF288C58, 0xFFA8C8E8,
        0xFFF89A58, 0xFF8878D8, 0xFF38A8C0, 0xFFD27090, 0xFF5058C8, 0xFFB0B040,
    ).map { it.toInt() }.toIntArray()

    private const val DARK = 0xFF1E1E24.toInt()

    fun random(rows: Int, columns: Int, tile: Int, gap: Int, seed: Long): SyntheticSpec {
        val random = Random(seed)
        val count = minOf(rows, PALETTE.size)
        val seedRows = IntArray(count) { random.nextInt(rows) }
        val seedColumns = IntArray(count) { random.nextInt(columns) }
        val regions = List(rows) { r ->
            IntArray(columns) { c ->
                (0 until count).minByOrNull { (r - seedRows[it]) * (r - seedRows[it]) + (c - seedColumns[it]) * (c - seedColumns[it]) }!!
            }
        }
        val marks = List(rows) {
            String(CharArray(columns) { listOf('.', 'X', 'C')[random.nextInt(3)] })
        }
        return SyntheticSpec(tile, gap, regions, marks)
    }

    /** Desenha o tabuleiro com o canto superior esquerdo da primeira peça em (left, top). */
    fun render(spec: SyntheticSpec, width: Int, height: Int, left: Int, top: Int, decoys: Boolean = true): PixelGrid {
        val canvas = TestCanvas(width, height, TestImages.BACKGROUND)
        val t = spec.tile
        if (decoys) {
            canvas.rect(width / 3, height / 16, width / 6, height / 40, 0xFF9B5A50.toInt()) // texto do título
            canvas.rect(0, height / 20, t, t, 0xFF808080.toInt()) // contador de FPS: do tamanho de uma peça
        }
        val pad = t / 4
        canvas.rect(
            left - pad, top - pad,
            spec.columns * spec.pitch - spec.gap + 2 * pad, spec.rows * spec.pitch - spec.gap + 2 * pad,
            TestImages.WHITE,
        )
        for (r in 0 until spec.rows) {
            for (c in 0 until spec.columns) {
                val x = left + c * spec.pitch
                val y = top + r * spec.pitch
                val color = PALETTE[spec.regions[r][c]]
                canvas.rect(x, y, t, t, color)
                // Ícone decorativo: só um pouco mais claro que a região.
                canvas.rect(x + t * 3 / 10, y + t * 3 / 10, t * 4 / 10, t * 4 / 10, lighter(color))
                when (spec.marks[r][c]) {
                    'X' -> {
                        canvas.line(x + .2 * t, y + .2 * t, x + .8 * t, y + .8 * t, .12 * t, TestImages.WHITE)
                        canvas.line(x + .8 * t, y + .2 * t, x + .2 * t, y + .8 * t, .12 * t, TestImages.WHITE)
                    }
                    'C' -> {
                        canvas.disc(x + .5 * t, y + .5 * t, .27 * t, DARK)
                        canvas.disc(x + .5 * t, y + .58 * t, .12 * t, TestImages.WHITE)
                    }
                }
            }
        }
        if (decoys) {
            // Botão redondo com um gato escuro, do tamanho de uma peça, abaixo do tabuleiro.
            val cy = top + spec.rows * spec.pitch + 2 * t
            canvas.disc(width / 3.0, cy.toDouble(), t * .55, TestImages.WHITE)
            canvas.disc(width / 3.0, cy.toDouble(), t * .45, DARK)
        }
        return canvas.grid()
    }

    private fun lighter(color: Int): Int {
        fun up(v: Int) = minOf(255, v + 14)
        return (0xFF shl 24) or (up(color shr 16 and 0xFF) shl 16) or (up(color shr 8 and 0xFF) shl 8) or up(color and 0xFF)
    }

    fun truthOf(spec: SyntheticSpec): Truth {
        val letters = "ABCDEFGHIJKL"
        return Truth(
            spec.rows, spec.columns, 0,
            spec.regions.map { row -> String(CharArray(row.size) { letters[row[it]] }) },
            spec.marks,
        )
    }
}
