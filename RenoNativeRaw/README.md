# Reno Native RAW — projeto experimental

**[Relatório técnico completo: pesquisa, versões, erros, ganhos e próximos passos](docs/RELATORIO_TECNICO.md)** — atualizado em 01/12/2026.

**Para o Claude Code:** [CLAUDE.md](CLAUDE.md) · [Briefing e plano 0.1.7 → 0.2](docs/BRIEFING_CLAUDE_CODE.md) · [Prompts prontos](docs/PROMPTS_CLAUDE_CODE.md)

## 0.1.0-teste
Aplicativo independente, restrito à teleobjetiva ID 4 (12,19 mm) do CPH2863; não substitui o Natural Cam estável.
Sem fusão, IA ou nitidez adicionada. JPEG é o arquivo da HAL, DNG é a saída RAW_SENSOR com metadados correspondentes.
- AF central explícito; botão FOTO exige AF FOCUSED_LOCKED ou MF escolhido pelo usuário. AF falho não dispara.
- Primeiro teste: 3,5× (zoom interno 1×), objeto estático com letras, a 1,2 m, luz suficiente, celular apoiado.
- Depois 7× e 10× (2× e 2,857× na tele); o DNG pode preservar o sensor inteiro e não corresponder ao recorte JPEG.
- EV 0/-0,7 aproximado, MF em dioptrias declaradas, ISO/tempo/estado AF na tela.
- DNG e ficha de captura em Download/RenoNativeRaw; JPEG em DCIM/RenoNativeRaw. Se a sessão combinada falhar, tenta RAW isolado, com aviso.
- Extensões Camera2 consultadas, não utilizadas na captura. OIS não forçado; a ficha registra o resultado se disponível.
- Sem fallback silencioso à principal. Não há garantia de acesso funcional RAW, AF ou qualidade antes de testar no aparelho.
- Compilação: `bash ClaraCam/gradlew -p RenoNativeRaw --no-daemon assembleDebug`.
- Aceitação no aparelho: DNG abre em editor RAW, JPEG correspondente tem foco, ID e focal coerentes, 3 fotos consecutivas sem erro. Comparar com OPPO Stock na mesma posição e luz. Somente após isso investigar empilhamento.

## 0.1.1
- ISO e tempo selecionáveis; quando um deles está em Auto, estima o outro a partir da última medição AE, dentro dos limites reais. Tempo manual limitado a 1/10 s no máximo, podendo escurecer. Ambos em Auto voltam ao AE original.
- MF inicial em 0,888 D (referência do teste, não universal); ajuste fino ±0,02 D. FOCAR volta ao AF. Lupa central de prévia 2× não altera arquivo. WB pode ser travado. JPEG solicita NR FAST se anunciado; DNG preservado.
- Insets da interface e proporção 4:3 no visor; registra orientação e calibração. A orientação do DNG depende da interpretação da tag EXIF pelo leitor.
- Ainda sem fusão RAW e sem denoise customizado; qualidade não testada no celular. Builds de debug podem ter assinaturas distintas; não remover app/dados automaticamente.

## 0.1.2 Max RAW
4/8/16 frames, fixed exposure and focus, WB lock requested, per-frame metadata checks, sharpness reference from smoothed RAW, translation alignment at Bayer-compatible even-pixel offsets and local motion rejection. Saves original reference DNG/JPEG and experimental fused DNG/JPEG separately; JPEG fusion is independently aligned in RGB, not a development of fused DNG. No super-resolution/subpixel warp or AI. Fused DNG retains reference metadata; verify with raw reader. If frames are rejected, count is shown; no guaranteed gain. Cache disk use up to about 400 MB plus JPEGs; largeHeap needed for full-res JPEG fusion. Device orientation tag based on physical orientation. Compare at 3.5× on static subject. Not tested on device.

