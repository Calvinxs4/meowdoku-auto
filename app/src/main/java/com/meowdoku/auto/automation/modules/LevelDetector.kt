package com.meowdoku.auto.automation.modules

enum class LevelStatus { UNKNOWN, IN_PROGRESS, COMPLETED }

/**
 * Identifica a conclusão de um nível.
 *
 * TODO(Fase 2): implementar e definir como localizar o botão de próximo nível.
 */
interface LevelDetector<F> {
    fun detect(frame: F): LevelStatus
}
