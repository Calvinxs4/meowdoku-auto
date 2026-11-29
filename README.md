# Meowdoku Auto

App Android nativo (Kotlin, sem root) com um painel flutuante PLAY/STOP para, no futuro,
automatizar o jogo offline Meowdoku.

## Estado atual: Fase 1

| Funciona no código | Ainda não existe |
|---|---|
| Permissão de sobreposição e ativação pela tela inicial | Leitura da tela |
| Painel e bolha arrastáveis | Resolução dos níveis |
| Estados IDLE, RUNNING, STOPPED | Toques automáticos |
| STOP com cancelamento de tarefas | Detecção de nível concluído |

PLAY apenas muda o estado para RUNNING e abre uma sessão cancelável. Nada é tocado.

> **Validação:** os 12 testes unitários da lógica pura passaram com o compilador Kotlin 2.0.21
> e JUnit, fora do Gradle. O código Android **não foi compilado**, o APK **não foi gerado** e
> nada foi testado em aparelho. Compile e siga o roteiro abaixo antes de dar a Fase 1 por concluída.

## Requisitos

- Android 8.0 (API 26) ou superior
- Android Studio Ladybug (2024.2.1) ou mais recente, com JDK 17 e Android SDK 35

## Compilar

**Android Studio:** *Open* → selecione a pasta → aguarde o Gradle Sync → *Run*.

**Terminal** (com `ANDROID_HOME` definido ou `local.properties` com `sdk.dir`):

```bash
./gradlew testDebugUnitTest assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

**GitHub Actions:** cada push na `main` gera o artifact `meowdoku-auto-debug`
(aba *Actions* → execução → *Artifacts*). Uma tag `v*`, como `v0.1.0`, cria uma release.
O APK de depuração do Actions pode ser assinado com uma chave diferente a cada execução;
se a atualização falhar, desinstale a versão anterior.

## Usar

1. Abra o app e toque em **Conceder permissão**.
2. Volte e toque em **Ativar overlay** (no Android 13+, responda ao pedido de notificação).
3. Abra o Meowdoku.
4. Arraste o painel pelo título. `—` minimiza, `✕` fecha.
5. Na bolha: em RUNNING, um toque **para**; parada, um toque abre o painel. Arrastar move.

A notificação também tem **STOP** e **Fechar**. Apagar a tela interrompe a automação.
Revogar a permissão de sobreposição fecha o overlay.

**APK instalado fora da loja:** se o Android mostrar “Configuração restrita”, abra
*Informações do app* → menu ⋮ → *Permitir configurações restritas*.

## Permissões

| Permissão | Uso |
|---|---|
| `SYSTEM_ALERT_WINDOW` | Painel e bolha |
| `FOREGROUND_SERVICE`, `..._SPECIAL_USE` | Manter o overlay ao trocar de app |
| `POST_NOTIFICATIONS` | Notificação com STOP e Fechar |

Sem internet, sem acessibilidade e sem captura de tela nesta fase.

## Estrutura

```
app/src/main/java/com/meowdoku/auto/
├── MainActivity.kt
├── automation/
│   ├── AutomationController.kt   estado e coordenação
│   ├── AutomationSession.kt      tarefas canceláveis
│   ├── AutomationState.kt
│   ├── TaskScheduler.kt
│   ├── HandlerTaskScheduler.kt
│   └── modules/                  contratos da Fase 2 (somente interfaces)
├── overlay/
│   ├── OverlayController.kt
│   ├── WindowOverlayController.kt
│   ├── DragTouchListener.kt
│   └── OverlayGeometry.kt
└── service/OverlayService.kt
app/src/test/                     testes unitários
```

## Regras para a Fase 2

- Todo trabalho é agendado pela `AutomationSession` e executado na thread principal.
- Trabalho pesado em outra thread deve devolver o resultado à thread principal e checar
  `session.isActive` antes de usá-lo.
- Cada toque verifica a sessão imediatamente antes de ser enviado.
- Um gesto já enviado ao Android pode terminar depois do STOP; use gestos curtos, um por vez.
- Agir somente com o Meowdoku em primeiro plano (confirmar o nome do pacote no aparelho).

## Roteiro de teste em aparelho

- [ ] Sem permissão, o botão de ativar fica desabilitado
- [ ] Após conceder, o overlay abre em IDLE
- [ ] PLAY → RUNNING; STOP → STOPPED; PLAY novamente funciona
- [ ] Painel e bolha arrastam e não saem da tela
- [ ] Tocar fora do painel interage com o jogo
- [ ] Minimizar e expandir; na bolha em RUNNING, um toque para
- [ ] STOP e Fechar pela notificação
- [ ] `✕` e “Fechar overlay” removem janela e notificação; reabrir funciona
- [ ] Alternar entre apps várias vezes
- [ ] Girar a tela
- [ ] Apagar a tela em RUNNING → STOPPED
- [ ] Revogar a permissão com o overlay aberto sem travar o app

## Commits sugeridos

1. `chore: estrutura do projeto Android e Gradle`
2. `feat: estado e cancelamento da automação, com testes`
3. `feat: serviço em primeiro plano e overlay arrastável`
4. `feat: tela inicial e permissões`
5. `chore: contratos dos módulos da Fase 2`
6. `docs: README e GitHub Actions`