## 0.1.3
Precision mode default; Classic retains 0.1.2 engine. Global fractional shift refined from local cost curvature, same-phase Bayer bilinear interpolation, conservative 4x4 motion gate, noise-profile-aware thresholds, mean per-pixel samples reported. Natural JPEG derived from fused Bayer via half-resolution 2x2 sampling and reported black/white levels, WB and color matrix. It is experimental and not a full-resolution RAW developer, no local motion warp, no super-resolution, no calibration of lens shading; may differ in brightness/color. JPEG crop at zoom; DNG keeps full sensor. If render unavailable, original and Max DNG still saved. Side-by-side install via separate package ID; no existing app removal. Seven synthetic math checks in CI.
## 0.1.4
Precision and Classic fusion unchanged. Full resolution Natural JPEG uses streaming edge-weighted green reconstruction, color-difference interpolation, metadata WB and matrix, active-area crop when coordinates valid, gentle shadow chroma compression, no sharpening. 3 MP toggle preserves previous developer. RAW unchanged. At 3.5x expected active crop ~12.5 MP; at higher zoom fewer pixels, no upscaling. Full-res demosaic may reveal residual noise; color, speed, and memory not validated on device. Separate app ID and label to preserve 0.1.2/0.1.3. Synthetic tests cover four Bayer patterns, color and borders; no claim of real scene validation.
## 0.1.5
MF button REFINAR performs a local contrast sweep of up to seven distances (+/-0.12 D), two smoothed preview samples per position after matching focus metadata. Auto exposure lock requested where supported. Center ROI; score is a heuristic affected by scene movement, grain and preview processing. Low contrast/timeouts restore previous focus. Native AF unchanged. User then takes photo normally. Full-resolution Natural JPEG now has three-row chroma cleanup using luma/chroma edge weights; luminance is retained up to rounding/clipping. Max RAW fusion unchanged. 24-frame mode deferred to avoid resource regressions before validating focus. New separate package ID. Tests are synthetic; real optics and noise need device validation.
## 0.1.6
Default AF continuous preview, explicit native AF then fine contrast sweep; native failure or insufficient contrast triggers wide sweep and fine sweep. AF-C uses native AF lock on shutter without contrast sweep. MF retains local refinement. Confidence labels are heuristic; green confirms stationary lens position, not optical sharpness. AF_OFF and matching stationary lens metadata twice before capture; fixed focus throughout burst with capture metadata checks. Center ROI only: tap triggers central focus, no arbitrary ROI. High ISO adaptive contrast noise floor. Separate package; fusion unchanged; synthetic tests, no device validation.
## 0.1.7 — captura em rajada (D1), JPEG na proporção do RAW (D3) e ficha completa (M7)
Pacote `br.com.duvier.renonativeraw.natural17`, versionCode 8. Convive com as anteriores. **Fusão (Clássico e Precisão) e revelação NATURAL sem mudança**, para isolar o efeito da captura.
- **Max RAW em uma única `captureBurst()`** no lugar de um pedido por quadro. Cada RAW é copiado para um buffer em memória e liberado na hora. Uma thread separada grava em disco enquanto a câmera continua capturando. A memória fica limitada: 2 a 6 buffers de 24 MiB, conforme o heap livre. Se faltar buffer, as imagens esperam no `ImageReader` (6 RAW, 4 JPEG) em vez de alocar mais. A miniatura e a nitidez que escolhem a referência são calculadas depois da rajada, com a mesma aritmética e sobre os mesmos bytes (teste `RawPackTest`: cópia idêntica byte a byte à gravação da 0.1.6).
- **JPEG da HAL:** no Precisão, só no quadro 0. No Clássico, em todos os quadros, porque a fusão JPEG do Clássico usa todos. `ORIGINAL.dng` continua sendo o quadro de referência da fusão; `ORIGINAL.jpg` vem da referência quando ela tem JPEG, senão do quadro 0 (a ficha registra `original_dng_frame` e `original_jpeg_frame`).
- **Imagens e metadados casados pelo `SENSOR_TIMESTAMP`**, em qualquer ordem de chegada. Foco conferido em cada quadro, como antes. Se o aparelho recusar a rajada, o mesmo fluxo pede um quadro por vez e a ficha registra `capture_mode=sequencial`.
- **D3:** JPEG escolhido como o maior com a mesma proporção do RAW (tolerância de 1 %, sem depender da orientação). Se não houver nenhum, usa o maior disponível e registra `jpeg_choice=maior_disponivel_proporcao_diferente_do_raw`. A 0.1.4 no aparelho confirmou JPEG 2304×4096 (16:9) com RAW 4096×3072 (4:3).
- **Ficha (M7):**
  - Horário de cada quadro (`frame_offsets_ms`), intervalo médio, mínimo e máximo e intervalos lentos (`slow_gaps` = acima de 1,5× o quadro esperado).
  - Tempos de captura, gravação, carga, fusão e revelação.
  - Buffers usados e pico de heap Java e nativo.
  - Listas de tamanhos RAW/JPEG (inclusive alta resolução), JPEG configurado e real.
  - Duração mínima e pausa de gravação do RAW e do JPEG.
  - OIS disponível, pedido (não) e obtido.
  - Modos do mapa de sombreamento, `lens_shading_applied` e se o mapa veio no resultado.
  - Duração do quadro, desvio do obturador entre linhas e memória declarada do app.
