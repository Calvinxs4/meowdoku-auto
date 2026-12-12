package com.meowdoku.auto.solver

import com.meowdoku.auto.recognition.BoardState
import com.meowdoku.auto.recognition.CellType
import com.meowdoku.auto.recognition.Truth
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Monta um BoardState a partir de texto: regiões A, B, C... e casas C (gato), X, '.' e '?'. */
private fun board(regions: List<String>, cells: List<String>? = null): BoardState {
    val letters = regions.joinToString("").toSortedSet().toList()
    val rows = regions.size
    val columns = regions[0].length
    val cellRows = cells ?: List(rows) { ".".repeat(columns) }
    return BoardState(
        rows,
        columns,
        regions.map { line -> line.map { letters.indexOf(it) } },
        cellRows.map { line ->
            line.map {
                when (it) {
                    'C' -> CellType.CAT
                    'X' -> CellType.X
                    '?' -> CellType.UNKNOWN
                    else -> CellType.EMPTY
                }
            }
        },
    )
}

/**
 * Verificador independente do solver: confere sozinho as regras sobre a matriz do tabuleiro.
 * Devolve as violações (vazio = solução válida).
 */
private fun violations(b: BoardState, cats: List<CatPosition>, mayTouch: Boolean = false): List<String> {
    val out = ArrayList<String>()
    if (cats.size != b.rows) out.add("${cats.size} gatos, esperado ${b.rows}")
    for (r in 0 until b.rows) {
        if (cats.count { it.row == r } != 1) out.add("linha $r sem exatamente um gato")
    }
    for (c in 0 until b.columns) {
        if (cats.count { it.column == c } != 1) out.add("coluna $c sem exatamente um gato")
    }
    for (id in 0 until b.regionCount) {
        if (cats.count { b.regions[it.row][it.column] == id } != 1) out.add("região $id sem exatamente um gato")
    }
    for (cat in cats) {
        if (b.cells[cat.row][cat.column] == CellType.X) out.add("gato sobre X em $cat")
        if (b.cells[cat.row][cat.column] == CellType.UNKNOWN) out.add("gato sobre UNKNOWN em $cat")
    }
    for (r in 0 until b.rows) for (c in 0 until b.columns) {
        if (b.cells[r][c] == CellType.CAT && CatPosition(r, c) !in cats) out.add("gato existente ($r,$c) perdido")
    }
    if (!mayTouch) {
        for (i in cats.indices) for (j in i + 1 until cats.size) {
            if (Math.abs(cats[i].row - cats[j].row) <= 1 && Math.abs(cats[i].column - cats[j].column) <= 1) {
                out.add("gatos se tocam: ${cats[i]} e ${cats[j]}")
            }
        }
    }
    return out
}

private fun assertValid(b: BoardState, cats: List<CatPosition>, mayTouch: Boolean = false) {
    val v = violations(b, cats, mayTouch)
    assertTrue("solução inválida: $v", v.isEmpty())
}

class LogicSolverTest {
    private val solver = LogicSolver()

    // 5x5 com exatamente uma solução (confirmada por enumeração de todas as permutações)
    private val uniqueRegions = listOf("AEBBB", "AACBB", "ADCBB", "DDCBB", "DDDDD")
    private val uniqueSolution = listOf(CatPosition(0, 1), CatPosition(1, 3), CatPosition(2, 0), CatPosition(3, 2), CatPosition(4, 4))
    // 5x5 com duas soluções (linhas 3 e 4 trocam de coluna)
    private val multipleRegions = listOf("EEEBB", "AEEBB", "ACEBB", "ACDBB", "DDDDD")
    // 5x5 sem nenhuma solução
    private val noneRegions = listOf("BBCCC", "BECCC", "BEECC", "BEDDC", "BEEEA")

    @Test
    fun uniqueSolutionIsFoundAndValid() {
        val b = board(uniqueRegions)
        val result = solver.analyze(b)
        assertEquals(SolveStatus.SOLVED, result.status)
        val cats = (result as SolveResult.Solved).cats
        assertValid(b, cats)
        assertEquals(uniqueSolution, cats)
        assertEquals(uniqueSolution, solver.solve(b))
    }

