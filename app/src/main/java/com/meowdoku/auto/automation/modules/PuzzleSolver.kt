package com.meowdoku.auto.automation.modules

/**
 * Calcula a solução de um tabuleiro.
 *
 * TODO(Fase 2): modelar [B] e [S] conforme as regras confirmadas do jogo.
 */
interface PuzzleSolver<B, S> {
    /** Retorna null quando não há solução. */
    fun solve(board: B): S?
}
