package com.meowdoku.auto.recognition

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Frames sem tabuleiro ou inválidos: o resultado é "nenhum tabuleiro", nunca um chute. */
class NoBoardTest {

    private fun result(p: PixelGrid) = BoardRecognizer().recognize(p)

    private fun assertNoBoard(p: PixelGrid, vararg reasons: NoBoardReason) {
        val r = result(p)
        assertTrue("esperava NoBoard, veio $r", r is RecognitionResult.NoBoard)
        if (reasons.isNotEmpty()) {
            assertTrue("motivo ${(r as RecognitionResult.NoBoard).reason}", r.reason in reasons)
        }
    }

    @Test
    fun blankScreen() = assertNoBoard(TestImages.blank(720, 1600), NoBoardReason.NO_TILES)

    @Test
    fun pureWhite() = assertNoBoard(TestImages.blank(720, 1600, TestImages.WHITE), NoBoardReason.NO_TILES)

    @Test
    fun tinyImage() = assertNoBoard(TestImages.blank(40, 40), NoBoardReason.IMAGE_TOO_SMALL)

    @Test(expected = IllegalArgumentException::class)
    fun emptyImageIsRejectedByTheType() {
        PixelGrid(0, 10, IntArray(0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun wrongPixelCountIsRejectedByTheType() {
        PixelGrid(10, 10, IntArray(99))
    }

    @Test
    fun randomNoise() {
        val random = Random(7)
        val px = IntArray(300 * 300) { random.nextInt() or (0xFF shl 24) }
        assertNoBoard(PixelGrid(300, 300, px))
    }

    @Test
    fun realScreenWithTheBoardErased() {
        val base = TestImages.load("level56_empty")
        val b = Reference.recognize(base).boardBounds
        val erased = TestImages.painted(
            base, b.left - 20, b.top - 20, b.width + 40, b.height + 40, TestImages.BACKGROUND,
        )
        assertNoBoard(erased, NoBoardReason.NO_TILES, NoBoardReason.NO_GRID)
    }

    @Test
    fun onlyAFewTilesLeftOfTheBoard() {
        val base = TestImages.load("level56_empty")
        val g = Reference.recognize(base).geometry
        val keep = g.tileRect(1, 1)
        // Apaga tudo, exceto um canto de 2 × 2 peças.
        var p = TestImages.painted(base, 0, 0, base.width, keep.top - 4, TestImages.BACKGROUND)
        p = TestImages.painted(p, 0, keep.top - 4, keep.left - 4, base.height, TestImages.BACKGROUND)
        val keepEnd = g.tileRect(2, 2)
        p = TestImages.painted(p, keepEnd.right + 4, 0, base.width, base.height, TestImages.BACKGROUND)
        p = TestImages.painted(p, 0, keepEnd.bottom + 4, base.width, base.height, TestImages.BACKGROUND)
        assertNoBoard(p, NoBoardReason.NO_TILES, NoBoardReason.NO_GRID)
    }

    @Test
    fun tooSmallBoardOfFourTiles() {
        val spec = SyntheticSpec(60, 6, listOf(intArrayOf(0, 1), intArrayOf(2, 3)), listOf("..", ".."))
        assertNoBoard(SyntheticBoards.render(spec, 720, 1600, 200, 600), NoBoardReason.NO_TILES)
    }

    @Test
    fun squaresScatteredWithoutAGrid() {
        val random = Random(11)
        val canvas = TestCanvas(720, 1600, TestImages.BACKGROUND)
        repeat(40) {
            val color = SyntheticBoards.PALETTE[random.nextInt(SyntheticBoards.PALETTE.size)]
            canvas.rect(random.nextInt(650), random.nextInt(1530), 60, 60, color)
        }
        assertNoBoard(canvas.grid())
    }

    @Test
    fun theReasonIsDescribedInTheDiagnostic() {
        val text = DiagnosticFormatter.format(result(TestImages.blank(720, 1600)))
        assertTrue(text.startsWith("Nenhum tabuleiro reconhecido."))
        assertEquals(1, text.lines().count { it.startsWith("Motivo:") })
    }
}
