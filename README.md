# Meowdoku Auto

App Android nativo (Kotlin, sem root) com um painel flutuante PLAY/STOP para, no futuro,
automatizar o jogo offline Meowdoku.

## Estado atual: Fase 3 (reconhecimento do tabuleiro) — branch `feat/board-recognition`

| Implementado | Ainda não existe |
|---|---|
| Painel, bolha, PLAY, STOP e notificações | Reconhecimento do tabuleiro |
| Autorização e captura com MediaProjection | Resolução dos níveis |
| Prévia do frame capturado | Toques automáticos |
| Estados IDLE, STARTING, RUNNING, STOPPED | Detecção de nível concluído |

PLAY pede a autorização do Android e captura a tela. Nada é tocado.

> **Validação da Fase 2:** os 29 testes unitários da lógica pura passaram com o compilador
> Kotlin 2.0.21 e JUnit, fora do Gradle. O código Android desta fase **não foi compilado**
> nem testado em aparelho. Confira o GitHub Actions e siga o roteiro abaixo.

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

1. Abra o app, conceda a sobreposição e toque em **Ativar overlay**.
2. Abra o Meowdoku e toque em **PLAY**.
3. No diálogo do Android, autorize a captura (**tela inteira**). O estado vai de STARTING a RUNNING.
4. Toque em **PRÉVIA** no painel para ver o frame congelado do jogo. Volte ao jogo em seguida.
5. **STOP** encerra a captura. O próximo PLAY pede autorização novamente (regra do Android).

A prévia também abre pelo botão **Diagnóstico de captura**. Com a captura ativa e o app
aberto, o frame mais recente é o do próprio app; use PRÉVIA sobre o jogo, ou dê STOP sobre o
jogo e depois abra o diagnóstico. **Ao vivo** acompanha os frames novos (útil em tela dividida).

Na bolha: em STARTING ou RUNNING, um toque **para**; caso contrário, abre o painel.

**APK instalado fora da loja:** se o Android mostrar “Configuração restrita”, abra
*Informações do app* → menu ⋮ → *Permitir configurações restritas*.

## Permissões

| Permissão | Uso |
|---|---|
| `SYSTEM_ALERT_WINDOW` | Painel e bolha |
| `FOREGROUND_SERVICE`, `..._SPECIAL_USE` | Manter o overlay ao trocar de app |
| `FOREGROUND_SERVICE_MEDIA_PROJECTION` | Serviço de captura |
| `POST_NOTIFICATIONS` | Notificações com STOP |
| Autorização de captura (diálogo do sistema) | Pedida a cada sessão |

Sem internet e sem acessibilidade. As imagens ficam somente na memória (último frame e frame
congelado) e são descartadas ao fechar o overlay ou em **Descartar imagens**.

## Fase 3: reconhecimento do tabuleiro

Só reconhece e diagnostica. **Não há toques automáticos nem solver.**

### Como funciona (Kotlin puro, sem OpenCV)

1. Máscara de "tinta": pixels com algum canal RGB abaixo de 225 (o fundo e as frestas são claros).
2. Componentes conexos (4 vizinhos) viram candidatos a casa; ficam os quase quadrados do tamanho dominante (±12%).
3. A grade é ajustada por eixo (tolera uma linha/coluna escondida entre outras e ignora objetos soltos) e por mínimos quadrados. Tamanho, posição e quantidade de casas **não são fixos**.
4. Cor de cada casa: mediana das bordas, agrupamento guloso por distância RGB (≤ 40). Cada grupo é uma região.
5. Conteúdo, pelo centro da casa: proporção de pixels brancos, escuros e na diagonal.
   VAZIA = sem branco/escuro; X = branco + diagonais; GATO = escuro com branco. Dúvida → `UNKNOWN`.
6. Verificações de regra (uma ocorrência por linha/coluna/região, gatos que se tocam, nº de regiões) viram avisos.
7. Sonda de bordas: tinta logo fora da grade indica linha/coluna escondida; a confiança cai (×0,6).

### Diagnóstico

Na tela de prévia, o botão **Reconhecer tabuleiro** analisa o frame mostrado (em outra thread) e exibe
texto (grade, regiões, contagens, lista de UNKNOWN, avisos, tempo) e a imagem anotada. Fica separado do overlay.

### Testes

Rodam na JVM: `./gradlew testDebugUnitTest`. Em `app/src/test/resources/reference/` há 4 capturas reais
(720x1600) com gabarito feito à mão. Para usar imagens privadas, coloque-as em `app/local-reference/`
(ignorado pelo git) ou aponte `MEOWDOKU_REFERENCE_DIR`.

### Limitações reais

- Calibrado com 4 capturas de um aparelho e 2 fases; outros temas, aparelhos e estados do jogo (erros em destaque, dicas) não foram vistos.
- As frestas entre casas precisam ser claras.
- Se houver uma grade regular maior de objetos idênticos na tela, ela pode vencer o tabuleiro.
- Linhas/colunas totalmente cobertas encolhem o tabuleiro; a sonda de bordas só avisa.
- Casas cobertas por animações (ex.: "+1440") ficam `UNKNOWN`.
- O painel do overlay aparece nas capturas.
- A captura tem no máximo 1600 px (720 px de largura no aparelho de teste): toques futuros precisarão converter a escala.
- **O build Android (Gradle/GitHub Actions), `BitmapBoardDetector`, `BoardAnnotator` e a prévia com o botão não foram compilados nem executados neste ambiente.**

