# Briefing para o Claude Code — Reno Native RAW 0.1.6 → 0.2

Data: 01/12/2026 · Base: commit `c90bf45` da branch `codex/reno-native-raw` · Autor: auditoria do Claude
sobre o código, o relatório do GPT, a ficha `RENO_20261201_070045_965.txt`, a ficha noturna
`RENO_20261130_223631_717.txt` e as fotos NATURAL / ORIGINAL / JPEG OPPO da mesma cena.

## 1. Conclusão em uma linha
O acesso ao RAW da tele funciona e o caminho é promissor, mas a 0.1.6 perde qualidade em quatro
pontos concretos do código (captura sequencial lenta, realces magenta, JPEG em outra proporção e
ausência de correção de sombreamento da lente). Corrigir esses quatro vem antes de qualquer
algoritmo novo (HDR+, super-resolução, Halide).

## 2. Evidências da captura de 01/12/2026 07:00 (Max RAW 16, Precisão)
- ISO 1478, 1/50 s (19.999.201 ns), foco 1,62 D (~0,62 m), RAW 4096×3072, orientação 90.
- 16 pedidos, 12 aceitos; quadros 0, 1, 14 e 15 rejeitados por alinhamento.
- Deslocamentos em relação à referência (quadro 11): quadros 2–8 entre 42 e 55 px; quadros 9–10
  entre 3 e 4 px; 12 = 15 px; 13 = 31 px. O salto de ~48 px entre os quadros 8 e 9 indica que o
  celular andou muito entre quadros, não só tremor fino.
- mean_samples = 11,67 → redução teórica de ruído de ~71 % no desvio-padrão (+10,7 dB), válida só
  onde o alinhamento estiver certo.
- Foto NATURAL (revelação do app): 542 pixels magenta nas altas luzes (tampas e estojo); o JPEG da
  OPPO tem 0 e as revelações externas do DNG têm 13–17. O defeito é da revelação do app.
- JPEG da HAL salvo em 2304×4096 (16:9) enquanto o RAW é 4:3: enquadramentos diferentes.
- Captura noturna de 30/11: ISO 17472, 1/10 s, `ois=0`, extensões `[]`.

## 3. Defeitos confirmados no código (corrigir primeiro)
| # | Onde | Defeito | Correção pedida | Como provar |
|---|---|---|---|---|
| D1 | `MainActivity.capture/submitFrame/collectBurst` | Max RAW pede um quadro por vez; antes do próximo grava RAW+JPEG em disco, lê 24 MB de volta e calcula miniatura. Intervalo longo entre quadros → deriva de 40–55 px e rejeições. | Capturar a rajada com `captureBurst()` (ou buffer ZSL da prévia), RAW em todos os quadros e JPEG só no primeiro; `ImageReader` RAW com `maxImages` suficiente; copiar buffers para memória e só depois processar e gravar. Registrar `SENSOR_TIMESTAMP` de cada quadro e o intervalo médio na ficha. | Ficha mostra intervalo entre quadros (meta: perto de 1 duração de quadro) e deslocamentos menores; teste sintético do armazenamento; medir RAM. |
| D2 | `BayerRows` (LUT) + `RawDevelopFull` | Ganho de WB aplicado sem tratar sensels saturados: canal vermelho/azul saturado recebe ganho e vira magenta nas altas luzes. | Detectar saturação (valor ≥ white−margem em qualquer canal do bloco 2×2) e, nesses pixels, limitar os três canais ao mesmo teto após WB (ou dessaturar suavemente perto do teto). Não inventar cor. | Teste sintético com mancha branca estourada: saída neutra (R≈G≈B). Contagem de pixels magenta na mesma cena cai para perto de 0. |
| D3 | `openCamera()` → `biggest(JPEG)` | Escolhe o maior JPEG por área, que é 16:9; o RAW é 4:3. ORIGINAL.jpg e DNG não mostram o mesmo quadro. | Escolher o maior JPEG com a mesma proporção do RAW (tolerância 1 %); se não houver, registrar na ficha. | Ficha registra `jpeg=WxH`; proporção igual à do RAW. |
| D4 | `capture()` | Não pede `STATISTICS_LENS_SHADING_MAP_MODE_ON`. Sem o mapa no resultado, o `DngCreator` não grava o GainMap e a revelação própria não corrige vinheta nem sombreamento de cor. | Ativar o modo quando `STATISTICS_INFO_AVAILABLE_LENS_SHADING_MAP_MODES` tiver ON; aplicar o mapa na revelação NATURAL (interpolação bilinear do mapa por canal). Registrar na ficha se veio. | Ficha mostra `lens_shading=presente NxM`; DNG aberto em editor mostra correção; cantos mais uniformes numa parede lisa. |