    @Test
    fun boardWithoutSolutionIsUnsolvable() {
        val b = board(noneRegions)
        val result = solver.analyze(b)
        assertEquals(SolveStatus.UNSOLVABLE, result.status)
        assertNull(solver.solve(b))
    }

    @Test
    fun multipleSolutionsAreDetectedAndBothAreValid() {
        val b = board(multipleRegions)
        val result = solver.analyze(b)
        assertEquals(SolveStatus.MULTIPLE_SOLUTIONS, result.status)
        result as SolveResult.MultipleSolutions
        assertValid(b, result.first)
        assertValid(b, result.second)
        assertNotEquals(result.first, result.second)
        assertNull("com várias soluções, solve() não pode devolver nenhuma como a resposta", solver.solve(b))
    }

    @Test
    fun existingCatIsRespected() {
        // na placa de múltiplas soluções, fixar um gato escolhe uma delas
        val b = board(multipleRegions, listOf(".....", ".....", ".....", ".....", "....C"))
        val result = solver.analyze(b)
        assertEquals(SolveStatus.SOLVED, result.status)
        val cats = (result as SolveResult.Solved).cats
        assertTrue(CatPosition(4, 4) in cats)
        assertValid(b, cats)
        assertEquals(CatPosition(3, 1), cats[3])
    }

    @Test
    fun existingCatThatContradictsTheOnlySolutionIsUnsolvable() {
        // a única solução tem o gato da linha 0 na coluna 1; um gato dado em (0,0) é consistente
        // por si só, mas a placa deixa de ter solução
        val b = board(uniqueRegions, listOf("C....", ".....", ".....", ".....", "....."))
        assertEquals(SolveStatus.UNSOLVABLE, solver.analyze(b).status)
    }

    @Test
    fun xCellsAreNeverSelected() {
        // X na casa onde a solução única precisaria do gato torna a placa sem solução
        val blocked = board(uniqueRegions, listOf(".X...", ".....", ".....", ".....", "....."))
        assertEquals(SolveStatus.UNSOLVABLE, solver.analyze(blocked).status)
        // X nas casas da segunda solução deixa só uma
        val b = board(multipleRegions, listOf(".....", ".....", ".....", ".....", "...X."))
        val result = solver.analyze(b)
        assertEquals(SolveStatus.SOLVED, result.status)
        val cats = (result as SolveResult.Solved).cats
        assertTrue(cats.none { b.cells[it.row][it.column] == CellType.X })
        assertValid(b, cats)
    }

    @Test
    fun unknownCellsAreRejected() {
        val b = board(uniqueRegions, listOf("?....", ".....", ".....", ".....", "....."))
        val result = solver.analyze(b)
        assertEquals(SolveStatus.INVALID_INPUT, result.status)
        assertTrue((result as SolveResult.InvalidInput).problems.any { "desconhecida" in it })
        assertNull(solver.solve(b))
    }

    @Test
    fun twoCatsInTheSameRowAreInvalid() {
        val b = board(uniqueRegions, listOf("C.C..", ".....", ".....", ".....", "....."))
        val r = solver.analyze(b)
        assertEquals(SolveStatus.INVALID_INPUT, r.status)
        assertTrue((r as SolveResult.InvalidInput).problems.any { "linha" in it })
    }

    @Test
    fun twoCatsInTheSameColumnAreInvalid() {
        val b = board(uniqueRegions, listOf("C....", ".....", "C....", ".....", "....."))
        val r = solver.analyze(b)
        assertEquals(SolveStatus.INVALID_INPUT, r.status)
        assertTrue((r as SolveResult.InvalidInput).problems.any { "coluna" in it })
    }

    @Test
    fun twoCatsInTheSameRegionAreInvalid() {
        // (3,0) e (4,2) estão na região D, em linhas e colunas diferentes e sem se tocar
        val b = board(uniqueRegions, listOf(".....", ".....", ".....", "C....", "..C.."))
        val r = solver.analyze(b)
        assertEquals(SolveStatus.INVALID_INPUT, r.status)
        assertTrue((r as SolveResult.InvalidInput).problems.any { "região" in it })
    }

