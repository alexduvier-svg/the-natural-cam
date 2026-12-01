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