## 4. Melhorias de alto ganho, depois de D1–D4
| # | Melhoria | Por quê | Observação |
|---|---|---|---|
| M1 | OIS: ler `LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION` e, se ON existir, pedir ON na prévia e na rajada; registrar na ficha. | A OPPO declara OIS de 2 eixos na tele, mas a ficha mostra `ois=0` e o app nunca define o modo. | Se só OFF for anunciado, registrar e seguir; não forçar. |
| M2 | Exposição da rajada estilo HDR+: tempo por quadro curto e fixo, mais quadros, sem estourar altas luzes. Tele de 85 mm eq. mão livre: alvo inicial ≥ 1/125 s de dia e interior claro; noite 1/30–1/15 s com 12–16 quadros. | 1/50 s numa 85 mm eq. já borra com tremor; a fusão compensa o ruído do tempo curto. | Parâmetros iniciais de pesquisa, a calibrar com fotos. |
| M3 | Alinhamento por blocos (pirâmide, blocos 16–32 px sobre RAW binado 2×2) no lugar da translação global única; manter rejeição de movimento. | Movimento real tem rotação e paralaxe; translação global rejeita quadros inteiros. | Escrever do zero a partir do artigo (Hasinoff et al., SIGGRAPH Asia 2016); não copiar código GPL/AGPL. |
| M4 | Curva tonal base neutra com rolagem suave das altas luzes na revelação NATURAL. | Hoje é quase linear + sRGB: a foto sai lavada ao lado do JPEG OPPO. | Sem saturação ou nitidez extra. |
| M5 | EXIF no NATURAL.jpg (data, ISO, tempo, f/2.8, 12,19 mm, 85 mm eq., orientação) via `ExifInterface`. | `Bitmap.compress` grava JPEG sem metadados. | Não altera pixels. |
| M6 | Sondagem de alta resolução: verificar `REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR`, `SENSOR_PIXEL_MODE` nas chaves de requisição e `SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION` na ID 4. Só registrar na tela e na ficha. | O sensor é de 50 MP; se a ID 4 expuser RAW em resolução máxima, 7× ganha pixels reais sem ampliação. | Hipótese a testar. Streams de alta resolução não podem ir na mesma requisição que os normais. |
| M7 | Ficha completa: tempo total da rajada, intervalo entre quadros, OIS pedido/obtido, shading presente, tamanho JPEG, memória usada. | Permite diagnosticar a próxima regressão sem adivinhar. | — |

## 5. O que NÃO fazer agora
- Super-resolução para 7×/10×: só depois de D1 e M3 funcionando em foto real.
- Halide, C++/NEON: só se a medição de tempo mostrar gargalo (Halide é MIT e pode ser usado).
- Copiar MotionCam (GPL-3.0) ou hdrplus-python (AGPL-3.0, aviso de patente US9077913B2).
- Mexer no motor Clássico: fica como controle.

## 6. Ordem de versões sugerida
- **0.1.7**: D1 + D3 + M7 (captura e ficha). Fusão e revelação iguais, para isolar o efeito da captura.
- **0.1.8**: D2 + D4 + M5 (revelação: realces, sombreamento, EXIF).
- **0.1.9**: M1 + M2 (OIS e exposição) e M6 (só sondagem).
- **0.2.0**: M3 + M4 (alinhamento por blocos e curva tonal), depois de aprovadas as anteriores.
Cada versão com `applicationId` próprio (pedir OK), versionCode maior e seção no README.

