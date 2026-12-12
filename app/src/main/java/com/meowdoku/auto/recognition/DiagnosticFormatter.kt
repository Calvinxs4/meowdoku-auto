package com.meowdoku.auto.recognition

import java.util.Locale

/** Texto de diagnóstico do reconhecimento. */
object DiagnosticFormatter {

    fun format(result: RecognitionResult): String = when (result) {
        is RecognitionResult.NoBoard ->
            "Nenhum tabuleiro reconhecido.\nMotivo: ${describe(result.reason)}"
        is RecognitionResult.Board -> format(result.detection)
    }

    fun format(d: BoardDetection): String = buildString {
        val b = d.boardBounds
        appendLine("Grade: ${d.rows} linhas × ${d.columns} colunas · ${d.regionCount} regiões de cor")
        appendLine("Área: (${b.left}, ${b.top}) a (${b.right}, ${b.bottom}) — ${b.width} × ${b.height} px")
        appendLine("Confiança da grade: ${percent(d.geometryConfidence)} · total: ${percent(d.confidence)}")
        appendLine(
            "GATO ${d.count(CellType.CAT)} · X ${d.count(CellType.X)} · " +
                "VAZIA ${d.count(CellType.EMPTY)} · UNKNOWN ${d.count(CellType.UNKNOWN)}",
        )
        appendLine()
        appendLine("Conteúdo (G gato, X marca, . vazia, ? desconhecida):")
        for (row in 0 until d.rows) {
            appendLine((0 until d.columns).joinToString(" ") { symbol(d.cell(row, it).type).toString() })
        }
        appendLine()
        appendLine("Regiões de cor (uma letra por região, · se não vista):")
        for (row in 0 until d.rows) {
            appendLine((0 until d.columns).joinToString(" ") { regionLetter(d.cell(row, it).region).toString() })
        }
        val unknown = d.cells.filter { it.type == CellType.UNKNOWN }
        if (unknown.isNotEmpty()) {
            appendLine()
            appendLine("Casas UNKNOWN (linha, coluna):")
            unknown.take(MAX_LISTED).forEach {
                appendLine("  (${it.row + 1}, ${it.column + 1})  ${it.note ?: "sem motivo registrado"}")
            }
            if (unknown.size > MAX_LISTED) appendLine("  … e mais ${unknown.size - MAX_LISTED}")
        }
        if (d.issues.isNotEmpty()) {
            appendLine()
            appendLine("Avisos:")
            d.issues.forEach { appendLine("• $it") }
        }
    }.trimEnd()

    fun symbol(type: CellType): Char = when (type) {
        CellType.CAT -> 'G'
        CellType.X -> 'X'
        CellType.EMPTY -> '.'
        CellType.UNKNOWN -> '?'
    }

    fun regionLetter(region: Int): Char = if (region < 0) '·' else 'A' + (region % 26)

    private fun describe(reason: NoBoardReason): String = when (reason) {
        NoBoardReason.IMAGE_TOO_SMALL -> "imagem pequena demais"
        NoBoardReason.TOO_NOISY -> "elementos demais para uma tela de jogo"
        NoBoardReason.NO_TILES -> "poucas peças coloridas do mesmo tamanho"
        NoBoardReason.NO_GRID -> "as peças encontradas não formam uma grade regular"
    }

    private fun percent(value: Float): String = String.format(Locale.ROOT, "%.0f%%", value * 100f)

    private const val MAX_LISTED = 30
}