- Nada muda na imagem: OIS não é pedido, o mapa de sombreamento não é pedido nem aplicado e os realces magenta (D2) continuam. Ficam para a 0.1.8 e a 0.1.9.
- Testes sintéticos novos: `RawPackTest` (20 verificações) e `BurstCaptureTest` (43 verificações: proporção do JPEG, horários, casamento e buffers). Os antigos continuam passando. Nenhuma validação no aparelho até esta entrega.

## 0.1.8 — processamento em segundo plano e tela nova
Pacote `br.com.duvier.renonativeraw.natural18`, versionCode 9. **A imagem não muda:** captura, fusão, revelação e arquivos são os da 0.1.7. O que muda é quando o processamento acontece e a tela.
- **Fila em segundo plano:** assim que os RAW da rajada estão gravados (cerca de 0,7 s), a câmera volta a ficar pronta. A carga, a fusão, os DNG, a revelação NATURAL e a ficha rodam numa thread de baixa prioridade, uma Max por vez.
- **Limite da fila:** no máximo duas Max ao mesmo tempo (uma processando e outra capturando ou esperando, `JobGate`). A terceira pede para aguardar, o que limita disco e memória. A Foto 1× não entra na fila.
- **Cache:** cada Max tem sua pasta no cache, apagada pela própria tarefa. Pastas que sobrarem de um processo encerrado à força são limpas na próxima abertura, só quando nenhuma tarefa está viva.
- **Ficha:** novos campos `processing=segundo_plano`, `queue_at_handoff`, `t_queue_wait_ms`, `t_save_dng_ms`, `capture_heap_peak_mb` e `process_heap_peak_mb`.
- **Tela nova:**
  - Visor 4:3 maior, com ISO, tempo e foco por cima e um selo "Processando N".
  - Botões diretos de zoom (3,5× · 7× · 10×) e de modo (Foto · Max 4 · Max 8 · Max 16), com o escolhido destacado.
  - Disparador redondo grande, com Ajustes à esquerda e Focar à direita.
  - EV, AF/AF-C/MF, Lupa, ISO, T, WB, Precisão/Clássico e 12/3 MP ficam no painel Ajustes, recolhido.
  - Modo, zoom, motor e resolução são lembrados entre aberturas.
- Teste sintético novo: `JobGateTest` (capacidade, liberação e concorrência). Os demais continuam passando.

## 0.1.9 — foco no ponto tocado
Pacote `br.com.duvier.renonativeraw.natural19`, versionCode 10. **A imagem não muda** em relação à 0.1.7/0.1.8.
- **Toque no visor:** foca naquele ponto. O app manda uma região de AF (1/8 do lado menor do sensor) na posição tocada, convertida pela orientação do sensor (`TapMap`), e o refinamento por contraste mede a mesma região da prévia, não mais o centro. Um quadrado aparece no ponto tocado: amarelo enquanto busca, verde quando a lente trava. Em MF, o toque refina o foco no ponto tocado.
- **Botão Focar:** volta ao centro. Trocar o zoom também volta ao centro.
- **Ficha:** `focus_scan` termina com `point=u,v` (ou `point=centro`).
- **Faixas de informação** (ISO/tempo/foco, foco, "Processando N") agora ficam presas ao visor 4:3, não às bordas da área livre.
- **Processamento em segundo plano com prioridade normal** (era baixa). A ficha registra `process_cpu_ms`, `thermal_status_start` e `thermal_status_end`, para explicar fusões lentas. Na 0.1.8, a segunda Max seguida levou 190 s de fusão, contra 33 s da primeira.
- Teste sintético novo: `TapFocusTest` (17 verificações: orientações 0/90/180/270, região dentro do sensor, ROI da prévia, a pontuação no centro igual à antiga bit a bit e um padrão nítido fora do centro visto só pela ROI tocada).