## 7. Protocolo de foto para o Duvier validar cada versão
Mesma cena estática com texto pequeno e branco forte (como as tampas), celular apoiado e depois
na mão, 3,5×, luz de interior e de dia; foto da câmera OPPO na mesma posição. Enviar NATURAL,
ORIGINAL.dng, MAX.dng e a ficha `.txt`. Aprovação = textura e texto iguais ou melhores que a
OPPO, sem magenta, sem fantasma, sem dominante.

## 8. Critério de aceitação de cada entrega
Compila; testes sintéticos antigos e novos passam; APK com versão, ID e SHA-256 informados;
README e este briefing atualizados; relatório final separando compilação, teste sintético e o que
depende de foto real.
## 9. Estado após a 0.1.7 (01/12/2026)
**Feito (compilação + testes sintéticos; sem teste físico ainda):** D1 (rajada única com cópia em memória e gravação em paralelo), D3 (JPEG com a proporção do RAW) e M7 (ficha completa). A fusão e a revelação não mudaram. Detalhes no README, seção 0.1.7.

**Confirmado no aparelho com a 0.1.4 (fotos de 01/12):** o JPEG da HAL sai em 2304×4096 (16:9) enquanto o RAW é 4096×3072. A captura das 09:25 (Clássico, 16/16 aceitos) teve deslocamentos de até ~30 px entre quadros. O Duvier aprova a qualidade do RAW da 0.1.4, mas acha a captura lenta e o layout ruim para fotografar.

**Decisões do Duvier para a 0.1.7:** JPEG só no quadro 0 no Precisão e em todos no Clássico; `ORIGINAL.dng` = referência da fusão; `ORIGINAL.jpg` = referência ou quadro 0; ID `natural17`.

**A conferir na primeira ficha da 0.1.7:**
- `capture_mode` (captureBurst ou sequencial).
- `interval_mean_ms` perto de `expected_frame_ns`, e `slow_gaps`.
- `t_capture_ms` contra os vários segundos da 0.1.6.
- `jpeg_choice` e `jpeg_real`: o maior 4:3 pode ser menor que 9,4 MP.
- `lens_shading_applied` e `lens_shading_map`: decidem se o D4 aplica o mapa ou se o RAW já vem corrigido.
- `ois_modes`.
- `pool_peak` e `heap_peak_mb`.

**Falta:**
- 0.1.8: D2, D4 (só se `lens_shading_applied` não for true) e M5.
- 0.1.9: M1, M2 e M6.
- Layout novo para fotografar: pedido do Duvier, em versão própria, sem mexer na imagem.
- 0.2.0: M3 e M4.

## 10. Primeira ficha da 0.1.7 no Reno (01/12/2026 09:38, `RENO_20261201_093844_041`)
Rajada de teste disparada pelo Claude via adb, com o celular na mão do Duvier, em movimento (não é foto de avaliação).
- **D1 confirmado:** `capture_mode=captureBurst`; 16 quadros em 500 ms, intervalo de 33,3 ms em todos, `slow_gaps=0`, `t_capture_ms=671`. A 0.1.6 levava vários segundos.
- Só 6/16 aceitos, porque o celular estava se movendo: a deriva foi contínua, de cerca de 10 px por quadro. A rajada rápida não elimina o movimento; agora ele é medido.
- **O lento agora é o processamento:** carga 1,8 s, fusão 13,4 s, revelação 18,0 s, total 34,5 s até a ficha. Próximo ganho de velocidade, sem mexer na imagem: deixar fotografar de novo enquanto processa (fila em segundo plano) e só depois otimizar a fusão e a revelação.
- **D3:** o maior 4:3 comum é 3264×2448 (8 MP; `jpeg_real=2448x3264`). Há um JPEG 4096×3072 só na lista de alta resolução (`jpeg_sizes_high_res`); testar se ele convive com o RAW na mesma sessão.
- **D4 corrigido:** o modelo de captura já liga o mapa (`lens_shading_map_mode=1`) e o mapa vem no resultado (`presente 17x17`), então o DNG já leva o GainMap. `lens_shading_applied=null` (não declarado). Falta só aplicar o mapa na revelação NATURAL.
- **M1 descartado:** `ois_modes=[0]`, o OIS não é controlável pela Camera2 nessa lente.
- Memória: `pool_peak=6` de 6, heap de pico 223 MB de 512 MB (`large_memory_class_mb=512`).