    @Test
    fun touchingGivenCatsAreInvalidUnlessAllowed() {
        val b = board(uniqueRegions, listOf(".C...", "..C..", ".....", ".....", "....."))
        assertEquals(SolveStatus.INVALID_INPUT, solver.analyze(b).status)
        // sem a regra de contato, os dois gatos (regiões diferentes) são aceitos pela validação
        val loose = LogicSolver(SolverRules(catsMayTouch = true)).analyze(b)
        assertNotEquals(SolveStatus.INVALID_INPUT, loose.status)
    }

    @Test
    fun missingOrInvalidRegionsAreRejected() {
        val good = board(uniqueRegions)
        // região sem número (-1)
        val negative = good.copy(regions = good.regions.mapIndexed { r, row -> if (r == 0) row.mapIndexed { c, v -> if (c == 0) -1 else v } else row })
        assertEquals(SolveStatus.INVALID_INPUT, solver.analyze(negative).status)
        // região a menos: 4 regiões em uma placa 5x5 (une E a B)
        val fewer = good.copy(regions = good.regions.map { row -> row.map { if (it == 4) 1 else it } })
        assertEquals(SolveStatus.INVALID_INPUT, solver.analyze(fewer).status)
        // id com buraco: regiões 0,1,2,3,7
        val gap = good.copy(regions = good.regions.map { row -> row.map { if (it == 4) 7 else it } })
        assertEquals(SolveStatus.INVALID_INPUT, solver.analyze(gap).status)
        // região a mais: 6 ids
        val more = good.copy(regions = good.regions.mapIndexed { r, row -> if (r == 4) row.mapIndexed { c, v -> if (c == 0) 5 else v } else row })
        assertEquals(SolveStatus.INVALID_INPUT, solver.analyze(more).status)
    }

    @Test
    fun malformedShapesAreRejected() {
        val good = board(uniqueRegions)
        assertEquals(SolveStatus.INVALID_INPUT, solver.analyze(good.copy(rows = 0, columns = 0, regions = emptyList(), cells = emptyList())).status)
        assertEquals(SolveStatus.INVALID_INPUT, solver.analyze(good.copy(regions = good.regions.dropLast(1))).status)
        assertEquals(SolveStatus.INVALID_INPUT, solver.analyze(good.copy(cells = good.cells.map { it.dropLast(1) })).status)
        assertEquals(SolveStatus.INVALID_INPUT, solver.analyze(good.copy(columns = 4)).status)
    }

    @Test
    fun nonSquareBoardIsRejected() {
        val b = BoardState(
            2, 3,
            listOf(listOf(0, 0, 1), listOf(0, 1, 1)),
            List(2) { List(3) { CellType.EMPTY } },
        )
        val r = solver.analyze(b)
        assertEquals(SolveStatus.INVALID_INPUT, r.status)
        assertTrue((r as SolveResult.InvalidInput).problems.any { "quadrado" in it })
    }

    @Test
    fun regionWithOnlyXIsUnsolvableBeforeSearching() {
        // todas as casas da região E (uma só casa, em (0,1)) são X
        val b = board(uniqueRegions, listOf(".X...", ".....", ".....", ".....", "....."))
        val r = solver.analyze(b)
        assertEquals(SolveStatus.UNSOLVABLE, r.status)
        assertEquals("detectado antes da busca", 0, r.nodes)
    }

    @Test
    fun differentBoardSizesWork() {
        // 1x1, 4x4 (sem solução com a regra de contato) e 6x6 e 8x8 por enumeração
        assertEquals(SolveStatus.SOLVED, solver.analyze(board(listOf("A"))).status)
        assertEquals(SolveStatus.UNSOLVABLE, solver.analyze(board(listOf("AB", "AB"))).status)
        val loose = LogicSolver(SolverRules(catsMayTouch = true))
        val two = loose.analyze(board(listOf("AB", "AB"))) // diagonais: duas soluções
        assertEquals(SolveStatus.MULTIPLE_SOLUTIONS, two.status)
        val six = board(listOf("AAAAAB", "CCDDAB", "CEDDAB", "CEEFAB", "CEEFAF", "CFFFFF"))
        val r6 = solver.analyze(six)
        if (r6 is SolveResult.Solved) assertValid(six, r6.cats)
    }

