package com.meowdoku.auto.preview

import com.meowdoku.auto.recognition.BoardDetection
import com.meowdoku.auto.recognition.CellType
import com.meowdoku.auto.solver.LogicSolver
import com.meowdoku.auto.solver.SolveResult

class SolutionFormatter(
    private val solver: LogicSolver = LogicSolver()
) {
    fun format(detection: BoardDetection): String {
        return when (val result = solver.analyze(detection.toState())) {
            is SolveResult.Solved -> {
                val cats = result.cats.sortedWith(compareBy({ it.row }, { it.column }))
                val existing = detection.cells
                    .filter { it.type == CellType.CAT }
                    .map { it.row to it.column }
                    .toSet()
                val xToMark = linkedSetOf<Pair<Int, Int>>()

                for (cat in cats) {
                    for (dr in -1..1) {
                        for (dc in -1..1) {
                            if (dr == 0 && dc == 0) continue
                            val row = cat.row + dr
                            val column = cat.column + dc
                            if (row in 0 until detection.rows &&
                                column in 0 until detection.columns &&
                                detection.cell(row, column).type == CellType.EMPTY
                            ) {
                                xToMark.add(row to column)
                            }
                        }
                    }
                }

                buildString {
                    appendLine("SOLUÇÃO ÚNICA (${result.nodes} nós)")
                    appendLine("GATOS (${cats.size}):")
                    cats.forEach { cat ->
                        val position = cat.row to cat.column
                        appendLine("Linha ${cat.row + 1}, coluna ${cat.column + 1}" +
                            if (position in existing) " — já reconhecido" else " — colocar gato")
                    }
                    appendLine()
                    appendLine("X A MARCAR (${xToMark.size} casas):")
                    if (xToMark.isEmpty()) appendLine("Nenhuma")
                    else xToMark.sortedWith(compareBy({ it.first }, { it.second }))
                        .forEach { (row, column) ->
                            appendLine("Linha ${row + 1}, coluna ${column + 1}")
                        }
                    appendLine()
                    appendLine("X já reconhecidos: ${detection.count(CellType.X)}")
                }
            }
            is SolveResult.MultipleSolutions ->
                "MAIS DE UMA SOLUÇÃO. O tabuleiro precisa ser conferido."
            is SolveResult.Unsolvable ->
                "SEM SOLUÇÃO: ${result.reason}"
            is SolveResult.InvalidInput ->
                "TABULEIRO INVÁLIDO:\n${result.problems.joinToString("\n")}"
            is SolveResult.SearchLimit ->
                "LIMITE DE BUSCA ATINGIDO (${result.nodes} nós)."
        }
    }
}