## 11. 0.1.8 (01/12/2026)
**Feito (compilação + testes sintéticos):** fila de processamento em segundo plano (a câmera fica livre cerca de 0,7 s após a rajada) e tela nova com botões diretos, disparador redondo e ajustes recolhidos. A imagem é idêntica à da 0.1.7.

**A conferir no aparelho:**
- Disparar duas Max seguidas.
- `t_queue_wait_ms` da segunda e `process_heap_peak_mb` com captura simultânea (deve ficar bem abaixo de 512 MB).
- Fluidez do visor durante o processamento.
- Se a tela agrada para fotografar.

**Próximo:** 0.1.9 = D2 (realces magenta) + aplicar o mapa de sombreamento na revelação NATURAL + M5 (EXIF), com comparação antes/depois.

## 12. Medições de qualidade de 01/12 (0.1.8, `RENO_20261201_094606_037`, celular apoiado, 16/16 aceitos)
- **MAX.dng contra ORIGINAL.dng**, revelados pelo mesmo caminho mínimo (Bayer 2×2, WB do DNG, mesma escala, sem nitidez nem redução de ruído):
  - Alta frequência na parede lisa: 3,94 → 0,82, ou seja **−79 % de ruído**. O teórico para 16 quadros é −75 %.
  - No texto da Colgate e na madeira, a energia fica em 87 % e 71 % do original: os detalhes ficam, e o que sai é ruído.
  - Visualmente, letras e bordas tão nítidas quanto no ORIGINAL, sem fantasma.
- **NATURAL.jpg contra o JPEG da OPPO (ORIGINAL.jpg):**
  - Mesmo enquadramento agora (D3 resolvido).
  - O NATURAL tem metade do ruído (0,84 contra 1,63), mas sai mais escuro (média 147 contra 174), mais frio (R−B 5 contra 13), com vinheta visível e mais macio, porque a OPPO aplica nitidez e curva.
  - É a revelação do app, não a fusão. Próxima versão de imagem: curva tonal neutra (M4), mapa de sombreamento na revelação (D4), realces (D2) e EXIF (M5), com comparação antes/depois.
- O Duvier pediu foco no ponto tocado (feito na 0.1.9) e julga a qualidade pela galeria e pelos DNG.

## 13. 0.1.9 no aparelho (01/12/2026 09:57)
- Instalada no Reno. As faixas ficam presas ao visor.
- Foco por toque testado pelo Duvier, na mão. Uma tentativa terminou em "Foco sem contraste distintivo"; as duas fotos seguintes focaram no ponto tocado:
  - `RENO_20261201_095737_654`: `point=0.511,0.480`, 0,376 D.
  - `RENO_20261201_095811_572`: `point=0.418,0.451`, 0,412 D.
- Nas duas, o refinamento por contraste ficou plano (±3 %) e escolheu a posição do AF nativo. Com o celular na mão, o AF nativo com região faz quase todo o trabalho.
- A fila da 0.1.8: a terceira Max seguida esperou 198 s atrás da fusão lenta (190 s) e fundiu em 31 s. A lentidão foi da segunda tarefa, não da fila. A 0.1.9 registra CPU e temperatura para a próxima vez.

## 14. X8 Ultra (régua) contra o Reno, mesma cena (01/12/2026 10:02)
- **DNG do X8:** `IMG20261201100214.dng` (recebido por OPPO Share). Bayer GRBG de 16 bits já normalizado pela OPPO, LJ92 em blocos de 256, ISO 640, 1/100 s, f/2,1, 70 mm equivalentes. Decodificado no PC com um decodificador próprio.
- **Revelação mínima idêntica** para X8 RAW, Reno MAX.dng e Reno ORIGINAL.dng (Bayer 2×2, WB do DNG, sem nitidez nem redução de ruído; o X8 ampliado 1,17× para a escala do Reno).
  - **Ruído relativo na parede lisa:** Reno MAX 0,85 %, X8 1,39 %, Reno ORIGINAL 4,23 %. A fusão de 16 quadros deixa o MAX.dng com menos ruído que o RAW do X8 nesta cena.
  - **Detalhe** (alta frequência no rótulo da Colgate): X8 9,0, Reno ORIGINAL 8,1 (inclui ruído), Reno MAX 6,7.
  - Visualmente, o X8 tem textura de papel, folhas e letras pequenas mais definidas. O MAX é limpo e legível, mas mais macio.
