package com.meowdoku.auto.solver

/** Posição de um gato; índices começam em zero, como em [com.meowdoku.auto.recognition.BoardState]. */
data class CatPosition(val row: Int, val column: Int)

enum class SolveStatus {
    /** Exatamente uma solução. */
    SOLVED,

    /** Entrada válida, mas nenhuma solução. */
    UNSOLVABLE,

    /** Pelo menos duas soluções. */
    MULTIPLE_SOLUTIONS,

    /** Tabuleiro inconsistente ou impróprio para resolver com segurança. */
    INVALID_INPUT,

    /**
     * A busca passou do limite de nós antes de terminar. Nada foi provado: não se sabe se há
     * solução, nem se é única. Acrescentado aos quatro estados pedidos para que um tabuleiro
     * difícil nunca trave o app nem seja classificado como "sem solução" sem prova.
     */
    SEARCH_LIMIT,
}

/**
 * Resultado do solver. Só [Solved] traz uma solução completa e única; em [MultipleSolutions] as
 * duas soluções são exemplos e nenhuma deve ser tratada como "a" resposta.
 *
 * @property nodes quantidade de nós visitados na busca (0 quando a entrada foi rejeitada ou a
 * inconsistência foi achada antes da busca).
 */
sealed interface SolveResult {
    val status: SolveStatus
    val nodes: Int

    /** Um gato por linha, em ordem de linha. */
    data class Solved(val cats: List<CatPosition>, override val nodes: Int) : SolveResult {
        override val status: SolveStatus get() = SolveStatus.SOLVED
    }

    data class Unsolvable(val reason: String, override val nodes: Int = 0) : SolveResult {
        override val status: SolveStatus get() = SolveStatus.UNSOLVABLE
    }

    data class MultipleSolutions(
        val first: List<CatPosition>,
        val second: List<CatPosition>,
        override val nodes: Int,
    ) : SolveResult {
        override val status: SolveStatus get() = SolveStatus.MULTIPLE_SOLUTIONS
    }

    data class SearchLimit(override val nodes: Int) : SolveResult {
        override val status: SolveStatus get() = SolveStatus.SEARCH_LIMIT
    }

    data class InvalidInput(val problems: List<String>) : SolveResult {
        override val nodes: Int get() = 0
        override val status: SolveStatus get() = SolveStatus.INVALID_INPUT
    }
}