## 0.1.10 — revelação NATURAL nova (sombreamento, realces, curva) e EXIF
Pacote `br.com.duvier.renonativeraw.natural110`, versionCode 11. **Muda só o NATURAL.jpg** (revelação de 12 MP). Captura, fusão, MAX.dng, ORIGINAL e a opção de 3 MP ficam como na 0.1.9.
- **D4 – sombreamento da lente:** aplica o mapa de sombreamento da própria câmera (17×17 por canal, o mesmo que vai no DNG como GainMap). Interpolação bilinear, tabela a cada 8 pixels, aplicada antes do balanço de branco. Os cantos deixam de escurecer e a dominante de cor nas bordas é corrigida.
- **D2 – realces:** quando algum canal passa de 90 % da própria saturação, os três canais são levados juntos ao menor nível de saturação, numa transição suave até 98 %. O branco estourado sai neutro, não magenta. Cores abaixo de 90 % da saturação não mudam e nenhuma cor é criada.
- **M4 – curva:** a mesma família de curva suave da 0.1.9 (`f(x)=a·x/(1+(a−1)·x)`), com a=1,6 em vez de 1,1. Preto e branco ficam no lugar, os meios-tons sobem cerca de +0,5 EV e os realces são comprimidos em vez de cortados. É aplicada como razão de luminância, sem mexer na saturação. Não há nitidez nem saturação extra.
- **M5 – EXIF no NATURAL:**
  - Data, fabricante e modelo, ISO, tempo, abertura, focal e focal 35 mm equivalente (multiplicada pelo zoom do recorte).
  - Orientação 1 e software com a versão da revelação.
- **Comparar** (em Ajustes): cada Max grava também `_NAT_A_0.1.9`, `_NAT_B_sombra` e `_NAT_C_sombra_realce`, a partir da mesma fusão, para isolar o efeito de cada passo. O `_NATURAL` é a revelação completa.
- **Ficha:** `develop_version`, `develop_compare` e `develop=` com, por variante, o mapa usado, os ganhos mínimo e máximo, os pixels magenta claros, o G no centro e no canto, o EXIF e o tempo.
- **Prova antes do aparelho:**
  - `DevelopTest` (1056 verificações): campo plano com vinheta corrigido nas quatro CFA; canal vermelho do mapa usado no vermelho; branco estourado magenta na 0.1.9 e neutro na 0.1.10; vermelho claro não estourado intacto; curva monotônica com 0→0 e 1→1. Os 1444 testes antigos do Bayer passam sem mudança: com tudo desligado, o resultado é o da 0.1.9.
  - No PC, o mesmo `BayerRows`, rodando sobre o MAX.dng real de 01/12 09:46 (mapa do GainMap do DNG, matriz estimada da ForwardMatrix): cantos de 0,91 para cerca de 1,1 do centro e parede de 142 para 171 no sRGB (o JPEG da OPPO dá 174).

## 0.1.11 — JPEG com nitidez e limpeza opcionais; RAW intacto; fila que não congela
Pacote `br.com.duvier.renonativeraw.natural111`, versionCode 12. **Decisão do Duvier (01/12/2026):** o MAX.dng (24 MB) sai com o máximo de qualidade e sem nitidez nem limpeza de ruído; o JPEG NATURAL tem nitidez e limpeza opcionais.
- **Ajustes → "Nitidez: sim/não"** (padrão sim) e **"Ruído: leve / forte / sem limpeza"** (padrão leve). Valem só para o NATURAL. A captura, a fusão, o MAX.dng e o ORIGINAL não mudam.
- **Limpeza (`Finish`):** bilateral 5×5 sobre a luminância, com faixa de 2× (leve, mistura 65 %) ou 3× (forte) o ruído medido na própria imagem (20 % dos blocos 8×8 mais planos). As bordas ficam: degrau de 120 níveis com ruído 3 mantém 100 % do contraste. A cor de cada pixel é preservada: a mudança de luminância é somada igual em R, G e B.
- **Nitidez (`Finish`):** máscara de nitidez com desfoque binomial 5×5 (cerca de 1 px), intensidade 2,5 e limiar igual ao ruído que sobra depois da limpeza. A sobra na borda fica limitada a 10 % da variação local 3×3, sem halo visível.
- **Calibrado no NATURAL real** de 01/12 10:14:40 (detalhe no rótulo / ruído na parede):

  | Versão | Detalhe | Ruído |
  |---|---|---|
  | 0.1.10 | 4,6 | 0,89 |
  | + leve com nitidez | 6,3 | 0,87 |
  | + forte com nitidez | 6,3 | 0,65 |
  | JPEG da OPPO | 8,9 | 1,34 |

  O app chega mais perto do detalhe da OPPO com metade do ruído.