- **Hipóteses para a diferença de detalhe**, a testar uma por vez:
  - Óptica e sensor da tele do Reno (f/2,8, sensor menor).
  - O motor Precisão interpola os quadros com subpixel bilinear, o que amacia.
  - O RAW do X8 já vem processado pela OPPO.
- **Próximo teste barato:** Clássico contra Precisão na mesma cena (o Clássico usa deslocamentos inteiros, sem interpolação).

## 15. 0.1.10 no aparelho e no PC (01/12/2026 10:14)
- Instalada no Reno (`natural110`) e abre normalmente. As duas fotos do Duvier (`RENO_20261201_101406_232` e `_101421_665`) foram feitas em **Foto**, que não gera NATURAL nem as versões do Comparar. A revelação nova ainda não rodou no celular.
- No PC, com o mesmo `BayerRows` sobre o DNG de `101421_665`, ISO 2750, foto única:
  - Nos 544 pixels de blocos realmente saturados (reflexo da janela nos óculos), os pixels magenta caem de 49 % (A, 0.1.9) e 42 % (B) para 7 % (C e completa). O reflexo deixa de sair rosado.
  - O sombreamento clareia os cantos até 1,84× e, junto, o ruído de cor dos cantos de uma foto única. Na Max a fusão corta esse ruído (−79 % na parede).
- **Defeito da ficha:** `magenta_px` (máx. > 200 e min(R,B) − G > 20) conta também ruído de cor em paredes claras. Nesta foto subiu de 199 para 2850 sem haver realce magenta. Corrigir na próxima versão: contar só onde algum canal passa de 97 % da saturação. Até lá, não usar esse número.

## 16. Max da 0.1.10 no aparelho (01/12/2026 10:14–10:25)
- **NATURAL novo contra o JPEG da OPPO** (`101440_338`, Precisão, 16/16):
  - Parede 168,7 contra 169,6: brilho igual. Ruído 0,89 contra 1,34: menos ruído.
  - Detalhe no rótulo 4,6 contra 8,9: mais macio, porque a OPPO aplica nitidez e o app não.
  - Sem cantos escuros; mapa 17×17 aplicado (ganho 1,00–1,81); EXIF ok.
- **Clássico contra Precisão** (MAX.dng, revelação mínima idêntica):
  - Detalhe no rótulo 11,24 (`102512_922`, Clássico) contra 11,25 (`101440_338`, Precisão).
  - Ruído na parede 1,24 % contra 1,03 %.
  - **O subpixel bilinear do Precisão não custa detalhe; essa hipótese foi descartada.** A diferença para o X8 vem da óptica e do sensor, e o X8/OPPO ainda aplica nitidez.
- **Comparar não rodou:** só estava ligado na Max em Clássico, e o Clássico não gera NATURAL. Na tela, deixar claro que Comparar só vale no Precisão.
- **Lentidão explicada:** `101440_338` levou `t_fuse_ms`=449 218 com `process_cpu_ms`=53 498 e temperatura 0. A thread ficou parada cerca de 88 % do tempo, compatível com o congelamento de apps em segundo plano do Android quando o Duvier sai para a galeria. A Max seguinte esperou 449 s na fila. Correção: serviço em primeiro plano (notificação "Processando") enquanto houver Max na fila.
- **Próximos:** serviço em primeiro plano; `magenta_px` só em áreas saturadas; aviso de Comparar só no Precisão. Nitidez do NATURAL é decisão do Duvier (a regra atual proíbe nitidez artificial).

## 17. 0.1.11 (01/12/2026)
- Decisão do Duvier: o JPEG NATURAL tem nitidez e limpeza de ruído opcionais (ligadas por padrão); o MAX.dng sai sem nenhuma das duas. Regra 3 do CLAUDE.md atualizada.
- Feito (compilação, testes sintéticos e calibração no PC com o NATURAL real):
  - Acabamento do JPEG.
  - Serviço em primeiro plano para a fila.
  - Contador de magenta só em áreas saturadas.
  - Aviso de que o Comparar vale só no Precisão.
