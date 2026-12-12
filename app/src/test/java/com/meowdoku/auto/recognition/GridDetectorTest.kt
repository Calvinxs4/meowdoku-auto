package com.meowdoku.auto.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GridDetectorTest {

    private val detector = GridDetector()

    private fun lattice(rows: Int, columns: Int, size: Int = 60, pitch: Int = 66, x0: Int = 20, y0: Int = 300) =
        List(rows * columns) { TileRect(x0 + (it % columns) * pitch, y0 + (it / columns) * pitch, x0 + (it % columns) * pitch + size, y0 + (it / columns) * pitch + size) }

    private fun found(tiles: List<TileRect>) = detector.detect(tiles) as GridResult.Found

    @Test
    fun perfectLattice() {
        val g = found(lattice(8, 8))
        assertEquals(8, g.geometry.rows)
        assertEquals(8, g.geometry.columns)
        assertEquals(64, g.matched)
        assertTrue(g.confidence > 0.99f)
        assertTrue(g.notes.isEmpty())
    }

    @Test
    fun nonSquareLattice() {
        val g = found(lattice(5, 9))
        assertEquals(5, g.geometry.rows)
        assertEquals(9, g.geometry.columns)
        assertTrue(g.notes.any { it.contains("não quadrado") })
    }

    @Test
    fun geometryTilesAreCenteredAndSized() {
        val g = found(lattice(4, 4))
        val rect = g.geometry.tileRect(2, 3)
        assertEquals(TileRect(20 + 3 * 66, 300 + 2 * 66, 20 + 3 * 66 + 60, 300 + 2 * 66 + 60).left, rect.left)
        assertEquals(60, rect.width)
        assertEquals(60, rect.height)
    }

    @Test
    fun strayObjectsOfTheSameSizeAreIgnored() {
        val strays = listOf(
            TileRect(0, 90, 60, 150), // contador no canto
            TileRect(240, 1342, 300, 1402), // botão abaixo
            TileRect(500, 1342, 560, 1402),
            TileRect(300, 100, 358, 160), // tamanho quase igual
        )
        val g = found(lattice(8, 8) + strays)
        assertEquals(8, g.geometry.rows)
        assertEquals(8, g.geometry.columns)
        assertEquals(64, g.matched)
    }

    @Test
    fun otherSizesAreIgnored() {
        // Texto: objetos pequenos, de larguras e espaçamentos variados (não formam uma grade).
        val letters = List(80) {
            val x = 10 + (it % 20) * 31 + (it * 7) % 5
            val y = 40 + (it / 20) * 40
            TileRect(x, y, x + 14 + (it * 5) % 17, y + 26 + (it * 3) % 7)
        }
        val g = found(lattice(6, 6) + letters)
        assertEquals(6, g.geometry.rows)
        assertEquals(36, g.matched)
    }

    @Test
    fun aLargerRegularGridOfIdenticalObjectsWinsOverTheBoard() {
        // Limitação conhecida: sem outro critério, a maior grade regular de peças iguais é a escolhida.
        val other = List(80) { TileRect(10 + (it % 20) * 30, 40 + (it / 20) * 40, 10 + (it % 20) * 30 + 24, 40 + (it / 20) * 40 + 28) }
        val g = found(lattice(6, 6) + other)
        assertEquals(20, g.geometry.columns)
    }

    @Test
    fun missingTilesStayAsNull() {
        val all = lattice(8, 8)
        val missing = setOf(0, 9, 10, 11, 27, 63)
        val g = found(all.filterIndexed { i, _ -> i !in missing })
        assertEquals(8, g.geometry.rows)
        assertEquals(58, g.matched)
        assertTrue(g.tiles.withIndex().all { (i, t) -> (t == null) == (i in missing) })
        assertTrue(g.notes.any { it.contains("sem peça visível") })
        assertTrue(g.confidence < 1f)
    }

    @Test
    fun aHiddenMiddleRowKeepsTheBoardSize() {
        val all = lattice(8, 8)
        val g = found(all.filterIndexed { i, _ -> i / 8 != 4 })
        assertEquals(8, g.geometry.rows)
        assertEquals(56, g.matched)
        assertTrue((0 until 8).all { g.tiles[4 * 8 + it] == null })
    }

    @Test
    fun aStrayRowTooFarAwayIsNotPartOfTheBoard() {
        val far = List(2) { TileRect(100 + it * 70, 1300, 160 + it * 70, 1360) }
        val g = found(lattice(7, 7) + far)
        assertEquals(7, g.geometry.rows)
    }

    @Test
    fun jitterInPositionsIsTolerated() {
        val jittered = lattice(8, 8).mapIndexed { i, t ->
            val dx = (i * 7 % 3) - 1
            val dy = (i * 5 % 3) - 1
            TileRect(t.left + dx, t.top + dy, t.right + dx, t.bottom + dy)
        }
        val g = found(jittered)
        assertEquals(64, g.matched)
        assertTrue(g.confidence > 0.8f)
    }

    @Test
    fun tooFewTiles() {
        val r = detector.detect(lattice(2, 3))
        assertEquals(NoBoardReason.NO_TILES, (r as GridResult.Failed).reason)
    }

    @Test
    fun tilesWithoutRegularSpacing() {
        val scattered = List(30) { TileRect((it * 97) % 600, (it * 211) % 1400, (it * 97) % 600 + 60, (it * 211) % 1400 + 60) }
        assertTrue(detector.detect(scattered) is GridResult.Failed)
    }

    @Test
    fun cellsLookUpInRowOrder() {
        val g = found(lattice(3, 4))
        assertEquals(12, g.tiles.size)
        assertNotNull(g.tiles[3])
        assertEquals(20 + 3 * 66, g.tiles[3]!!.left)
        assertNull(runCatching { g.geometry.tileRect(3, 0) }.getOrNull())
    }
}
