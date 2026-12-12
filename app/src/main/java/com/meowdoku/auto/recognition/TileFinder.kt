package com.meowdoku.auto.recognition

import kotlin.math.max
import kotlin.math.roundToInt

/** Retângulo de uma peça candidata; [right] e [bottom] são exclusivos. */
data class TileRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

class TileSearch(val tiles: List<TileRect>, val tooNoisy: Boolean)

/**
 * Acha peças coloridas: grupos conexos de pixels "com tinta" (algum canal abaixo de
 * [Config.inkMaxChannel]) cujo retângulo é quase quadrado. As peças são separadas por um
 * espaço branco, então cada uma vira um grupo próprio, mesmo com X ou gato por cima.
 *
 * Supõe espaço claro entre as peças, como no tema do jogo observado nas capturas de teste.
 */
class TileFinder(private val config: Config = Config()) {

    data class Config(
        /** Pixel com algum canal abaixo disto conta como tinta. O fundo e o espaço são mais claros. */
        val inkMaxChannel: Int = 225,
        /** Menor e maior lado aceitos, em fração da largura da imagem. */
        val minTileFraction: Double = 0.02,
        val maxTileFraction: Double = 0.30,
        val minAspect: Double = 0.75,
        val maxAspect: Double = 1.33,
        /** Acima disto a imagem é tratada como ruído. */
        val maxCandidates: Int = 3000,
    )

    fun isInk(argb: Int): Boolean {
        val limit = config.inkMaxChannel
        return (argb shr 16 and 0xFF) < limit || (argb shr 8 and 0xFF) < limit || (argb and 0xFF) < limit
    }

    fun find(p: PixelGrid): TileSearch {
        val w = p.width
        val h = p.height
        val minSide = max(8, (w * config.minTileFraction).roundToInt())
        val maxSide = (w * config.maxTileFraction).roundToInt()
        val visited = BooleanArray(w * h)
        val stack = IntArray(w * h)
        val tiles = ArrayList<TileRect>()

        for (startY in 0 until h) {
            for (startX in 0 until w) {
                val start = startY * w + startX
                if (visited[start]) continue
                if (!isInk(p.argb(startX, startY))) {
                    visited[start] = true
                    continue
                }
                var sp = 0
                stack[sp++] = start
                visited[start] = true
                var minX = startX
                var maxX = startX
                var minY = startY
                var maxY = startY
                while (sp > 0) {
                    val cur = stack[--sp]
                    val cx = cur % w
                    val cy = cur / w
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy
                    if (cx > 0 && !visited[cur - 1] && isInk(p.argb(cx - 1, cy))) {
                        visited[cur - 1] = true; stack[sp++] = cur - 1
                    }
                    if (cx < w - 1 && !visited[cur + 1] && isInk(p.argb(cx + 1, cy))) {
                        visited[cur + 1] = true; stack[sp++] = cur + 1
                    }
                    if (cy > 0 && !visited[cur - w] && isInk(p.argb(cx, cy - 1))) {
                        visited[cur - w] = true; stack[sp++] = cur - w
                    }
                    if (cy < h - 1 && !visited[cur + w] && isInk(p.argb(cx, cy + 1))) {
                        visited[cur + w] = true; stack[sp++] = cur + w
                    }
                }
                val bw = maxX - minX + 1
                val bh = maxY - minY + 1
                val aspect = bw.toDouble() / bh
                if (bw in minSide..maxSide && bh in minSide..maxSide &&
                    aspect >= config.minAspect && aspect <= config.maxAspect
                ) {
                    tiles.add(TileRect(minX, minY, maxX + 1, maxY + 1))
                    if (tiles.size > config.maxCandidates) return TileSearch(tiles, true)
                }
            }
        }
        return TileSearch(tiles, false)
    }
}