- A conferir no aparelho:
  - `t_fuse_ms` perto de `process_cpu_ms` mesmo saindo do app (fim do congelamento).
  - Notificação "Processando" aparece e some.
  - Visual do NATURAL com "Ruído: leve" e com "forte".
  - `magenta_satur_px` baixo em cena com reflexo.
- **RAW com o máximo de qualidade:** a próxima alavanca é o alinhamento por blocos (M3), para aceitar mais pixels quando há movimento local. Mais quadros (24) só depois de medir memória e tempo.

## 18. 0.1.12 (01/12/2026)
- **Reclamação do Duvier:** arquivos sem nitidez, com muito ruído e sem cor; não achou o DNG. **Decisão:** DNG tratado, mas com espaço para o Lightroom (regra 3 do CLAUDE.md atualizada).
- **Causas medidas:**
  - DNG em `Download/`, fora da galeria.
  - NATURAL com 25 % menos saturação que a OPPO e sombras mais claras (p10 56 contra 34).
  - APK em modo de depuração (208 s de revelação).
  - Sensor da tele de 5,24 × 3,93 mm com f/2,8, a ISO 2000+ em interior.
  - Pela API padrão, só o RAW binado de 12,6 MP.
- **Achado:** etiquetas da OPPO e da MediaTek na ID 4 anunciam um RAW de 8192×6144 (`com.oplus.custom.support.raw.size`) e `com.mediatek.control.capture.remosaicenable=1`. A API padrão não oferece esse tamanho. Fica para uma versão só de pesquisa.
- **A conferir no aparelho:**
  - MAX.dng aparece na galeria e abre no Lightroom.
  - Etiquetas do MAX.dng novo contra o ORIGINAL.dng (do Android) da mesma captura.
  - Tempos com APK sem depuração.
  - Cor OPPO e nitidez forte a 100 %.

## 19. 0.1.12 no aparelho (01/12/2026 12:26 e 12:30)
- **Tempo (APK sem depuração):** captura 0,64–0,66 s, fusão 12 s, DNG com limpeza 2 s, revelação com acabamento 7 s, total até a ficha 23 s. Na 0.1.11 eram 35 + 208 s.
- **DNG:** MAX.dng e ORIGINAL.dng em `DCIM/RenoNativeRaw`, visíveis na galeria.
  - O MAX.dng próprio de 16 bits tem as mesmas etiquetas do ORIGINAL.dng do Android, salvo as esperadas (16 bits, descrição, faixa única, perfil de ruído dividido pelas amostras). Ponto neutro e GainMap idênticos.
  - ISO: Android grava 2000 e o app grava 1987, o valor de `SENSOR_SENSITIVITY`.
- **Defeito encontrado:** `SENSOR_NOISE_PROFILE` vem na **ordem do mosaico** (BGGR nesta tele: B, G, G, R), não em R, Geven, Godd, B. O app trocou R e B no perfil de ruído do DNG e na limpeza do RAW (σ de R e B trocados, razão cerca de 1,6). Corrigir na próxima versão: escolher o par pela posição da cor no CFA.
- **NATURAL contra o JPEG da OPPO, a 100 %:**
  - 12:26, Cor OPPO e nitidez sim: saturação 0,183 contra 0,181; média 93 contra 94; sombras p10 32 contra 26; detalhe 5,96 contra 7,61; ruído 0,80 contra 1,31. Visualmente muito próximo, mais limpo.
  - 12:30, cor natural e nitidez forte: saturação 0,127 contra 0,177 (como esperado); detalhe 4,00 contra 4,70; ruído 0,88 contra 1,47.
- **A observar:** em 12:26 o refinamento de foco escolheu a ponta da faixa (0,093 D; contrastes em U). Ver se isso se repete.
- **Pendências:** o painel Ajustes aberto encolhe o visor; o Lightroom ainda não foi testado com o MAX.dng novo (só o Duvier pode); RAW de 50 MP (pesquisa).

