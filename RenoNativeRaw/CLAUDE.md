# CLAUDE.md — Reno Native RAW (branch `codex/reno-native-raw`, pasta `RenoNativeRaw/`)

## O que é
App Android experimental, separado do Natural Cam, que captura RAW (DNG) pela Camera2 da
**teleobjetiva ID 4** do OPPO Reno16 Pro (CPH2863): 12,19 mm, f/2.8, RAW_SENSOR 4096×3072
(saída binada de um sensor de 50 MP; a OPPO declara OIS de 2 eixos nessa lente). Faz fusão
própria de vários RAW ("Max RAW", motores Clássico e Precisão) e revela um JPEG "NATURAL".
Pacote atual: `br.com.duvier.renonativeraw.natural112`, versão `0.1.12-teste` (versionCode 13).
Código: `app/src/main/java/br/com/duvier/renonativeraw/` (Java, sem dependências externas).

## Para quem
O Duvier: fotógrafo mobile premiado e embaixador OPPO. Julga cada versão a 100 % em fotos
reais, comparando com a câmera original da OPPO e com o Find X8 Ultra. Régua: textura do
Find X8 Ultra, cor e pele naturais; o app não pode inventar cores nem detalhes.

## O que não pode falhar
1. **Foto pior que a câmera original reprova a entrega**, mesmo com código correto. Por isso
   toda mudança de imagem precisa de comparação antes/depois na mesma cena.
2. **A fotografia diurna é a referência.** Nenhuma melhoria noturna pode piorar o dia.
3. **Nada de dados inventados:** sem IA generativa, sem cores criadas. O DNG ORIGINAL sai
   intacto; fusão e revelação são arquivos separados. **Decisões do Duvier em 01/12/2026:** o
   MAX.dng sai **tratado, com espaço para o Lightroom**: 16 bits (fusão sem arredondar), limpeza
   leve de ruído no próprio RAW (opção "DNG"), sombreamento/cor/WB só como metadados; **sem**
   nitidez, saturação ou curva no DNG. O JPEG NATURAL tem nitidez (sim/forte/não), limpeza de
   ruído (leve/forte/sem) e "Cor OPPO" opcionais, ligadas por padrão. Os DNG ficam no DCIM.
4. **Sem troca silenciosa de lente:** se a ID 4 não abrir, avise; não use a principal.

## Estado e diagnóstico
Leia antes de começar: `docs/RELATORIO_TECNICO.md` (histórico 0.1.0–0.1.6) e
`docs/BRIEFING_CLAUDE_CODE.md` (diagnóstico de 01/12/2026 com os defeitos confirmados no
código, as hipóteses e o plano 0.2). Ao terminar uma tarefa, acrescente uma seção da versão
no `README.md` e atualize o briefing (o que foi feito, o que falta).

## Compilar e testar
`bash ClaraCam/gradlew -p RenoNativeRaw --no-daemon assembleRelease` (APK sem depuração, assinado com a chave de desenvolvimento; desde a 0.1.12) (a partir da raiz do repositório).
Os testes em `RenoNativeRaw/tests/` são verificações aritméticas sintéticas em Java puro:
compile e rode cada um com `javac`/`java` junto da classe testada. Crie testes sintéticos
novos para toda função de imagem que mudar (Bayer, fusão, revelação, realces).

## Aprovações
Peça meu OK antes de:
- comandar a tela do celular por adb ou instalar no aparelho;
- desinstalar app, limpar dados ou apagar fotos e arquivos;
- trocar `applicationId` (cada versão de teste usa um ID próprio para conviver com as
  anteriores: proponha o novo ID e espere o OK), mudar assinatura ou baixar `versionCode`;
- copiar ou adaptar código GPL/AGPL (MotionCam é GPL-3.0; hdrplus-python é AGPL-3.0 e tem
  aviso de patente). Esses projetos servem só como leitura e laboratório;
- push no `main` ou push forçado.

Não precisam de OK: compilar, rodar e criar testes, criar cenas sintéticas no PC, refatorar,
subir `versionCode`, atualizar README e briefing, commit e push na branch de trabalho.

## Como trabalhar
Não pare enquanto faltar parte do que foi pedido. Se aparecer erro, descubra a causa e
resolva. Siga com tudo o que não depende de mim; pergunte só as decisões em aberto.
Uma mudança de imagem por versão sempre que possível, para que o efeito de cada uma seja
isolável na comparação. Registre na ficha `.txt` de cada captura tudo o que permitir
diagnosticar depois (timestamps por quadro, intervalo entre quadros, OIS, shading, tempos).

## Prova
Só diga que algo está pronto se viu pronto. Separe sempre o nível do teste: compilação,
teste sintético, inspeção do APK, teste físico no OPPO (este último só eu faço; nunca
afirme que houve). O que não deu para conferir, diga que não conferiu e por quê.
Entrega de APK: versionName e versionCode inequívocos, applicationId, SHA-256, assinatura
coerente com a versão anterior quando for atualização, e o arquivo pronto para baixar.

## Relatório final
Comece pelo resultado, em frases curtas: o que ficou pronto, o que foi conferido e como,
o que ficou de fora e por quê, e o que eu preciso fotografar para validar.
