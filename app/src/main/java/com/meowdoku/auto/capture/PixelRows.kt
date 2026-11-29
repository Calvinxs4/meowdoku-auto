package com.meowdoku.auto.capture

import java.nio.ByteBuffer

/** Remove o preenchimento que o Android pode colocar no fim de cada linha da imagem. */
object PixelRows {

    /**
     * Copia [rows] linhas de [rowBytes] bytes úteis. A última linha de [source] pode vir
     * sem preenchimento. [target] fica pronto para leitura.
     */
    fun copy(source: ByteBuffer, rowStride: Int, rowBytes: Int, rows: Int, target: ByteBuffer) {
        require(rowStride >= rowBytes) { "rowStride menor que a linha" }
        val view = source.duplicate()
        target.clear()
        for (row in 0 until rows) {
            val start = row * rowStride
            view.limit(start + rowBytes)
            view.position(start)
            target.put(view)
        }
        target.flip()
    }
}