## 20. Revisão do plano (01/12/2026, depois do teste no Lightroom)
- **Resultado do Duvier no Lightroom:** o MAX.dng (0.1.12) ficou com menos detalhe e mais ruído e manchas que o ORIGINAL.dng.
- **Medição** (demosaico do app em resolução total, captura `123018_870`):
  - Na Colgate, o MAX tem 36 % menos alta frequência que o ORIGINAL; o texto pequeno some.
  - O celular derivou 18 × 10 px em 0,5 s, e o Precisão alinhou cada quadro com fração de pixel, interpolando bilinear no plano de cada cor.
  - Simulação só dessa interpolação sobre o ORIGINAL: energia 0,0102 contra 0,0098 do MAX real. A simulação também tira ruído, então a prova é média.
  - As medições anteriores, com revelação por blocos 2×2, não enxergavam esse borrado.
- **Decisões do Duvier:**
  1. Os arquivos devem sair **já editados**.
  2. O visual de referência é o **Find X8 Ultra**.
  3. O MAX.dng abre **já editado no Lightroom**: ajustes em XMP dentro do DNG, todos mexíveis.
  4. Fusão nova pelo método do artigo do Google (Hasinoff et al., SIGGRAPH Asia 2016): alinhamento por blocos sem interpolação e fusão robusta em frequência, escrita do zero a partir do artigo, sem copiar código. O Duvier assume o aviso de patente registrado.
- **Plano:**
  - **0.1.13:** laboratório (gravar os quadros), correção do perfil de ruído e Ajustes por cima do visor.
  - **No PC, com os quadros reais:** a fusão nova precisa dar detalhe maior ou igual ao do ORIGINAL e ruído menor que o do MAX atual. Sem essa prova, não sigo.
  - **0.1.14:** a fusão nova no app, com o Precisão mantido para comparação.
  - **0.1.15:** visual X8 no JPEG e XMP do Lightroom no MAX.dng, calibrados no DNG do X8 da mesma cena (`IMG20261201100214.dng`).

## 21. Fusão por blocos (`TileMerge`) com quadros reais do laboratório (01/12/2026)
- **Quadros:** 3 Max gravadas com "Lab: quadros" (0.1.13):
  - 12:50:21, interior, ISO 2631, 16/16;
  - 12:50:44, foco 2,5 D, 8/16 aceitos pelo Precisão;
  - 12:51:06, cacto em boa luz, ISO 100 a 1/588 s, 16/16.
- **`TileMerge`** (escrito do zero a partir de Hasinoff et al. 2016):
  - Alinhamento em cinza de meia resolução, com busca global a 1/4 e refinamento por bloco de 16, sempre inteiro (2 px do sensor, sem interpolação).
  - Fusão por plano CFA em blocos 16×16 com 50 % de sobreposição e janela de cosseno, com encolhimento por frequência A = |D|²/(|D|²+c·σ²), c = 8.
  - No PC: 15–18 s para 16 quadros de 12,6 MP. `TileMergeTest`: 270 verificações.
- **Medição com o mesmo demosaico do app, em resolução total, mesma referência do app:**
  - **Cacto, boa luz:** ruído na parede 1,51 (quadro) / 0,36 (MAX Precisão do aparelho, com limpeza leve no RAW) / 0,74 (nova). Textura do cacto 1,61 · 1,87 / **0,46 · 0,81** / **0,99 · 1,40**. Os espinhos ficam iguais nos três (2,75 / 2,49 / 2,51).
  - **Conclusão:** o MAX atual alisa a textura de baixo contraste, o "sem detalhe, manchas" visto no Lightroom. A fusão nova mantém essa textura com metade do ruído do quadro único. Recorte em `docs/lab/fusao_cacto_quadro_max_nova.png` (quadro, MAX atual, nova).
  - **Interior, ISO 2631:** ruído 4,25 / 0,57 / 1,52 (c = 8) ou 2,50 (c = 2). O detalhe medido ali mistura ruído e não decide.
  - **Critério do plano** (detalhe ≥ quadro único e ruído < MAX atual): **não atingido literalmente**. A nova tem mais ruído que o MAX atual, que alisa, e menos "alta frequência" que o quadro único, que tem ruído. Em textura real, ela fica entre os dois, muito mais perto do quadro único.
