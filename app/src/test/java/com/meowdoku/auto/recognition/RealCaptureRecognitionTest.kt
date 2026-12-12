package com.meowdoku.auto.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Capturas reais do Meowdoku (nível 56 em 10×10 e nível 57 em 9×9), reduzidas para 720 px de
 * largura, como a captura do app. O gabarito foi escrito à mão a partir das imagens.
 */
class RealCaptureRecognitionTest {

    private fun check(name: String): BoardDetection {
        val detection = Reference.recognize(TestImages.load(name))
        val diff = Reference.differences(detection, Truth.load(name))
        assertTrue("$name: ${diff.joinToString("; ")}\n${DiagnosticFormatter.format(detection)}", diff.isEmpty())
        return detection
    }

    @Test
    fun emptyBoard10x10() {
        val d = check("level56_empty")
        assertEquals(100, d.count(CellType.EMPTY))
        assertTrue("confiança ${d.confidence}", d.confidence >= 0.95f)
        assertTrue("avisos: ${d.issues}", d.issues.isEmpty())
    }

    @Test
    fun partialBoardWithCatsAndMarks() {
        val d = check("level56_partial")
        assertEquals(4, d.count(CellType.CAT))
        assertEquals(62, d.count(CellType.X))
        assertEquals(34, d.count(CellType.EMPTY))
        assertTrue("confiança ${d.confidence}", d.confidence >= 0.95f)
        assertTrue("avisos: ${d.issues}", d.issues.isEmpty())
    }

    @Test
    fun finishedBoardDuringScoreAnimation() {
        val d = check("level56_solved")
        // O brilho e o "+1440" cobrem 6 peças: elas devem ficar UNKNOWN, nunca ser adivinhadas.
        val unknown = d.cells.filter { it.type == CellType.UNKNOWN }
        assertTrue(unknown.isNotEmpty())
        assertTrue(
            "UNKNOWN fora da área do efeito: ${unknown.map { it.row to it.column }}",
            unknown.all { it.row in 2..4 && it.column in 0..4 },
        )
        assertTrue(unknown.all { it.region == -1 && it.confidence == 0f && it.note != null })
        assertEquals(9, d.count(CellType.CAT)) // o gato da casa (3, 3) está sob o efeito
        // Os gatos vistos respeitam as regras: nenhum aviso de regra violada.
        assertFalse(d.issues.any { it.startsWith("Regra violada") })
    }

    @Test
    fun newBoardWithDifferentSize() {
        val d = check("level57_empty")
        assertEquals(9, d.rows)
        assertEquals(9, d.columns)
        assertEquals(1, d.count(CellType.X))
        assertEquals(CellType.X, d.cell(5, 7).type)
        assertTrue("avisos: ${d.issues}", d.issues.isEmpty())
    }

    @Test
    fun sameBoardGivesSameGeometryAcrossStates() {
        val empty = Reference.recognize(TestImages.load("level56_empty"))
        val partial = Reference.recognize(TestImages.load("level56_partial"))
        val solved = Reference.recognize(TestImages.load("level56_solved"))
        assertEquals(empty.boardBounds, partial.boardBounds)
        assertEquals(empty.boardBounds, solved.boardBounds)
        assertEquals(empty.toState().regions, partial.toState().regions)
    }

    @Test
    fun boardBoundsAreInsideTheImageAndMatchTheTiles() {
        val image = TestImages.load("level56_empty")
        val b = Reference.recognize(image).boardBounds
        assertTrue(b.left in 0..40 && b.top in 480..520 && b.right in 680..720 && b.bottom in 1160..1200)
        assertTrue(b.right <= image.width && b.bottom <= image.height)
    }

    @Test
    fun differentLevelsGiveDifferentSizesAndRegionCounts() {
        val a = Reference.recognize(TestImages.load("level56_empty"))
        val b = Reference.recognize(TestImages.load("level57_empty"))
        assertEquals(10 to 10, a.rows to a.regionCount)
        assertEquals(9 to 9, b.rows to b.regionCount)
    }

    /** Imagens privadas opcionais, fora do repositório. Sem a pasta, o teste é ignorado. */
    @Test
    fun localPrivateReferences() {
        val dir = Reference.localDirectory()
        val images = dir.listFiles { f -> f.extension == "png" && java.io.File(dir, f.nameWithoutExtension + ".txt").exists() }
        assumeTrue("sem imagens locais em ${dir.absolutePath}", !images.isNullOrEmpty())
        for (png in images!!.sortedBy { it.name }) {
            val truth = Truth.parse(java.io.File(dir, png.nameWithoutExtension + ".txt").readText())
            val detection = Reference.recognize(TestImages.fromFile(png))
            val diff = Reference.differences(detection, truth)
            assertTrue("${png.name}: ${diff.joinToString("; ")}", diff.isEmpty())
        }
    }
}