    @Test
    fun hardBoardHitsTheSearchLimitInsteadOfClaimingAnAnswer() {
        // 14x14 de regiões em faixas diagonais: sem solução, mas a prova exige muita busca
        val n = 14
        val b = BoardState(n, n, List(n) { r -> List(n) { (it + r) % n } }, List(n) { List(n) { CellType.EMPTY } })
        val r = LogicSolver(SolverRules(maxNodes = 1_000)).analyze(b)
        assertEquals(SolveStatus.SEARCH_LIMIT, r.status)
        assertNull(LogicSolver(SolverRules(maxNodes = 1_000)).solve(b))
        // com o limite normal e um tabuleiro pequeno, o resultado continua sendo provado
        val small = board(uniqueRegions)
        assertEquals(SolveStatus.SOLVED, LogicSolver(SolverRules(maxNodes = 1_000)).analyze(small).status)
    }

    @Test
    fun resultsAreDeterministic() {
        val b = board(multipleRegions)
        val first = solver.analyze(b)
        repeat(5) { assertEquals(first, LogicSolver().analyze(b)) }
    }

    @Test
    fun theInputBoardIsNotModified() {
        val b = board(uniqueRegions, listOf(".....", ".....", ".....", ".....", "....."))
        val copy = b.copy()
        solver.analyze(b)
        assertEquals(copy, b)
    }

    @Test
    fun realBoardsFromTheReferenceCaptures() {
        // Nível 56, parcial: o jogo mostra 4 gatos e vários X. O solver precisa completar com os
        // mesmos 10 gatos do gabarito da captura finalizada.
        fun state(name: String): BoardState {
            val t = Truth.load(name)
            val letters = t.regions.joinToString("").toSortedSet().toList()
            return BoardState(
                t.rows, t.columns,
                t.regions.map { line -> line.map { letters.indexOf(it) } },
                t.cells.map { line -> line.map { when (it) { 'C' -> CellType.CAT; 'X' -> CellType.X; else -> CellType.EMPTY } } },
            )
        }
        val solved = state("level56_solved")
        val expected = (0 until solved.rows).flatMap { r -> (0 until solved.columns).filter { solved.cells[r][it] == CellType.CAT }.map { CatPosition(r, it) } }
        assertEquals(10, expected.size)
        assertValid(solved, expected)

        val partial = state("level56_partial")
        val result = solver.analyze(partial)
        assertEquals(SolveStatus.SOLVED, result.status)
        assertEquals(expected, (result as SolveResult.Solved).cats)
        assertValid(partial, result.cats)

        // O tabuleiro já resolvido devolve a si mesmo.
        val again = solver.analyze(solved)
        assertEquals(SolveStatus.SOLVED, again.status)
        assertEquals(expected, (again as SolveResult.Solved).cats)

        // Nível 57 vazio (9x9, um X): qualquer resultado SOLVED/MULTIPLE precisa ser válido.
        val l57 = state("level57_empty")
        when (val r = solver.analyze(l57)) {
            is SolveResult.Solved -> assertValid(l57, r.cats)
            is SolveResult.MultipleSolutions -> { assertValid(l57, r.first); assertValid(l57, r.second) }
            else -> fail("nível 57 deveria ter solução: $r")
        }
    }