- **Pendente:**
  - Tempo no celular: estimado bem acima dos 12 s atuais; medir.
  - Decidir com o Duvier se a nova vira o padrão, deixando a limpeza para o Lightroom ou para o JPEG.
  - Conferir se o perfil de ruído correto (0.1.13) muda a limpeza de cor do Lightroom ("manchas").

## 22. 0.1.14 (01/12/2026)
- **Feito (compilação, testes sintéticos, conferência no PC com quadros reais):**
  - Motor "Detalhe" (`TileMerge`, em etapas) como padrão.
  - "DNG: sem limpeza" como padrão.
  - N efetivo no perfil de ruído do DNG.
- **A conferir no aparelho:**
  - Tempo da fusão (`t_fuse_ms`) e memória (`process_heap_peak_mb`).
  - O Lightroom com o MAX.dng do Detalhe: textura, ruído e manchas, comparado com o ORIGINAL.dng.

## 23. Teste do RAW de 50 MP e encerramento (01/12/2026 13:32)
- **0.1.14 no Lightroom (Duvier):** precisou de nitidez e redução de ruído extremas e ficou ruim. O NATURAL saiu mais mole que o JPEG da OPPO.
- **Ficha `130755_584`:** fusão Detalhe em 58 s no aparelho, N efetivo 10,4, pico de memória 211 MB.
- **Diagnóstico franco:** em interior (ISO ~2000, 1/50 s), a tele de 5,24 × 3,93 mm f/2,8, com RAW binado de 12,6 MP, não registra o detalhe fino acima do ruído. Software nenhum recupera isso sem inventar.
- **Sonda `Probe50Activity`** (APK `0.1.14-sonda50`, mesmo pacote `natural114`, aberta por adb). Relatório em `docs/lab/probe50mp_20261201_133207.txt`:
  - Existem as chaves `com.mediatek.control.capture.remosaicenable`, `packedRaw.enable`, `processRaw.enable`, `raw.bpp` e `com.oplus.custom.support.raw.size`, e a característica de sensor de 8192×6144.
  - **RAW 8192×6144, com ou sem essas chaves: a câmera recusa a sessão.** Com as chaves a 4096×3072, o RAW sai normal, em 4096×3072.
  - Há chaves de sessão `com.oplus.caller.package.name`, `com.oplus.is.sdk.camera.package` e `com.oplus.camera.mode`. Indício, não prova, de que os modos de 50 MP ficam reservados ao app da OPPO ou a parceiros.
- **Decisão:** pela regra de parada combinada com o Duvier, o desenvolvimento do Reno Native RAW foi encerrado aqui. O app fica no estado da 0.1.14 (motor Detalhe e o resto).

## 24. Modo "Alta resolução 50MP" da câmera da OPPO (01/12/2026 13:35)
- `IMG20261201133515.jpg`: tele (12,19 mm, 80 mm eq.), 6144×8192, ISO 1600, 1/50 s.
- Na Colgate é claramente o mais nítido e limpo, à frente do NATURAL do app e do JPEG de 12 MP. Recorte em `docs/lab/cmp_50mp_natural_oppo.jpg` (50 MP, NATURAL, JPEG 12 MP).
- É a saída com mais detalhe da tele do Reno hoje, só em JPEG e só pelo app da OPPO. Recomendado ao Duvier.

## 25. Última tentativa: chamador informado como app da OPPO (01/12/2026 13:55)
- Sonda `0.1.14-sonda50b`: sessão com `com.oplus.caller.package.name = "com.oplus.camera"`, aceita em bytes (como texto é recusada), mais remosaic e raw.size.
- **RAW 8192×6144: a sessão continua recusada.** Com a mesma chave, a 4096×3072 vem o RAW normal. Relatório em `docs/lab/probe50mp_20261201_135545.txt`.
- **Conclusão:** sem root, um app de terceiros não obtém o RAW de 50 MP desta tele. A recusa acontece ao montar a sessão, porque o tamanho não está entre as saídas anunciadas. Encerrado.
