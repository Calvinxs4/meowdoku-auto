package com.meowdoku.auto.automation.modules

/**
 * Reconhece o tabuleiro em uma captura de tela.
 *
 * TODO(Fase 2): definir os tipos [F] (captura) e [B] (tabuleiro) a partir de
 * capturas reais do jogo e implementar.
 */
interface BoardDetector<F, B> {
    /** Retorna null quando nenhum tabuleiro é reconhecido com segurança. */
    fun detect(frame: F): B?
}
