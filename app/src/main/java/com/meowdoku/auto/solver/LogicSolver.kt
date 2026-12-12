package com.meowdoku.auto.solver

import com.meowdoku.auto.automation.modules.PuzzleSolver
import com.meowdoku.auto.recognition.BoardState
import com.meowdoku.auto.recognition.CellType

/**
 * Regras do solver.
 *
 * @property catsMayTouch quando falso (padrão), dois gatos não podem ocupar casas vizinhas, nem
 * na diagonal. É a regra do jogo que o reconhecimento já verifica em `BoardConsistency`.
 * Desligue só para resolver apenas com as três regras de linha, coluna e região.
 */
data class SolverRules(
    val catsMayTouch: Boolean = false,
    /** Limite de nós da busca; ao passar dele o resultado é SEARCH_LIMIT. */
    val maxNodes: Int = 5_000_000,
)

/**
 * Solver lógico do Meowdoku, em Kotlin puro (sem Android) e determinístico.
 *
 * Regras: exatamente um gato por linha, por coluna e por região de cor; casas X nunca recebem
 * gato; gatos já reconhecidos são obrigatórios; casas UNKNOWN tornam a entrada inválida (o
 * conteúdo delas nunca é presumido).
 *
 * Algoritmo:
 * 1. Valida a entrada (formato, quadrado N×N, regiões 0..N-1 todas presentes, sem UNKNOWN).
 * 2. Posiciona os gatos já existentes; conflito entre eles = entrada inválida.
 * 3. Antes de buscar, rejeita como sem solução qualquer linha, coluna ou região que já não
 *    tenha nenhuma casa possível.
 * 4. Backtracking com a heurística do menor número de candidatos: a cada passo escolhe a
 *    linha, coluna ou região ainda sem gato com menos casas possíveis (zero = poda; um =
 *    jogada forçada) e testa suas casas em ordem crescente. Máscaras de bits guardam o que já
 *    está ocupado.
 * 5. A busca para ao achar a segunda solução, o bastante para separar solução única de
 *    múltiplas. Nunca devolve solução parcial.
 * 6. Se a busca passar de [SolverRules.maxNodes] nós sem terminar, devolve SEARCH_LIMIT em vez
 *    de afirmar "sem solução" ou "solução única" sem prova.
 *
 * Aceita tabuleiros de até [MAX_SIZE] casas de lado.
 */
