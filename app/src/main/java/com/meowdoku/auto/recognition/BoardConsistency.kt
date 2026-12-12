package com.meowdoku.auto.recognition

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Confere o resultado com as regras do jogo (um gato por linha, coluna e cor; gatos não se
 * tocam, nem na diagonal). Serve só para diagnóstico: uma violação indica erro de
 * reconhecimento ou jogada errada, e o texto não tenta dizer qual. Não resolve nada.
 */
object BoardConsistency {

    fun check(rows: Int, columns: Int, regionCount: Int, cells: List<BoardCell>): List<String> {
        val issues = ArrayList<String>()
        if (rows == columns && regionCount != rows) {
            issues.add(
                "$regionCount regiões de cor para um tabuleiro $rows × $columns " +
                    "(esperado $rows): região mal agrupada ou linha/coluna coberta",
            )
        }
        val cats = cells.filter { it.type == CellType.CAT }
        if (cats.size > min(rows, columns)) {
            issues.add("Regra violada: ${cats.size} gatos para um tabuleiro $rows × $columns")
        }
        cats.groupBy { it.row }.filter { it.value.size > 1 }.forEach { (row, list) ->
            issues.add("Regra violada: linha ${row + 1} com ${list.size} gatos")
        }
        cats.groupBy { it.column }.filter { it.value.size > 1 }.forEach { (column, list) ->
            issues.add("Regra violada: coluna ${column + 1} com ${list.size} gatos")
        }
        cats.filter { it.region >= 0 }.groupBy { it.region }.filter { it.value.size > 1 }
            .forEach { (region, list) ->
                issues.add("Regra violada: região ${region + 1} com ${list.size} gatos")
            }
        for (i in cats.indices) {
            for (j in i + 1 until cats.size) {
                val a = cats[i]
                val b = cats[j]
                if (max(abs(a.row - b.row), abs(a.column - b.column)) == 1) {
                    issues.add(
                        "Regra violada: gatos se tocam em (${a.row + 1}, ${a.column + 1}) " +
                            "e (${b.row + 1}, ${b.column + 1})",
                    )
                }
            }
        }
        return issues
    }
}
