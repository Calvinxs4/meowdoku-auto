package com.meowdoku.auto.recognition

/**
 * Imagem em pixels ARGB, independente de classes do Android para ser testável na JVM.
 * O vetor recebido não deve ser alterado depois de criada a imagem.
 */
class PixelGrid(val width: Int, val height: Int, private val argb: IntArray) {

    init {
        require(width > 0 && height > 0) { "Imagem vazia" }
        require(argb.size == width * height) { "Tamanho do vetor não corresponde à imagem" }
    }

    fun argb(x: Int, y: Int): Int = argb[y * width + x]

    fun contains(x: Int, y: Int): Boolean = x in 0 until width && y in 0 until height

    /** Cópia dos pixels, em ordem de linha. */
    fun copyPixels(): IntArray = argb.copyOf()
}
