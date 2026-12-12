package com.meowdoku.auto.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CellAndRegionTest {

    private val classifier = CellClassifier()
    private val mapper = RegionMapper()

    private val color = 0xFF88D488.toInt()
    private val tile = CellRect(0, 0, 64, 64)

    /** Peça de 64 px com o desenho do teste. */
    private fun draw(color: Int = this.color, block: TestCanvas.() -> Unit = {}): PixelGrid {
        val c = TestCanvas(64, 64, TestImages.WHITE)
        c.rect(0, 0, 64, 64, color)
        c.rect(19, 19, 26, 26, 0xFF96E096.toInt()) // ícone tom sobre tom
        c.block()
        return c.grid()
    }

    private fun x(c: TestCanvas) {
        c.line(13.0, 13.0, 51.0, 51.0, 8.0, TestImages.WHITE)
        c.line(51.0, 13.0, 13.0, 51.0, 8.0, TestImages.WHITE)
    }

    private fun cat(c: TestCanvas) {
        c.disc(32.0, 32.0, 17.0, 0xFF1E1E24.toInt())
        c.disc(32.0, 37.0, 8.0, TestImages.WHITE)
    }

    @Test
    fun emptyTileWithDecorativeIcon() {
        val r = classifier.classify(draw(), tile)
        assertEquals(CellType.EMPTY, r.type)
        assertTrue(r.confidence > 0.95f)
    }

    @Test
    fun xTile() {
        val r = classifier.classify(draw { x(this) }, tile)
        assertEquals(CellType.X, r.type)
        assertTrue("confiança ${r.confidence}", r.confidence > 0.8f)
    }

    @Test
    fun catTile() {
        val r = classifier.classify(draw { cat(this) }, tile)
        assertEquals(CellType.CAT, r.type)
        assertTrue(r.darkRatio > 0.15f && r.whiteRatio > 0.03f)
    }

    @Test
    fun classificationDoesNotDependOnTheRegionColor() {
        for (c in SyntheticBoards.PALETTE) {
            assertEquals(CellType.EMPTY, classifier.classify(draw(c), tile).type)
            assertEquals(CellType.X, classifier.classify(draw(c) { x(this) }, tile).type)
            assertEquals(CellType.CAT, classifier.classify(draw(c) { cat(this) }, tile).type)
        }
    }

    @Test
    fun whiteGlowThatIsNotAnXIsUnknown() {
        val r = classifier.classify(draw { disc(32.0, 32.0, 14.0, TestImages.WHITE) }, tile)
        assertEquals(CellType.UNKNOWN, r.type)
        assertEquals(0f, r.confidence, 0f)
        assertNotNull(r.note)
    }

    @Test
    fun whiteBandOnlyOnOneSideIsUnknown() {
        assertEquals(CellType.UNKNOWN, classifier.classify(draw { rect(10, 10, 44, 14, TestImages.WHITE) }, tile).type)
    }

    @Test
    fun darkWithoutWhiteIsUnknown() {
        val r = classifier.classify(draw { disc(32.0, 32.0, 20.0, 0xFF1E1E24.toInt()) }, tile)
        assertEquals(CellType.UNKNOWN, r.type)
    }

    @Test
    fun smallAmountOfWhiteIsUnknownNotEmpty() {
        val r = classifier.classify(draw { rect(28, 28, 6, 6, TestImages.WHITE) }, tile)
        assertEquals(CellType.UNKNOWN, r.type)
    }

    @Test
    fun tileOutsideTheImageIsUnknown() {
        val r = classifier.classify(draw(), CellRect(60, 60, 124, 124))
        assertEquals(CellType.UNKNOWN, r.type)
        assertEquals(CellType.UNKNOWN, classifier.classify(draw(), CellRect(0, 0, 4, 4)).type)
    }

    @Test
    fun baseColorIgnoresMarksAndIcons() {
        for (block in listOf<TestCanvas.() -> Unit>({}, { x(this) }, { cat(this) })) {
            assertEquals(color, mapper.baseColor(draw(block = block), tile))
        }
    }

    @Test
    fun baseColorOfTinyOrOutsideTileIsNull() {
        assertNull(mapper.baseColor(draw(), CellRect(0, 0, 6, 6)))
        assertNull(mapper.baseColor(draw(), CellRect(500, 500, 564, 564)))
    }

    @Test
    fun clusteringMergesCloseColorsAndSeparatesDistantOnes() {
        val a = 0xFF88D488.toInt()
        val nearA = 0xFF8AD08A.toInt()
        val b = 0xFFA8C8E8.toInt()
        val map = mapper.cluster(listOf(a, b, nearA, null, b, a))
        assertEquals(listOf(0, 1, 0, -1, 1, 0), map.ids.toList())
        assertEquals(2, map.count)
    }

    @Test
    fun clusterNumbersFollowFirstAppearance() {
        val map = mapper.cluster(listOf(SyntheticBoards.PALETTE[3], SyntheticBoards.PALETTE[1], SyntheticBoards.PALETTE[3]))
        assertEquals(listOf(0, 1, 0), map.ids.toList())
    }

    @Test
    fun allPaletteColorsAreDistinctRegions() {
        val map = mapper.cluster(SyntheticBoards.PALETTE.toList())
        assertEquals(SyntheticBoards.PALETTE.size, map.count)
        assertTrue(map.minCenterDistance()!! > 60.0)
    }

    @Test
    fun tooCloseColorsAreMergedAndNoColorsGiveNoRegions() {
        assertEquals(1, mapper.cluster(listOf(0xFF808080.toInt(), 0xFF8A8A8A.toInt())).count)
        val none = mapper.cluster(listOf(null, null))
        assertEquals(0, none.count)
        assertNull(none.minCenterDistance())
    }
}
