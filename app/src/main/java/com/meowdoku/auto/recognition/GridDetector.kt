package com.meowdoku.auto.recognition

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

sealed interface GridResult {
    /**
     * @property tiles uma entrada por casa, em ordem de linha; null onde nenhuma peça foi vista.
     * @property matched quantidade de casas com peça vista.
     */
    class Found(
        val geometry: BoardGeometry,
        val tiles: List<TileRect?>,
        val matched: Int,
        val confidence: Float,
        val notes: List<String>,
    ) : GridResult

    class Failed(val reason: NoBoardReason) : GridResult
}

/**
 * Monta a grade a partir das peças candidatas, sem supor posição, tamanho nem número de casas.
 *
 * 1. Fica com as peças de tamanho parecido ao mais comum (descarta letras, ícones, botões).
 * 2. Em cada eixo, agrupa os centros e procura a maior sequência regular de grupos, aceitando
 *    um grupo faltando entre dois. Objetos fora do padrão (um botão do mesmo tamanho, por
 *    exemplo) não entram na sequência.
 * 3. Repete as duas direções para remover peças perdidas, ajusta origem e passo por mínimos
 *    quadrados e associa cada peça a uma casa.
 *
 * Casas sem peça (cobertas por um painel, efeito ou animação) continuam na grade como null.
 */
class GridDetector(private val config: Config = Config()) {

    data class Config(
        /** Tolerância de tamanho das peças em relação à mais comum. */
        val sizeTolerance: Double = 0.12,
        val minCells: Int = 3,
        val maxCells: Int = 24,
        /** Um grupo só vale se tiver ao menos esta fração do maior grupo (e 2 peças). */
        val minGroupFraction: Double = 0.3,
        /** Desvio aceito, em passos, entre a distância de dois grupos e um múltiplo inteiro do passo. */
        val chainTolerance: Double = 0.2,
        /** Distância máxima de uma peça ao centro da casa, em fração do passo. */
        val latticeTolerance: Double = 0.3,
    )

    private class Group(var sum: Double, var count: Int, var last: Double)

    private class Entry(val center: Double, val count: Int)

    private class AxisFit(
        val origin: Double,
        val pitch: Double,
        val count: Int,
        val residual: Double,
        private val tolerance: Double,
    ) {
        fun indexOf(value: Double): Int? {
            val index = ((value - origin) / pitch).roundToInt()
            if (index !in 0 until count) return null
            return if (abs(value - center(index)) <= tolerance * pitch) index else null
        }

        fun center(index: Int): Double = origin + index * pitch
    }

    fun detect(candidates: List<TileRect>): GridResult {
        if (candidates.size < config.minCells * config.minCells) {
            return GridResult.Failed(NoBoardReason.NO_TILES)
        }
        val cluster = dominantSizeCluster(candidates) ?: return GridResult.Failed(NoBoardReason.NO_GRID)
        val tileW = median(cluster.map { it.width })
        val tileH = median(cluster.map { it.height })

        var current = cluster
        var rowFit: AxisFit? = null
        var colFit: AxisFit? = null
        repeat(3) {
            val rf = fitAxis(current.map { it.centerY.toDouble() }, tileH)
                ?: return GridResult.Failed(NoBoardReason.NO_GRID)
            current = current.filter { rf.indexOf(it.centerY.toDouble()) != null }
            val cf = fitAxis(current.map { it.centerX.toDouble() }, tileW)
                ?: return GridResult.Failed(NoBoardReason.NO_GRID)
            current = current.filter { cf.indexOf(it.centerX.toDouble()) != null }
            rowFit = rf
            colFit = cf
        }
        val rows = rowFit ?: return GridResult.Failed(NoBoardReason.NO_GRID)
        val cols = colFit ?: return GridResult.Failed(NoBoardReason.NO_GRID)

        val matched = arrayOfNulls<TileRect>(rows.count * cols.count)
        val offsets = DoubleArray(matched.size) { Double.MAX_VALUE }
        for (tile in current) {
            val r = rows.indexOf(tile.centerY.toDouble()) ?: continue
            val c = cols.indexOf(tile.centerX.toDouble()) ?: continue
            val offset = abs(tile.centerY - rows.center(r)) + abs(tile.centerX - cols.center(c))
            val slot = r * cols.count + c
            if (offset < offsets[slot]) {
                offsets[slot] = offset
                matched[slot] = tile
            }
        }
        val matchedCount = matched.count { it != null }
        if (rows.count < config.minCells || cols.count < config.minCells ||
            matchedCount < config.minCells * config.minCells
        ) {
            return GridResult.Failed(NoBoardReason.NO_GRID)
        }

        val geometry = BoardGeometry(
            List(cols.count + 1) { (cols.origin + (it - 0.5) * cols.pitch).toFloat() },
            List(rows.count + 1) { (rows.origin + (it - 0.5) * rows.pitch).toFloat() },
            tileW.toFloat(),
            tileH.toFloat(),
        )

        val total = rows.count * cols.count
        val coverage = matchedCount.toFloat() / total
        val residual = max(rows.residual / rows.pitch, cols.residual / cols.pitch)
        val regularity = (1.0 - min(1.0, residual / 0.25)).toFloat()
        val aspect = abs(cols.pitch - rows.pitch) / max(cols.pitch, rows.pitch)
        val confidence = coverage * regularity * (1.0 - min(1.0, aspect)).toFloat()

        val notes = buildList {
            if (matchedCount < total) {
                add("${total - matchedCount} de $total casas sem peça visível (cobertas ou animadas)")
            }
            if (aspect > 0.1) add("Passos diferentes nas duas direções (${(aspect * 100).roundToInt()}%)")
            if (rows.count != cols.count) add("Tabuleiro não quadrado: ${rows.count} × ${cols.count}")
        }
        return GridResult.Found(geometry, matched.toList(), matchedCount, confidence, notes)
    }

