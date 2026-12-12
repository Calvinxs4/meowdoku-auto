package com.meowdoku.auto.recognition

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Reconhece o tabuleiro em uma imagem, em quatro passos:
 * peças coloridas → grade → regiões de cor → conteúdo de cada casa.
 *
 * Uma casa não vista ou ambígua vira UNKNOWN; nunca é adivinhada.
 * Trabalho pesado (alguns milhões de operações): chamar fora da thread principal.
 */
class BoardRecognizer(
    private val tileFinder: TileFinder = TileFinder(),
    private val gridDetector: GridDetector = GridDetector(),
    private val regionMapper: RegionMapper = RegionMapper(),
    private val cellClassifier: CellClassifier = CellClassifier(),
) {

    fun recognize(pixels: PixelGrid): RecognitionResult {
        if (pixels.width < MIN_SIDE || pixels.height < MIN_SIDE) {
            return RecognitionResult.NoBoard(NoBoardReason.IMAGE_TOO_SMALL)
        }
        val search = tileFinder.find(pixels)
        if (search.tooNoisy) return RecognitionResult.NoBoard(NoBoardReason.TOO_NOISY)

        val grid = gridDetector.detect(search.tiles)
        if (grid is GridResult.Failed) return RecognitionResult.NoBoard(grid.reason)
        grid as GridResult.Found

        val geometry = grid.geometry
        val rows = geometry.rows
        val columns = geometry.columns
        val rects = List(rows * columns) { geometry.tileRect(it / columns, it % columns) }
        val colors = rects.mapIndexed { i, rect ->
            if (grid.tiles[i] == null) null else regionMapper.baseColor(pixels, rect)
        }
        val regions = regionMapper.cluster(colors)

        val cells = ArrayList<BoardCell>(rows * columns)
        for (i in rects.indices) {
            val row = i / columns
            val column = i % columns
            if (grid.tiles[i] == null) {
                cells.add(
                    BoardCell(row, column, CellType.UNKNOWN, 0f, -1, note = "nenhuma peça vista nesta posição"),
                )
                continue
            }
            val result = cellClassifier.classify(pixels, rects[i])
            cells.add(
                BoardCell(
                    row, column, result.type, result.confidence, regions.ids[i],
                    result.whiteRatio, result.darkRatio, result.note,
                ),
            )
        }

        val issues = ArrayList(grid.notes)
        val unknown = cells.count { it.type == CellType.UNKNOWN }
        if (unknown > 0) issues.add("$unknown de ${cells.size} casas UNKNOWN")
        val closest = regions.minCenterDistance()
        if (closest != null && closest < SIMILAR_REGION_DISTANCE) {
            issues.add("Duas regiões com cores muito parecidas (distância ${closest.roundToInt()})")
        }
        issues.addAll(BoardConsistency.check(rows, columns, regions.count, cells))
        val edge = edgeIssues(pixels, geometry)
        issues.addAll(edge)

        val meanCell = cells.map { it.confidence }.average().toFloat()
        val penalty = if (edge.isEmpty()) 1f else EDGE_PENALTY
        return RecognitionResult.Board(
            BoardDetection(
                geometry, cells, regions.count, grid.confidence,
                grid.confidence * meanCell * penalty, issues,
            ),
        )
    }

    /**
     * Procura tinta logo fora de cada lado da grade. Num tabuleiro inteiro essa faixa é só
     * fundo; tinta ali sugere uma linha ou coluna não detectada (por exemplo, coberta pelo
     * painel flutuante).
     */
    private fun edgeIssues(p: PixelGrid, g: BoardGeometry): List<String> {
        val pitchX = (g.xLines.last() - g.xLines.first()) / g.columns
        val pitchY = (g.yLines.last() - g.yLines.first()) / g.rows
        val x0 = g.xLines.first()
        val x1 = g.xLines.last()
        val y0 = g.yLines.first()
        val y1 = g.yLines.last()
        val sides = listOf(
            "superior" to floatArrayOf(x0, y0 - 0.9f * pitchY, x1, y0 - 0.1f * pitchY),
            "inferior" to floatArrayOf(x0, y1 + 0.1f * pitchY, x1, y1 + 0.9f * pitchY),
            "esquerdo" to floatArrayOf(x0 - 0.9f * pitchX, y0, x0 - 0.1f * pitchX, y1),
            "direito" to floatArrayOf(x1 + 0.1f * pitchX, y0, x1 + 0.9f * pitchX, y1),
        )
        val result = ArrayList<String>()
        for ((name, box) in sides) {
            val left = max(0, box[0].roundToInt())
            val top = max(0, box[1].roundToInt())
            val right = min(p.width, box[2].roundToInt())
            val bottom = min(p.height, box[3].roundToInt())
            if (right - left < 3 || bottom - top < 3) continue
            var ink = 0
            for (y in top until bottom) {
                for (x in left until right) if (tileFinder.isInk(p.argb(x, y))) ink++
            }
            if (ink.toFloat() / ((right - left) * (bottom - top)) > EDGE_INK_LIMIT) {
                result.add(
                    "Conteúdo colorido junto ao lado $name da grade: linha ou coluna pode estar " +
                        "coberta (painel flutuante?) e não ter sido detectada",
                )
            }
        }
        return result
    }

    private companion object {
        const val MIN_SIDE = 64
        /** Regiões se juntam abaixo de 40; abaixo de 60 já há risco de confusão. */
        const val SIMILAR_REGION_DISTANCE = 60.0
        const val EDGE_INK_LIMIT = 0.2f
        const val EDGE_PENALTY = 0.6f
    }
}
