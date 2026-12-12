package com.meowdoku.auto.recognition

enum class CellType {
    /** Casa com um gato. */
    CAT,

    /** Casa marcada com X. */
    X,

    /** Casa sem conteúdo. */
    EMPTY,

    /** Não foi possível classificar a casa com segurança. */
    UNKNOWN,
}
