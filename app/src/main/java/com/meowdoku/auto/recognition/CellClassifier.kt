package com.meowdoku.auto.recognition

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Classifica o conteúdo de uma casa pelo que aparece no centro da peça:
 *
 * - pixels brancos (todos os canais altos): o X é branco, em duas diagonais;
 * - pixels escuros (todos os canais baixos): o gato tem pelagem preta, com partes brancas;
 * - nenhum dos dois: casa vazia (os ícones decorativos são da cor da região, só um pouco
 *   mais claros ou escuros, e não chegam a esses limites).
 *
 * Qualquer outra combinação (brilho, texto flutuante, peça parcialmente coberta) é UNKNOWN.
 *
 * Os limites foram escolhidos com folga entre as medições de 4 capturas reais (um aparelho,
 * dois níveis): vazia 0% branco e 0% escuro; X 33–38% branco, 59–67% das diagonais brancas e
 * 0% fora delas; gato 36–46% escuro, 11–16% branco e no máximo 24% das diagonais brancas.
 * Outros temas, tamanhos de ícone ou estados do jogo podem exigir novos limites.
 */
class CellClassifier(private val config: Config = Config()) {

    data class Config(
        /** Parte central analisada, em fração do lado da peça. */
        val innerFrom: Double = 0.15,
        val innerTo: Double = 0.85,
        /** Branco: o menor canal é pelo menos isto. */
        val whiteMinChannel: Int = 225,
        /** Escuro: o maior canal é no máximo isto. */
        val darkMaxChannel: Int = 90,
        /** Meia largura da faixa das diagonais, em fração do lado. */
        val diagonalBand: Double = 0.12,
        /** Vazia: no máximo esta fração de branco e de escuro. */
        val emptyMaxRatio: Float = 0.01f,
        val catMinDark: Float = 0.15f,
        val catMinWhite: Float = 0.03f,
        val xMinWhite: Float = 0.15f,
        val xMaxDark: Float = 0.02f,
        /** Fração das diagonais que precisa ser branca, e das demais áreas que pode ser. */
        val xMinDiagonal: Float = 0.40f,
        val xMaxOffDiagonal: Float = 0.10f,
    )

    class Result(
        val type: CellType,
        val confidence: Float,
        val whiteRatio: Float,
        val darkRatio: Float,
        val note: String? = null,
        /** Fração das diagonais, e das demais áreas, com pixels brancos (medidas do formato de X). */
        val diagonalRatio: Float = 0f,
        val offDiagonalRatio: Float = 0f,
    )

    fun classify(p: PixelGrid, tile: CellRect): Result {
        val w = tile.width
        val h = tile.height
        val left = max(0, tile.left + (config.innerFrom * w).roundToInt())
        val right = min(p.width, tile.left + (config.innerTo * w).roundToInt())
        val top = max(0, tile.top + (config.innerFrom * h).roundToInt())
        val bottom = min(p.height, tile.top + (config.innerTo * h).roundToInt())
        if (w < 8 || h < 8 || right - left < 4 || bottom - top < 4) {
            return Result(CellType.UNKNOWN, 0f, 0f, 0f, "casa pequena demais ou fora da imagem")
        }

        var total = 0
        var white = 0
        var dark = 0
        var diagonal = 0
        var diagonalWhite = 0
        var off = 0
        var offWhite = 0
        for (y in top until bottom) {
            val v = (y - tile.top + 0.5) / h
            for (x in left until right) {
                val u = (x - tile.left + 0.5) / w
                val c = p.argb(x, y)
                val r = c shr 16 and 0xFF
                val g = c shr 8 and 0xFF
                val b = c and 0xFF
                val isWhite = min(r, min(g, b)) >= config.whiteMinChannel
                val isDark = max(r, max(g, b)) <= config.darkMaxChannel
                val onDiagonal = abs(u - v) < config.diagonalBand || abs(u + v - 1.0) < config.diagonalBand
                total++
                if (isWhite) white++
                if (isDark) dark++
                if (onDiagonal) {
                    diagonal++
                    if (isWhite) diagonalWhite++
                } else {
                    off++
                    if (isWhite) offWhite++
                }
            }
        }
        val whiteRatio = white.toFloat() / total
        val darkRatio = dark.toFloat() / total
        val diagonalRatio = if (diagonal == 0) 0f else diagonalWhite.toFloat() / diagonal
        val offRatio = if (off == 0) 0f else offWhite.toFloat() / off

        fun unknown(note: String) =
            Result(CellType.UNKNOWN, 0f, whiteRatio, darkRatio, note, diagonalRatio, offRatio)

        return when {
            darkRatio >= config.catMinDark -> {
                if (whiteRatio < config.catMinWhite) {
                    unknown("escuro sem partes brancas (${percent(darkRatio)} escuro)")
                } else {
                    val s = min(
                        margin(darkRatio, config.catMinDark, CAT_DARK_FULL),
                        margin(whiteRatio, config.catMinWhite, CAT_WHITE_FULL),
                    )
                    Result(CellType.CAT, 0.5f + 0.5f * s, whiteRatio, darkRatio, null, diagonalRatio, offRatio)
                }
            }
            whiteRatio >= config.xMinWhite && darkRatio <= config.xMaxDark -> {
                if (diagonalRatio < config.xMinDiagonal || offRatio > config.xMaxOffDiagonal) {
                    unknown(
                        "branco fora do formato de X (diagonais ${percent(diagonalRatio)}, " +
                            "demais ${percent(offRatio)})",
                    )
                } else {
                    val s = min(
                        margin(diagonalRatio, config.xMinDiagonal, X_DIAGONAL_FULL),
                        min(
                            margin(config.xMaxOffDiagonal - offRatio, 0f, config.xMaxOffDiagonal - X_OFF_FULL),
                            margin(whiteRatio, config.xMinWhite, X_WHITE_FULL),
                        ),
                    )
                    Result(CellType.X, 0.5f + 0.5f * s, whiteRatio, darkRatio, null, diagonalRatio, offRatio)
                }
            }
            whiteRatio <= config.emptyMaxRatio && darkRatio <= config.emptyMaxRatio -> {
                val mark = (whiteRatio + darkRatio) / (2f * config.emptyMaxRatio)
                Result(CellType.EMPTY, 1f - 0.5f * mark, whiteRatio, darkRatio, null, diagonalRatio, offRatio)
            }
            else -> unknown(
                "conteúdo ambíguo (${percent(whiteRatio)} branco, ${percent(darkRatio)} escuro)",
            )
        }
    }

    /** 0 em [from] e 1 em [full], limitado a esse intervalo. */
    private fun margin(value: Float, from: Float, full: Float): Float =
        ((value - from) / (full - from)).coerceIn(0f, 1f)

    private fun percent(value: Float): String = "${(value * 100).roundToInt()}%"

    private fun abs(v: Double): Double = if (v < 0) -v else v

    private companion object {
        const val CAT_DARK_FULL = 0.30f
        const val CAT_WHITE_FULL = 0.08f
        const val X_DIAGONAL_FULL = 0.60f
        const val X_OFF_FULL = 0.02f
        const val X_WHITE_FULL = 0.30f
    }
}
