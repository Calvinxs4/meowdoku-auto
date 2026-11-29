package com.meowdoku.auto.overlay

/** Interface flutuante exibida sobre outros apps. */
interface OverlayController {
    val isShowing: Boolean

    /** Retorna false se a janela não pôde ser criada. */
    fun show(): Boolean

    /** Seguro chamar mais de uma vez. */
    fun hide()

    /** Reposiciona a janela após rotação ou mudança de tela. */
    fun onScreenChanged()
}
