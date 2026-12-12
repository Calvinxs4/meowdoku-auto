package com.meowdoku.auto.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StructureAndDiagnosticTest {

    private fun cell(r: Int, c: Int, type: CellType, region: Int = 0) =
        BoardCell(r, c, type, if (type == CellType.UNKNOWN) 0f else 1f, region)

    private fun geometry(n: Int, m: Int = n) =
        BoardGeometry(List(m + 1) { it * 50f }, List(n + 1) { 100f + it * 50f }, 44f, 44f)

    private fun detection(rows: Int, cols: Int, types: String, regions: IntArray, issues: List<String> = emptyList()) =
        BoardDetection(
            geometry(rows, cols),
            List(rows * cols) { i ->
                cell(i / cols, i % cols, when (types[i]) { 'C' -> CellType.CAT; 'X' -> CellType.X; '?' -> CellType.UNKNOWN; else -> CellType.EMPTY }, regions[i])
            },
            regions.maxOrNull()!! + 1, 1f, 0.9f, issues,
        )

    @Test
    fun geometryMath() {
        val g = geometry(3, 4)
        assertEquals(3, g.rows)
        assertEquals(4, g.columns)
        assertEquals(BoardBounds(0, 100, 200, 250), g.bounds)
        assertEquals(CellRect(50, 150, 100, 200), g.cellRect(1, 1))
        assertEquals(CellRect(53, 153, 97, 197), g.tileRect(1, 1))
        assertEquals(75f, g.centerX(1), 0f)
        assertEquals(175f, g.centerY(1), 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun geometryRejectsCellsOutsideTheGrid() {
        geometry(3).cellRect(3, 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun geometryRejectsUnorderedLines() {
        BoardGeometry(listOf(0f, 10f, 5f), listOf(0f, 10f))
    }

    @Test(expected = IllegalArgumentException::class)
    fun detectionRejectsWrongCellCount() {
        BoardDetection(geometry(2), List(3) { cell(0, it, CellType.EMPTY) }, 1, 1f, 1f, emptyList())
    }

    @Test(expected = IllegalArgumentException::class)
    fun detectionRejectsCellsOutOfOrder() {
        BoardDetection(geometry(2), List(4) { cell(3 - it / 2, it % 2, CellType.EMPTY) }, 1, 1f, 1f, emptyList())
    }

    @Test
    fun conversionToTheSolverStructure() {
        val d = detection(2, 3, "CX.X.C", intArrayOf(0, 0, 1, 2, 1, 1))
        val s = d.toState()
        assertEquals(2, s.rows)
        assertEquals(3, s.columns)
        assertEquals(listOf(listOf(0, 0, 1), listOf(2, 1, 1)), s.regions)
        assertEquals(listOf(CellType.CAT, CellType.X, CellType.EMPTY), s.cells[0])
        assertEquals(3, s.regionCount)
        assertFalse(s.hasUnknown)
    }

    @Test
    fun unknownCellsMakeTheStateUnreliable() {
        val s = detection(2, 2, "C?X.", intArrayOf(0, 0, 1, 1)).toState()
        assertTrue(s.hasUnknown)
        val missingRegion = BoardState(1, 1, listOf(listOf(-1)), listOf(listOf(CellType.EMPTY)))
        assertTrue(missingRegion.hasUnknown)
    }

    @Test
    fun countsByType() {
        val d = detection(2, 2, "CX.X", intArrayOf(0, 0, 1, 1))
        assertEquals(1, d.count(CellType.CAT))
        assertEquals(2, d.count(CellType.X))
        assertEquals(1, d.count(CellType.EMPTY))
        assertEquals(0, d.count(CellType.UNKNOWN))
    }

    // ---- regras ----

    private fun issues(rows: Int, cols: Int, types: String, regions: IntArray): List<String> {
        val d = detection(rows, cols, types, regions)
        return BoardConsistency.check(d.rows, d.columns, d.regionCount, d.cells)
    }

    @Test
    fun validCatPlacementHasNoIssues() {
        // Gatos em (0,0) (1,2) (2,1)... em 3x3 sem se tocar: não existe; usa 4x4: (0,1) (1,3) (2,0) (3,2)
        val types = "." + "C" + ".." + "..." + "C" + "C" + "...." + "." + "." + "C" + "."
        val regions = intArrayOf(0, 0, 1, 1, 0, 2, 1, 1, 2, 2, 3, 3, 2, 3, 3, 3)
        assertEquals(emptyList<String>(), issues(4, 4, types.substring(0, 4) + "...C" + "C..." + "..C.", regions).filterNot { it.contains("regiões") })
    }

    @Test
    fun catsInTheSameRowColumnOrRegion() {
        val sameRow = issues(3, 3, "C.C......", intArrayOf(0, 0, 0, 1, 1, 1, 2, 2, 2))
        assertTrue(sameRow.any { it.contains("linha 1") })
        val sameColumn = issues(3, 3, "C..\nC..".replace("\n", "") + "...", intArrayOf(0, 1, 2, 0, 1, 2, 0, 1, 2))
        assertTrue(sameColumn.any { it.contains("coluna 1") })
        val sameRegion = issues(3, 3, "C.....C..", intArrayOf(0, 1, 1, 1, 1, 1, 0, 2, 2))
        assertTrue(sameRegion.any { it.contains("região 1") })
    }

    @Test
    fun touchingCatsIncludingDiagonals() {
        val diagonal = issues(3, 3, "C...C....", intArrayOf(0, 0, 1, 0, 1, 1, 2, 2, 2))
        assertTrue(diagonal.any { it.contains("se tocam") })
        val knight = issues(4, 4, "C.......C.......".replaceRange(9, 10, "."), intArrayOf(0, 0, 1, 1, 0, 0, 1, 1, 2, 2, 3, 3, 2, 2, 3, 3))
        assertFalse(knight.any { it.contains("se tocam") })
    }

    @Test
    fun regionCountMustMatchTheSizeOfASquareBoard() {
        val wrong = issues(3, 3, ".........", intArrayOf(0, 0, 0, 1, 1, 1, 0, 1, 1))
        assertTrue(wrong.any { it.contains("2 regiões") })
        val rectangular = issues(2, 3, "......", intArrayOf(0, 0, 0, 1, 1, 1))
        assertTrue(rectangular.none { it.contains("regiões") })
    }

    @Test
    fun unknownCellsAreNotCountedAsCats() {
        assertTrue(issues(3, 3, "?.?......", intArrayOf(0, 0, 0, 1, 1, 1, 2, 2, 2)).none { it.startsWith("Regra violada") })
    }

    // ---- texto ----

    @Test
    fun diagnosticTextShowsEverythingNeeded() {
        val d = detection(2, 3, "CX?.X.", intArrayOf(0, 0, 1, 2, 1, 1), listOf("aviso de teste"))
        val text = DiagnosticFormatter.format(d)
        assertTrue(text.contains("2 linhas × 3 colunas"))
        assertTrue(text.contains("3 regiões de cor"))
        assertTrue(text.contains("GATO 1"))
        assertTrue(text.contains("UNKNOWN 1"))
        assertTrue(text.contains("G X ?"))
        assertTrue(text.contains(". X ."))
        assertTrue(text.contains("A A B"))
        assertTrue(text.contains("(1, 3)"))
        assertTrue(text.contains("• aviso de teste"))
        assertEquals(text, DiagnosticFormatter.format(RecognitionResult.Board(d)))
    }

    @Test
    fun diagnosticTextWithoutProblemsHasNoWarningSection() {
        val text = DiagnosticFormatter.format(detection(2, 2, "CX.X", intArrayOf(0, 0, 1, 1)))
        assertFalse(text.contains("Avisos"))
        assertFalse(text.contains("Casas UNKNOWN"))
    }

    @Test
    fun letterAndSymbolMapping() {
        assertEquals('A', DiagnosticFormatter.regionLetter(0))
        assertEquals('K', DiagnosticFormatter.regionLetter(10))
        assertEquals('·', DiagnosticFormatter.regionLetter(-1))
        assertEquals("GX.?", CellType.values().joinToString("") { DiagnosticFormatter.symbol(it).toString() })
    }
}
