package com.meowdoku.auto.automation.modules

/**
 * Calcula a solução de um tabuleiro.
 *
 * Implementação atual: `solver.LogicSolver` ([B] = BoardState, [S] = List<CatPosition>). Para
 * saber por que não houve solução (inválida, impossível, múltiplas), use `LogicSolver.analyze`.
 */
interface PuzzleSolver<B, S> {
    /** Retorna null quando não há uma solução única e segura. */
    fun solve(board: B): S?
}