    /** Peças de tamanho parecido ao mais frequente entre as candidatas. */
    private fun dominantSizeCluster(candidates: List<TileRect>): List<TileRect>? {
        var best: List<TileRect>? = null
        for (a in candidates) {
            val similar = candidates.filter { b ->
                abs(b.width - a.width) <= config.sizeTolerance * a.width &&
                    abs(b.height - a.height) <= config.sizeTolerance * a.height
            }
            if (best == null || similar.size > best.size) best = similar
        }
        val result = best ?: return null
        return if (result.size >= config.minCells * config.minCells) result else null
    }

    private fun fitAxis(values: List<Double>, size: Double): AxisFit? {
        if (values.isEmpty()) return null
        val groups = ArrayList<Group>()
        for (v in values.sorted()) {
            val g = groups.lastOrNull()
            if (g != null && v - g.last <= 0.5 * size) {
                g.sum += v
                g.count++
                g.last = v
            } else {
                groups.add(Group(v, 1, v))
            }
        }
        val maxCount = groups.maxOf { it.count }
        val minCount = max(2, ceil(config.minGroupFraction * maxCount).toInt())
        val kept = groups.filter { it.count >= minCount }.map { Entry(it.sum / it.count, it.count) }
        if (kept.size < config.minCells) return null

        val adjacent = kept.zipWithNext { a, b -> b.center - a.center }
            .filter { it >= 0.9 * size && it <= 1.6 * size }
            .sorted()
        if (adjacent.isEmpty()) return null
        val pitch0 = adjacent[adjacent.size / 2]

        // Maior sequência de grupos separados por 1 ou 2 passos.
        var best: List<Pair<Int, Entry>>? = null
        var bestScore = -1
        var chain = mutableListOf(0 to kept[0])
        fun close() {
            val score = chain.sumOf { it.second.count }
            if (chain.size >= config.minCells && score > bestScore) {
                best = chain.toList()
                bestScore = score
            }
        }
        for (i in 1 until kept.size) {
            val previous = chain.last()
            val ratio = (kept[i].center - previous.second.center) / pitch0
            val steps = ratio.roundToInt()
            if (steps in 1..2 && abs(ratio - steps) <= config.chainTolerance) {
                chain.add((previous.first + steps) to kept[i])
            } else {
                close()
                chain = mutableListOf(0 to kept[i])
            }
        }
        close()
        val points = best ?: return null

        val meanK = points.sumOf { it.first.toDouble() } / points.size
        val meanC = points.sumOf { it.second.center } / points.size
        val denominator = points.sumOf { (it.first - meanK) * (it.first - meanK) }
        if (denominator == 0.0) return null
        val pitch = points.sumOf { (it.first - meanK) * (it.second.center - meanC) } / denominator
        if (pitch < 0.9 * size) return null
        val origin = meanC - pitch * meanK
        val count = points.last().first + 1
        if (count > config.maxCells) return null
        val residual = points.maxOf { abs(it.second.center - (origin + pitch * it.first)) }
        return AxisFit(origin, pitch, count, residual, config.latticeTolerance)
    }

    private fun median(values: List<Int>): Double = values.sorted()[values.size / 2].toDouble()
}
