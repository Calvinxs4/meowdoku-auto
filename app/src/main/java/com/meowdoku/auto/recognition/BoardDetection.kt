package com.meowdoku.auto.recognition

/**
 * Uma casa do tabuleiro.
 *
 * @property confidence nota heurística de 0 a 1 (não é uma probabilidade). UNKNOWN tem 0.
 * @property region número da região de cor, ou -1 quando a casa não foi vista.
 * @property whiteRatio fração do interior da casa com pixels brancos.
 * @property darkRatio fração do interior da casa com pixels escuros.
 * @property note motivo, quando a casa é UNKNOWN.
 */
data class BoardCell(
    val row: Int,
    val column: Int,
    val type: CellType,
    val confidence: Float,
    val region: Int,
    val whiteRatio: Float = 0f,
    val darkRatio: Float = 0f,
    val note: String? = null,
)

/** Forma simples do tabuleiro, para um futuro solucionador. Índices começam em zero. */
data class BoardState(
    val rows: Int,
    val columns: Int,
    val regions: List<List<Int>>,
    val cells: List<List<CellType>>,
) {
    val regionCount: Int get() = (regions.flatten().maxOrNull() ?: -1) + 1

    /** Verdadeiro se alguma casa não foi reconhecida; um solucionador não deve confiar nele. */
    val hasUnknown: Boolean
        get() = cells.any { row -> row.any { it == CellType.UNKNOWN } } ||
            regions.any { row -> row.any { it < 0 } }
}

/**
 * Tabuleiro reconhecido.
 *
 * @property regionCount quantidade de regiões de cor encontradas.
 * @property geometryConfidence quão completa e regular é a grade encontrada.
 * @property confidence [geometryConfidence] vezes a média da confiança das casas (UNKNOWN conta 0),
 * reduzida quando há sinais de linha ou coluna coberta.
 * @property issues avisos de diagnóstico; não impedem o resultado.
 */
class BoardDetection(
    val geometry: BoardGeometry,
    val cells: List<BoardCell>,
    val regionCount: Int,
    val geometryConfidence: Float,
    val confidence: Float,
    val issues: List<String>,
) {
    val rows: Int get() = geometry.rows
    val columns: Int get() = geometry.columns
    val boardBounds: BoardBounds get() = geometry.bounds

    init {
        require(cells.size == rows * columns) { "Quantidade de casas não corresponde à grade" }
        cells.forEachIndexed { i, cell ->
            require(cell.row == i / columns && cell.column == i % columns) {
                "Casas devem estar em ordem de linha"
            }
        }
    }

    fun cell(row: Int, column: Int): BoardCell {
        require(row in 0 until rows && column in 0 until columns) { "Casa fora da grade" }
        return cells[row * columns + column]
    }

    fun count(type: CellType): Int = cells.count { it.type == type }

    fun toState(): BoardState = BoardState(
        rows,
        columns,
        List(rows) { r -> List(columns) { c -> cell(r, c).region } },
        List(rows) { r -> List(columns) { c -> cell(r, c).type } },
    )
}

enum class NoBoardReason {
    IMAGE_TOO_SMALL,

    /** Elementos demais para ser uma tela de jogo (ruído). */
    TOO_NOISY,

    /** Poucas peças coloridas do mesmo tamanho. */
    NO_TILES,

    /** Há peças, mas elas não formam uma grade regular. */
    NO_GRID,
}

sealed interface RecognitionResult {
    data class Board(val detection: BoardDetection) : RecognitionResult
    data class NoBoard(val reason: NoBoardReason) : RecognitionResult
}