## Fase 4: solver lógico

Kotlin puro (`solver/`), sem Android; recebe o `BoardState` do reconhecimento. **Sem toques automáticos.**

- Regras: um gato por linha, coluna e região; X nunca recebe gato; gatos já vistos são obrigatórios;
  UNKNOWN invalida a entrada. Por padrão gatos também não podem se tocar (regra do jogo, a mesma que o
  reconhecimento verifica); `SolverRules(catsMayTouch = true)` usa só as três regras de linha/coluna/região.
- Resultado (`LogicSolver.analyze`): `SOLVED` (uma solução), `UNSOLVABLE`, `MULTIPLE_SOLUTIONS` (duas
  soluções de exemplo), `INVALID_INPUT` (com a lista de problemas) e `SEARCH_LIMIT` (busca passou de
  `maxNodes`; nada foi provado). `solve()` só devolve gatos quando a solução é única.
- Algoritmo: validação (quadrado N×N, regiões 0..N-1 todas presentes, sem UNKNOWN), posiciona os gatos
  existentes, recusa antes da busca linhas/colunas/regiões sem casa possível e faz backtracking escolhendo
  sempre a unidade (linha, coluna ou região) com menos casas possíveis; para ao achar a segunda solução.
- Limites: lado máximo 32; tabuleiros grandes, vazios e muito simétricos podem esgotar o limite de nós.

## Limitações

- O painel e a bolha aparecem nas capturas. O reconhecimento futuro terá de ignorá-los ou escondê-los.
- O maior lado da captura é limitado a 1600 px; toques futuros precisarão converter a escala.
- No máximo cerca de 2 frames por segundo; a tela parada não gera frames novos.
- Telas protegidas (`FLAG_SECURE`) aparecem pretas.
- O Android pode encerrar a captura, por exemplo ao bloquear a tela. O estado vai para STOPPED.
- Se o app for encerrado pelo sistema, nada reinicia sozinho.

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
│   ├── CaptureGateway.kt         contrato da captura
│   └── modules/                  contratos futuros (somente interfaces)
├── capture/
│   ├── CapturePermissionActivity.kt  diálogo oficial
│   ├── ServiceCaptureGateway.kt  ligação com a automação
│   ├── CaptureBroker.kt          controle dos pedidos
│   ├── ScreenCaptureService.kt   serviço mediaProjection
│   ├── ScreenCapturer.kt         VirtualDisplay e ImageReader
│   ├── CaptureSize.kt, FrameThrottle.kt, PixelRows.kt
│   └── FrameStore.kt, CapturedFrame.kt
├── preview/PreviewActivity.kt    diagnóstico
├── recognition/                  reconhecimento do tabuleiro (Fase 3)
├── solver/                       solver lógico (Fase 4)
├── overlay/
│   ├── OverlayController.kt
│   ├── WindowOverlayController.kt
│   ├── DragTouchListener.kt
│   └── OverlayGeometry.kt
└── service/OverlayService.kt
app/src/test/                     testes unitários
```

## Regras para a próxima fase

- Todo trabalho é agendado pela `AutomationSession` e só atua em RUNNING.
- Trabalho pesado em outra thread devolve o resultado à thread principal e checa
  `session.isActive` antes de usá-lo.
- Cada toque verifica a sessão imediatamente antes de ser enviado.
- Um gesto já enviado ao Android pode terminar depois do STOP; use gestos curtos, um por vez.
- Agir somente com o Meowdoku em primeiro plano (confirmar o nome do pacote no aparelho).

## Roteiro de teste em aparelho

- [ ] Overlay: arrastar, minimizar, fechar e reabrir como antes
- [ ] PLAY → diálogo do Android → autorizar → RUNNING
- [ ] Recusar o diálogo → STOPPED com aviso; PLAY volta a pedir
- [ ] PRÉVIA mostra o jogo, sem distorção nem cores trocadas
- [ ] Ao vivo atualiza em tela dividida
- [ ] STOP no painel, na bolha e nas notificações remove o indicador de captura
- [ ] PLAY → STOP → PLAY repetido várias vezes
- [ ] STOP enquanto o diálogo está aberto (pela notificação, se acessível)
- [ ] Encerrar a captura pelo indicador do Android → STOPPED com aviso
- [ ] Bloquear a tela em RUNNING → STOPPED
- [ ] Girar a tela durante a captura
- [ ] Fechar o overlay em RUNNING encerra os dois serviços
- [ ] Alguns minutos em RUNNING sem travar nem aquecer demais

## Commits sugeridos

1. `feat: estado STARTING e contrato de captura, com testes`
2. `feat: captura de tela com MediaProjection`
3. `feat: prévia da captura e botões de diagnóstico`
4. `docs: README da Fase 2`
