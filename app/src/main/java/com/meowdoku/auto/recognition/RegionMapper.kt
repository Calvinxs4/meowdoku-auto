package com.meowdoku.auto.recognition

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * @property ids região de cada casa, na ordem recebida (-1 quando a cor não pôde ser medida).
 * @property centers cor média (0xFFRRGGBB) de cada região, na ordem em que apareceram.
 */
class RegionMap(val ids: IntArray, val centers: List<Int>) {
    val count: Int get() = centers.size

    /** Menor distância entre duas cores de região, ou null com menos de duas. */
    fun minCenterDistance(): Double? {
        var best: Double? = null
        for (i in centers.indices) {
            for (j in 0 until i) {
                val d = RegionMapper.distance(centers[i], centers[j])
                if (best == null || d < best) best = d
            }
        }
        return best
    }
}

/**
 * Descobre as regiões de cor. A cor de fundo de cada casa é medida numa faixa junto à borda
 * da peça, onde não há ícone decorativo, X ou gato; depois as casas de cor parecida são
 * agrupadas na mesma região. Não supõe quais cores existem nem quantas.
 */
class RegionMapper(private val config: Config = Config()) {

    data class Config(
        /** Faixa de amostragem, em fração do lado da peça, contada a partir da borda. */
        val bandStart: Double = 0.06,
        val bandEnd: Double = 0.12,
        /** Trecho de cada lado usado, em fração do lado (evita os cantos arredondados). */
        val sideFrom: Double = 0.25,
        val sideTo: Double = 0.75,
        /** Distância RGB máxima entre cores da mesma região. */
        val maxDistance: Double = 40.0,
    )

    /** Mediana, por canal, das amostras junto às quatro bordas. Null se houver poucas. */
    fun baseColor(p: PixelGrid, tile: CellRect): Int? {
        val side = min(tile.width, tile.height)
        if (side < 8) return null
        val lo = max(1, (config.bandStart * side).toInt())
        val hi = max(lo, (config.bandEnd * side).toInt())
        val from = (config.sideFrom * side).toInt()
        val to = max(from + 1, (config.sideTo * side).toInt())

        val reds = ArrayList<Int>()
        val greens = ArrayList<Int>()
        val blues = ArrayList<Int>()
        fun add(x: Int, y: Int) {
            if (!p.contains(x, y)) return
            val c = p.argb(x, y)
            reds.add(c shr 16 and 0xFF)
            greens.add(c shr 8 and 0xFF)
            blues.add(c and 0xFF)
        }
        for (d in lo..hi) {
            for (m in from until to) {
                add(tile.left + m, tile.top + d)
                add(tile.left + m, tile.bottom - 1 - d)
                add(tile.left + d, tile.top + m)
                add(tile.right - 1 - d, tile.top + m)
            }
        }
        if (reds.size < MIN_SAMPLES) return null
        return (0xFF shl 24) or (median(reds) shl 16) or (median(greens) shl 8) or median(blues)
    }

    /** Agrupa as cores; null mantém a casa fora de qualquer região. */
    fun cluster(colors: List<Int?>): RegionMap {
        val centers = ArrayList<Int>()
        val ids = IntArray(colors.size) { -1 }
        colors.forEachIndexed { i, color ->
            if (color == null) return@forEachIndexed
            var nearest = -1
            var nearestDistance = Double.MAX_VALUE
            centers.forEachIndexed { j, center ->
                val d = distance(color, center)
                if (d < nearestDistance) {
                    nearest = j
                    nearestDistance = d
                }
            }
            if (nearest >= 0 && nearestDistance <= config.maxDistance) {
                ids[i] = nearest
            } else {
                centers.add(color)
                ids[i] = centers.size - 1
            }
        }
        return RegionMap(ids, centers)
    }

    private fun median(values: List<Int>): Int = values.sorted()[values.size / 2]

    companion object {
        private const val MIN_SAMPLES = 8

        fun distance(a: Int, b: Int): Double {
            val dr = (a shr 16 and 0xFF) - (b shr 16 and 0xFF)
            val dg = (a shr 8 and 0xFF) - (b shr 8 and 0xFF)
            val db = (a and 0xFF) - (b and 0xFF)
            return sqrt((dr * dr + dg * dg + db * db).toDouble())
        }
    }
}
