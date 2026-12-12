package com.meowdoku.auto.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** O reconhecimento não pode depender de posição nem de escala fixas. */
class RobustnessTest {

    private fun assertSame(label: String, image: PixelGrid, truthName: String) {
        val detection = Reference.recognize(image)
        val diff = Reference.differences(detection, Truth.load(truthName))
        assertTrue("$label: ${diff.joinToString("; ")}\n${DiagnosticFormatter.format(detection)}", diff.isEmpty())
    }

    @Test
    fun otherResolutions() {
        for (name in listOf("level56_empty", "level56_partial", "level57_empty")) {
            val base = TestImages.load(name)
            for (width in listOf(540, 900, 1220)) {
                val height = Math.round(base.height * width / base.width.toFloat())
                assertSame("$name em ${width}px", TestImages.scaled(base, width, height), name)
            }
        }
    }

    @Test
    fun boardShiftedInsideALargerFrame() {
        for (name in listOf("level56_partial", "level57_empty")) {
            val shifted = TestImages.placed(TestImages.load(name), 900, 1900, 130, 97)
            assertSame("$name deslocada", shifted, name)
        }
    }

    @Test
    fun geometryMovesWithTheBoard() {
        val base = TestImages.load("level56_partial")
        val a = Reference.recognize(base)
        val b = Reference.recognize(TestImages.placed(base, 900, 1900, 130, 97))
        assertEquals(a.boardBounds.left + 130, b.boardBounds.left)
        assertEquals(a.boardBounds.top + 97, b.boardBounds.top)
        assertEquals(a.boardBounds.width, b.boardBounds.width)
    }

    @Test
    fun floatingPanelOverSomeCellsMakesThemUnknownButNeverWrong() {
        val base = TestImages.load("level56_partial")
        val clean = Reference.recognize(base)
        val from = clean.geometry.tileRect(6, 0)
        val to = clean.geometry.tileRect(8, 2)
        val covered = TestImages.painted(
            base, from.left - 10, from.top - 10, to.right - from.left + 20, to.bottom - from.top + 20,
            0xFF1C1C26.toInt(),
        )
        val detection = Reference.recognize(covered)
        val diff = Reference.differences(detection, Truth.load("level56_partial").let {
            Truth(it.rows, it.columns, 40, it.regions, it.cells)
        })
        assertTrue(diff.joinToString("; "), diff.isEmpty())
        for (r in 6..8) for (c in 0..2) assertEquals(CellType.UNKNOWN, detection.cell(r, c).type)
        assertEquals(CellType.CAT, detection.cell(0, 0).type)
        assertEquals(CellType.CAT, detection.cell(9, 8).type)
        assertTrue(detection.issues.any { it.contains("sem peça visível") })
        assertTrue(detection.confidence < clean.confidence)
    }

    @Test
    fun wholeTopRowHiddenIsFlaggedInsteadOfSilentlyShrinkingTheBoard() {
        val base = TestImages.load("level56_partial")
        val clean = Reference.recognize(base)
        val top = clean.geometry.tileRect(0, 0)
        // Cobre exatamente a primeira linha (sem tocar na vizinha).
        val hidden = TestImages.painted(base, 0, top.top - 25, base.width, top.height + 27, 0xFF1C1C26.toInt())
        val detection = Reference.recognize(hidden)
        assertEquals(9, detection.rows)
        assertTrue(detection.issues.any { it.contains("lado superior") })
        assertTrue("confiança ${detection.confidence}", detection.confidence <= 0.6f)
    }

    @Test
    fun coverThatAlsoTouchesTheNextRowIsStillFlagged() {
        val base = TestImages.load("level56_partial")
        val top = Reference.recognize(base).geometry.tileRect(0, 0)
        val hidden = TestImages.painted(base, 0, top.top - 25, base.width, top.height + 30, 0xFF1C1C26.toInt())
        val detection = Reference.recognize(hidden)
        assertEquals(8, detection.rows)
        assertTrue(detection.issues.any { it.contains("lado superior") })
        assertTrue("confiança ${detection.confidence}", detection.confidence <= 0.6f)
    }
}