class LogicSolver(private val rules: SolverRules = SolverRules()) :
    PuzzleSolver<BoardState, List<CatPosition>> {

    /** Devolve a solução somente quando ela é única (SOLVED); caso contrário, null. */
    override fun solve(board: BoardState): List<CatPosition>? =
        (analyze(board) as? SolveResult.Solved)?.cats

    fun analyze(board: BoardState): SolveResult {
        val problems = validate(board)
        if (problems.isNotEmpty()) return SolveResult.InvalidInput(problems)
        return Search(board, rules).run()
    }

    private fun validate(board: BoardState): List<String> {
        val out = ArrayList<String>()
        val n = board.rows
        if (n <= 0 || board.columns <= 0) return listOf("Tabuleiro vazio")
        if (n != board.columns) {
            out.add("Tabuleiro ${n}x${board.columns} não é quadrado: não há um gato por linha e por coluna")
        }
        if (n > MAX_SIZE || board.columns > MAX_SIZE) out.add("Tabuleiro maior que ${MAX_SIZE}x$MAX_SIZE")
        if (board.regions.size != n || board.regions.any { it.size != board.columns }) {
            out.add("Matriz de regiões não corresponde às dimensões")
        }
        if (board.cells.size != n || board.cells.any { it.size != board.columns }) {
            out.add("Matriz de casas não corresponde às dimensões")
        }
        if (out.isNotEmpty()) return out

        for (r in 0 until n) for (c in 0 until board.columns) {
            if (board.cells[r][c] == CellType.UNKNOWN) {
                out.add("Casa (${r + 1}, ${c + 1}) desconhecida; o conteúdo não é presumido")
            }
            if (board.regions[r][c] < 0) out.add("Casa (${r + 1}, ${c + 1}) sem região")
        }
        if (out.isNotEmpty()) return out

        val ids = board.regions.flatten().toSet()
        if (ids.any { it >= n } || ids.size != n) {
            out.add("Há ${ids.size} regiões (ids ${ids.sorted()}); esperado $n, numeradas de 0 a ${n - 1}")
        }
        return out
    }

    private class Search(board: BoardState, private val rules: SolverRules) {
        private val n = board.rows
        private val region = IntArray(n * n) { board.regions[it / n][it % n] }
        private val blockedByX = BooleanArray(n * n) { board.cells[it / n][it % n] == CellType.X }
        private val regionCells: List<List<Int>> = (0 until n).map { id -> (0 until n * n).filter { region[it] == id } }
        private val given = (0 until n * n).filter { board.cells[it / n][it % n] == CellType.CAT }

        private val catColumn = IntArray(n) { -1 } // coluna do gato em cada linha
        private val near = IntArray(n * n) // quantos gatos vizinhos bloqueiam a casa
        private var rowsUsed = 0L
        private var colsUsed = 0L
        private var regionsUsed = 0L
        private var placed = 0
        private var nodes = 0
        private var aborted = false
        private val found = ArrayList<List<CatPosition>>(2)

        fun run(): SolveResult {
            val problems = ArrayList<String>()
            for (p in given) {
                val r = p / n
                val c = p % n
                when {
                    rowsUsed.has(r) -> problems.add("Dois gatos na linha ${r + 1}")
                    colsUsed.has(c) -> problems.add("Dois gatos na coluna ${c + 1}")
                    regionsUsed.has(region[p]) -> problems.add("Dois gatos na região ${region[p]} (casa ${r + 1}, ${c + 1})")
                    !rules.catsMayTouch && near[p] > 0 -> problems.add("Gatos se tocam em (${r + 1}, ${c + 1})")
                    else -> place(r, c)
                }
            }
            if (problems.isNotEmpty()) return SolveResult.InvalidInput(problems)

            val empty = firstUnitWithoutCandidates()
            if (empty != null) return SolveResult.Unsolvable(empty)

            search()
            if (aborted && found.size < 2) return SolveResult.SearchLimit(nodes)
            return when (found.size) {
                0 -> SolveResult.Unsolvable("Busca esgotada sem solução", nodes)
                1 -> SolveResult.Solved(found[0], nodes)
                else -> SolveResult.MultipleSolutions(found[0], found[1], nodes)
            }
        }

        private fun Long.has(i: Int) = (this shr i) and 1L != 0L

        private fun free(r: Int, c: Int): Boolean {
            val p = r * n + c
            return !blockedByX[p] && !rowsUsed.has(r) && !colsUsed.has(c) &&
                !regionsUsed.has(region[p]) && (rules.catsMayTouch || near[p] == 0)
        }

        private fun place(r: Int, c: Int) {
            catColumn[r] = c
            rowsUsed = rowsUsed or (1L shl r)
            colsUsed = colsUsed or (1L shl c)
            regionsUsed = regionsUsed or (1L shl region[r * n + c])
            placed++
            if (!rules.catsMayTouch) touch(r, c, +1)
        }

        private fun unplace(r: Int, c: Int) {
            if (!rules.catsMayTouch) touch(r, c, -1)
            placed--
            regionsUsed = regionsUsed and (1L shl region[r * n + c]).inv()
            colsUsed = colsUsed and (1L shl c).inv()
            rowsUsed = rowsUsed and (1L shl r).inv()
            catColumn[r] = -1
        }

        private fun touch(r: Int, c: Int, delta: Int) {
            for (rr in maxOf(0, r - 1)..minOf(n - 1, r + 1)) {
                for (cc in maxOf(0, c - 1)..minOf(n - 1, c + 1)) near[rr * n + cc] += delta
            }
        }

        /** Conta casas possíveis por unidade: linhas 0..n-1, colunas n..2n-1, regiões 2n..3n-1. */
        private fun countCandidates(): IntArray {
            val count = IntArray(3 * n)
            for (r in 0 until n) for (c in 0 until n) {
                if (free(r, c)) {
                    count[r]++
                    count[n + c]++
                    count[2 * n + region[r * n + c]]++
                }
            }
            return count
        }

        private fun unitUsed(u: Int) = when {
            u < n -> rowsUsed.has(u)
            u < 2 * n -> colsUsed.has(u - n)
            else -> regionsUsed.has(u - 2 * n)
        }

        private fun unitName(u: Int) = when {
            u < n -> "A linha ${u + 1}"
            u < 2 * n -> "A coluna ${u - n + 1}"
            else -> "A região ${u - 2 * n}"
        }

        private fun firstUnitWithoutCandidates(): String? {
            val count = countCandidates()
            for (u in 0 until 3 * n) {
                if (!unitUsed(u) && count[u] == 0) return "${unitName(u)} não tem nenhuma casa possível para o gato"
            }
            return null
        }

        private fun search() {
            if (found.size >= 2 || aborted) return
            if (++nodes > rules.maxNodes) {
                aborted = true
                return
            }
            if (placed == n) {
                found.add((0 until n).map { CatPosition(it, catColumn[it]) })
                return
            }
            val count = countCandidates()
            var best = -1
            for (u in 0 until 3 * n) {
                if (unitUsed(u)) continue
                if (count[u] == 0) return // poda: essa unidade não pode mais receber gato
                if (best < 0 || count[u] < count[best]) best = u
            }
            // best >= 0: com placed < n sobra ao menos uma linha livre
            for (p in cellsOf(best)) {
                tryCell(p / n, p % n)
                if (found.size >= 2 || aborted) return
            }
        }

        /** Casas da unidade, em ordem crescente de índice (linha*n + coluna). */
        private fun cellsOf(u: Int): List<Int> = when {
            u < n -> (0 until n).map { u * n + it }
            u < 2 * n -> (0 until n).map { it * n + (u - n) }
            else -> regionCells[u - 2 * n]
        }

        private fun tryCell(r: Int, c: Int) {
            if (!free(r, c)) return
            place(r, c)
            search()
            unplace(r, c)
        }
    }

    companion object {
        /** Maior lado aceito (as máscaras de bits usam Long). */
        const val MAX_SIZE = 32
    }
}
