# Prompts para colar no Claude Code — Reno Native RAW

Os arquivos `RenoNativeRaw/CLAUDE.md` e `RenoNativeRaw/docs/BRIEFING_CLAUDE_CODE.md` já estão nesta
branch (`codex/reno-native-raw`). Abra o Claude Code no repositório `alexduvier-svg/the-natural-cam`,
nesta branch, e cole os prompts abaixo na ordem. Esforço: planejar em medium e executar em high.

---

## Prompt 1 — Planejamento (colar primeiro)

Trabalhe na branch `codex/reno-native-raw`, pasta `RenoNativeRaw/`. Leia `RenoNativeRaw/CLAUDE.md`,
`RenoNativeRaw/docs/BRIEFING_CLAUDE_CODE.md` e `RenoNativeRaw/docs/RELATORIO_TECNICO.md`, depois o
código em `app/src/main/java/br/com/duvier/renonativeraw/`.

Para que serve: preparar a versão 0.1.7 do Reno Native RAW, que corrige a captura Max RAW (D1),
a proporção do JPEG (D3) e completa a ficha técnica (M7) descritas no briefing.

Antes de mudar código: confirme ou corrija cada defeito D1–D4 do briefing lendo o código, diga
o que concorda e o que discorda, e me apresente o plano da 0.1.7 (arquivos, funções, testes
sintéticos novos, novo applicationId proposto, riscos de memória). Não comece o trabalho ainda.

---

## Prompt 2 — Execução da 0.1.7 (depois de aprovar o plano)

Pedido: implemente a 0.1.7 conforme o plano aprovado: rajada RAW capturada de uma vez
(`captureBurst` ou buffer da prévia), JPEG só no primeiro quadro, JPEG com a mesma proporção do
RAW, e ficha com timestamps por quadro, intervalo médio, tempo total, tamanho do JPEG e memória.

Quem usa: eu, no Reno16 Pro (CPH2863), comparando com a câmera da OPPO a 100 %.

O que não pode falhar:
- Fusão e revelação continuam idênticas à 0.1.6, para que eu veja só o efeito da captura nova.
- O DNG ORIGINAL continua intacto e com os metadados do próprio quadro.
- Sem travamento por falta de memória: meça e limite o número de buffers.

Definição de pronto: compila; testes antigos e novos passam; versionCode 8, versionName
`0.1.7-teste`, applicationId aprovado; seção 0.1.7 no README; briefing atualizado; commit e push
na branch; APK de debug com SHA-256 informado.

Como trabalhar: não pare enquanto faltar alguma parte. Se aparecer erro, descubra a causa e
resolva. Siga com tudo o que não depende de mim; pergunte só as decisões em aberto.

Prova: só diga que algo está pronto se viu pronto. Separe compilação, teste sintético e o que
depende de foto no aparelho (isso eu faço).

Relatório final: comece pelo resultado, em frases curtas: o que ficou pronto, o que foi
conferido e como, o que ficou de fora e por quê, e quais fotos eu devo fazer para validar.

---

## Prompt 3 — 0.1.8 (só depois de eu aprovar a 0.1.7 em foto real)

Implemente D2 (realces sem magenta), D4 (mapa de sombreamento da lente no DNG e na revelação) e
M5 (EXIF no NATURAL.jpg) do briefing, com o mesmo formato de entrega do Prompt 2. Crie teste
sintético com mancha branca estourada que exija saída neutra, e teste do mapa de sombreamento
com vinheta sintética. A captura da 0.1.7 não muda.