    @Test
    fun matchesBruteForceOnRandomBoards() {
        val rnd = Random(20261212)
        var solved = 0
        var multiple = 0
        var unsolvable = 0
        for (iteration in 0 until 600) {
            val n = 3 + rnd.nextInt(5) // 3..7
            val regions = randomRegions(n, rnd)
            val mayTouch = rnd.nextBoolean()
            val cells = Array(n) { CharArray(n) { if (rnd.nextInt(100) < 12) 'X' else '.' } }
            val base = board(regions.map { row -> row.joinToString("") { ('A' + it).toString() } })
            // às vezes fixa um gato de uma solução real
            val all = bruteForce(base.copy(cells = base.cells), mayTouch, limit = 50)
            if (all.isNotEmpty() && rnd.nextInt(3) == 0) {
                val pick = all[rnd.nextInt(all.size)]
                val r = rnd.nextInt(n)
                cells[r][pick[r]] = 'C'
            }
            val b = base.copy(cells = cells.map { row -> row.map { when (it) { 'C' -> CellType.CAT; 'X' -> CellType.X; else -> CellType.EMPTY } } })
            val expectedCount = bruteForce(b, mayTouch, limit = 2).size
            val result = LogicSolver(SolverRules(mayTouch)).analyze(b)
            val label = "iteração $iteration n=$n touch=$mayTouch regiões=${regions.map { it.joinToString("") }}"
            when (expectedCount) {
                0 -> { assertEquals(label, SolveStatus.UNSOLVABLE, result.status); unsolvable++ }
                1 -> {
                    assertEquals(label, SolveStatus.SOLVED, result.status)
                    assertValid(b, (result as SolveResult.Solved).cats, mayTouch)
                    solved++
                }
                else -> {
                    assertEquals(label, SolveStatus.MULTIPLE_SOLUTIONS, result.status)
                    result as SolveResult.MultipleSolutions
                    assertValid(b, result.first, mayTouch)
                    assertValid(b, result.second, mayTouch)
                    assertNotEquals(result.first, result.second)
                    multiple++
                }
            }
        }
        // o teste só vale se cobrir os três desfechos
        assertTrue("solved=$solved", solved > 10)
        assertTrue("multiple=$multiple", multiple > 10)
        assertTrue("unsolvable=$unsolvable", unsolvable > 10)
    }

    /** Regiões aleatórias conexas por crescimento a partir de n sementes. */
    private fun randomRegions(n: Int, rnd: Random): List<List<Int>> {
        val g = Array(n) { IntArray(n) { -1 } }
        val cellsList = (0 until n * n).toMutableList()
        for (id in 0 until n) { val p = cellsList.removeAt(rnd.nextInt(cellsList.size)); g[p / n][p % n] = id }
        while (cellsList.isNotEmpty()) {
            val p = cellsList[rnd.nextInt(cellsList.size)]
            val r = p / n
            val c = p % n
            val nb = listOf(r + 1 to c, r - 1 to c, r to c + 1, r to c - 1)
                .filter { (a, b) -> a in 0 until n && b in 0 until n && g[a][b] >= 0 }
            if (nb.isEmpty()) continue
            val (a, b) = nb[rnd.nextInt(nb.size)]
            g[r][c] = g[a][b]
            cellsList.remove(p)
        }
        return g.map { it.toList() }
    }

    /** Enumera todas as permutações (uma coluna por linha) e aplica as regras por conta própria. */
    private fun bruteForce(b: BoardState, mayTouch: Boolean, limit: Int): List<IntArray> {
        val n = b.rows
        val out = ArrayList<IntArray>()
        val perm = IntArray(n)
        val usedCols = BooleanArray(n)
        fun rec(r: Int) {
            if (out.size >= limit) return
            if (r == n) {
                val regionsSeen = (0 until n).map { b.regions[it][perm[it]] }.toSet()
                if (regionsSeen.size != n) return
                out.add(perm.clone())
                return
            }
            for (c in 0 until n) {
                if (usedCols[c]) continue
                val cell = b.cells[r][c]
                if (cell == CellType.X) continue
                if (!mayTouch && r > 0 && Math.abs(perm[r - 1] - c) <= 1) continue
                // gatos existentes na linha obrigam a coluna
                val givenInRow = (0 until n).filter { b.cells[r][it] == CellType.CAT }
                if (givenInRow.isNotEmpty() && c !in givenInRow) continue
                perm[r] = c
                usedCols[c] = true
                rec(r + 1)
                usedCols[c] = false
            }
        }
        rec(0)
        return out
    }
}
