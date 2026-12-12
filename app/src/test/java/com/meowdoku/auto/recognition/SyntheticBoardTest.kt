package com.meowdoku.auto.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tabuleiros sintéticos de vários tamanhos e posições (a lógica, não o jogo real). */
class SyntheticBoardTest {

    private fun check(spec: SyntheticSpec, width: Int, height: Int, left: Int, top: Int) {
        val image = SyntheticBoards.render(spec, width, height, left, top)
        val detection = Reference.recognize(image)
        val diff = Reference.differences(detection, SyntheticBoards.truthOf(spec))
        assertTrue(
            "${spec.rows}x${spec.columns}: ${diff.joinToString("; ")}\n${DiagnosticFormatter.format(detection)}",
            diff.isEmpty(),
        )
        val first = detection.geometry.tileRect(0, 0)
        assertTrue(Math.abs(first.left - left) <= 2 && Math.abs(first.top - top) <= 2)
        assertEquals(0, detection.count(CellType.UNKNOWN))
    }

    @Test
    fun squareBoardsOfSeveralSizes() {
        val sizes = listOf(Triple(5, 60, 6), Triple(6, 56, 5), Triple(8, 50, 5), Triple(10, 64, 4), Triple(12, 40, 4))
        for ((n, tile, gap) in sizes) {
            check(SyntheticBoards.random(n, n, tile, gap, seed = n * 31L), 720, 1600, 24, 480)
        }
    }

    @Test
    fun nonSquareBoard() {
        check(SyntheticBoards.random(6, 8, 56, 5, seed = 3), 720, 1600, 40, 500)
        check(SyntheticBoards.random(9, 5, 56, 5, seed = 4), 720, 1600, 60, 400)
    }

    @Test
    fun differentPositionsAndFrameSizes() {
        val spec = SyntheticBoards.random(8, 8, 48, 5, seed = 9)
        check(spec, 720, 1600, 10, 10)
        check(spec, 720, 1600, 300, 900)
        check(spec, 1080, 2400, 500, 1200)
        check(spec, 480, 700, 20, 120)
    }

    @Test
    fun noGapBetweenTilesIsNotSupportedAndMustNotInventAnything() {
        // Sem espaço entre peças todas viram um só grupo: o resultado deve ser "sem tabuleiro".
        val spec = SyntheticSpec(50, 0, SyntheticBoards.random(6, 6, 50, 0, 1).regions, List(6) { "......" })
        val r = BoardRecognizer().recognize(SyntheticBoards.render(spec, 720, 1600, 40, 500))
        assertTrue("veio $r", r is RecognitionResult.NoBoard)
    }

    @Test
    fun catsAndXsInEveryCellAreStillSeparated() {
        val spec = SyntheticBoards.random(7, 7, 56, 5, seed = 5)
        val marks = spec.marks.indices.map { r -> String(CharArray(7) { c -> if ((r + c) % 2 == 0) 'C' else 'X' }) }
        check(SyntheticSpec(56, 5, spec.regions, marks), 720, 1600, 30, 500)
    }
}