- **Fila que não congela:** `ProcessingService` em primeiro plano (`mediaProcessing`, ou `dataSync` antes do Android 15), com a notificação "Processando Max RAW…" enquanto houver Max na fila. Motivo: uma fusão levou 449 s de relógio com 53 s de CPU, porque o Android congelou o app fora da tela. O app pede uma vez a permissão de notificação; sem ela o serviço funciona do mesmo jeito.
- **Comparar** (só no Precisão): grava `_NAT_A_0.1.9`, `_NAT_B_sem_acabamento` (revelação 0.1.10) e o `_NATURAL` escolhido. A tela avisa que o Clássico não revela NATURAL, e a ficha registra `comparar_ignorado`.
- **Ficha:**
  - `jpeg_nitidez`, `jpeg_limpeza`, `max_dng=sem_nitidez_sem_limpeza` e `servico_primeiro_plano`.
  - No `develop=`: `ruido_sigma`, a limpeza, a nitidez, `satur_px` e `magenta_satur_px`. O magenta agora é contado só onde algum canal passou de 97 % da saturação, e não mais no ruído de paredes claras.
- **Testes:**
  - Novo `FinishTest` (desligado = idêntico bit a bit, estimativa de ruído, limpeza, bordas, nitidez sem halo, cor preservada).
  - `DevelopTest` com o medidor de saturação.
  - Os 10 conjuntos passam.

## 0.1.12 — DNG tratado em 16 bits, DNG na galeria, Cor OPPO, nitidez forte, APK sem depuração
Pacote `br.com.duvier.renonativeraw.natural112`, versionCode 13. Pedido do Duvier: "todos os arquivos estão ruins: sem nitidez, muito ruído, sem cores; não achei o DNG"; "o DNG deve vir tratado, como o JPEG, mas com espaço para o Lightroom".
- **DNG na galeria:** ORIGINAL.dng, MAX.dng e o DNG da Foto 1× vão para `DCIM/RenoNativeRaw` (antes ficavam em `Download/`, que a galeria não mostra).
- **MAX.dng próprio em 16 bits (`DngWriter`):** a fusão grava o valor ×64 (preto 4096, branco 65472) em vez de arredondar a média de 16 quadros para os 10 bits do sensor. O arquivo tem o mesmo conjunto de etiquetas do `DngCreator` (conferido uma a uma contra um MAX.dng real): matrizes de cor e de avanço, calibração, ponto neutro, mapa de sombreamento (4 GainMaps 17×17 em OpcodeList2), perfil de ruído dividido pelas amostras da fusão, EXIF, recorte e área ativa. Regravando o MAX.dng real de 01/12 09:46 no formato novo, a revelação ficou idêntica (diferença 0,0). Tamanho de cerca de 24 MB. O ORIGINAL.dng continua sendo o do Android, de um quadro só.
- **Limpeza leve no RAW (`BayerDenoise`, opção "DNG: limpeza leve / sem limpeza", padrão leve):** bilateral 5×5 em cada cor do mosaico separadamente, com faixa de 1,2 σ do modelo de ruído do sensor (σ² = S·x + O, dividido pelas amostras da fusão) e mistura de 50 %. No MAX.dng real: ruído na parede de 0,85 % para 0,65 %, detalhe do rótulo igual (21,98 → 21,97). Sem nitidez, cor ou curva no DNG: isso fica para o Lightroom.
- **JPEG:**
  - **"Cor: OPPO / natural"** (padrão OPPO): croma ×1,10 em luz linear, ponto de preto 0,05 e contraste suave 0,25, calibrados no JPEG da OPPO de 01/12 10:40 (saturação 0,209 contra 0,203; madeira 0,566 contra 0,551; média 100,7 contra 101,9).
  - **"Nitidez: sim / forte / não"**: a forte tem intensidade 4,0 e sobra de 20 % na borda.
