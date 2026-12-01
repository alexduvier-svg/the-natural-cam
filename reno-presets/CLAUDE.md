# Presets do Lightroom para o OPPO Reno16 Pro — comece aqui

Pasta feita em 01/12/2026 para o Duvier continuar o trabalho com o Claude fora do PC. Responda sempre em português.

## O que existe
- `gerar_presets.py` → 4 presets "Reno16 Pro" (`presets/`, `Reno16Pro_presets_Lightroom.zip`). Já importados no Lightroom do celular.
- `gerar_estilos.py` → 80 presets (`estilos/`, `Reno16Pro_Portraits_e_Styles.zip`). Importados no Lightroom do celular em 01/12:
  - **Reno Portraits** (9): retrato, foco em pele negra; sobrancelhas, pálpebras e lábios naturais.
  - **Reno Styles · <família>** (71): os 67 estilos do X Cam (lidos de `StyleCatalog.java`, cópia do app) traduzidos para
    o Lightroom, mais 4 de inspiração (Alex Webb, Steve McCurry).
- `GUIA-RETRATOS.md`: como combinar Lightroom, Snapseed e Facetune em retratos. `LEIA-ME.txt`: os 4 presets antigos.

## Como criar ou mudar presets
1. Edite as listas em `gerar_estilos.py` (retratos em `PORTRAITS`, extras em `EXTRA_STYLES`) ou em `gerar_presets.py`.
2. Rode `python gerar_estilos.py` (ou `gerar_presets.py`): regenera os `.xmp` e o `.zip`.
3. No celular: Lightroom → abrir uma foto → Predefinições → ⋮ → Importar predefinições → escolher o `.zip`.
   O Lightroom recusa preset duplicado (mesmo UUID/nome): para atualizar, apague o grupo antigo antes ou mude o nome.
   O `GUIA-RETRATOS.md` dentro do zip aparece como "1 inválido" — é normal.

## Regras do formato
- XMP com `crs:` (ProcessVersion 11.0, PresetType Normal). Nome, grupo e descrição passam por `xml.sax.saxutils.escape`
  (o "&" de "P&B" quebrava o XML).
- Grupos com prefixo "Reno" para ficarem juntos na aba "Suas".
- Os valores são ponto de partida medido, não conferido na tela do Lightroom: sempre testar numa foto real.

## Contexto
- O Reno Native RAW (app desta branch, pasta `RenoNativeRaw/`) foi **encerrado** em 01/12: sem root não há o RAW de 50 MP.
  Recomendação vigente: fotografar com a câmera da OPPO (Retrato ou Alta resolução 50 MP na tele 3,5×) e editar com estes presets.
- Snapseed não importa arquivos de preset (Looks são criados no app); o guia traz as receitas.
