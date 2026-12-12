package com.meowdoku.auto.automation.modules

/**
 * Reconhece o tabuleiro em uma captura de tela.
 *
 * Implementação atual: `recognition.BitmapBoardDetector` ([F] = Bitmap, [B] = BoardDetection).
 * Para saber por que nada foi reconhecido, use `recognize`, que devolve o motivo.
 */
interface BoardDetector<F, B> {
    /** Retorna null quando nenhum tabuleiro é reconhecido com segurança. */
    fun detect(frame: F): B?
}