- **APK sem depuração:** tipo `release`, sem `debuggable`, assinado com a chave de desenvolvimento como antes. Na 0.1.11 (depuração) a revelação com acabamento levou 208 s no celular contra 3 s no PC; espera-se forte redução (a medir na ficha).
- **Ajustes reorganizados em linhas de dois** (o "Comparar" tem linha própria e não fica mais cortado).
- **Ficha:** `max_dng=proprio_16bit;preto;branco;dng_limpeza;...`, `jpeg_cor` e `dng_pasta`.
- **Testes:** novos `DngWriterTest` (158 verificações, relendo com leitor TIFF independente) e `BayerDenoiseTest` (20); `FinishTest` com nitidez forte; `DevelopTest` com a curva da Cor OPPO. Os 12 conjuntos passam.

## 0.1.13 — laboratório (quadros da rajada), perfil de ruído corrigido, Ajustes por cima do visor
Pacote `br.com.duvier.renonativeraw.natural113`, versionCode 14. A imagem só muda pela correção do perfil de ruído.
- **Ajustes → "Lab: quadros sim/não"** (padrão não): cada Max grava também os 16 quadros RAW, cada um como DNG com os próprios metadados (`DngCreator`), em `Download/RenoNativeRaw/lab` (fora da galeria, cerca de 400 MB por Max). Servem para desenvolver e provar no PC a fusão nova com dados reais. A ficha registra `lab_quadros`.
- **Perfil de ruído:** `SENSOR_NOISE_PROFILE` vem na ordem do mosaico (B, G, G, R nesta tele). Agora o par de cada cor é escolhido pela posição dela no CFA, como faz o `DngCreator`. Na 0.1.12, R e B estavam trocados no DNG e na limpeza do RAW.
- **Ajustes:** o painel abre por cima do visor, com rolagem, e o visor não encolhe mais.

## 0.1.14 — motor "Detalhe" (fusão por blocos) como padrão; MAX.dng sem limpeza por padrão
Pacote `br.com.duvier.renonativeraw.natural114`, versionCode 15.
- **Ajustes → motor "Detalhe / Precisão / Clássico"** (padrão: Detalhe). O Detalhe usa `TileMerge`, escrito do zero a partir de Hasinoff et al., SIGGRAPH Asia 2016:
  - Alinhamento em cinza de meia resolução, com busca global e refinamento por bloco, sempre em pixels inteiros (2 px do sensor). Nenhum quadro é interpolado.
  - Fusão por cor do mosaico em blocos 16×16 com sobreposição, encolhendo cada quadro para a referência por frequência onde ele difere mais do que o ruído explica.
  - Mesma escolha de referência dos outros motores; quadros com outra exposição ficam de fora.
- **Memória:** a fusão trabalha em etapas. Alinha um quadro por vez e depois junta uma cor do mosaico por vez, lendo do cache só aquele plano em 16 bits. São cerca de 100 MB, e não os 400 MB dos 16 quadros inteiros. No PC, o resultado é igual ao da versão com tudo na memória (diferença máxima de 1/65535).
- **N efetivo:** a fusão calcula quantos quadros, de fato, entraram na média (7,4 de 16 no cacto). O perfil de ruído do MAX.dng usa esse número, para o Lightroom saber quanto ruído sobrou.
- **Prova com quadros reais** (cacto, boa luz, demosaico do app em resolução total): a textura de baixo contraste fica 0,99 · 1,40 contra 0,46 · 0,81 do Precisão, e o ruído fica na metade do quadro único. Detalhes no briefing, seção 21, e em `docs/lab/fusao_cacto_quadro_max_nova.png`.
- **"DNG: sem limpeza" passa a ser o padrão:** o MAX.dng sai com a textura e um pouco de grão, e a limpeza fica com o Lightroom (decisão do Duvier). A limpeza leve continua disponível em Ajustes.
- **Ficha:** `engine=detalhe_blocos` e `raw_alignment=motor=detalhe_blocos;referencia;...;n_efetivo`.
- **Testes:** `TileMergeTest` (270 verificações) na CI. O tempo no celular ainda não foi medido (no PC são 16–18 s para 16 quadros).
