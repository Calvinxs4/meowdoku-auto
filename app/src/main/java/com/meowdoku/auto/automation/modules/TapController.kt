package com.meowdoku.auto.automation.modules

import com.meowdoku.auto.automation.AutomationSession

/**
 * Executa toques na tela.
 *
 * TODO(Fase 2): implementar com AccessibilityService.dispatchGesture. A implementação deve:
 *  - verificar `session.isActive` imediatamente antes de cada toque;
 *  - tocar somente quando o Meowdoku estiver em primeiro plano;
 *  - não tocar em áreas cobertas pelo próprio overlay.
 */
interface TapController {
    fun tap(x: Float, y: Float, session: AutomationSession, onResult: (success: Boolean) -> Unit)
}
