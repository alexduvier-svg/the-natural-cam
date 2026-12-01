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