"""Gera os presets "Reno Portraits" e "Reno Styles" (Lightroom .xmp) para o OPPO Reno16 Pro.

- Reno Portraits: retrato com foco em pele negra, luz, textura e suavização; feitos para os arquivos
  do modo Retrato e do Alta resolução 50 MP do Reno (JPEG já processado: ajustes moderados).
- Reno Styles: tradução dos estilos do X Cam (StyleCatalog.java: contraste, saturação, calor, pretos,
  ombro dos realces, mistura P&B, textura, clareza, grão, vinheta) + Alex Webb e Steve McCurry.
Valores de partida; o Lightroom não foi aberto para conferir.
"""
import io, os, re, uuid, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
INT_KEYS_UNSIGNED = {'Sharpness', 'SharpenDetail', 'SharpenEdgeMasking', 'LuminanceSmoothing', 'ColorNoiseReduction', 'GrainAmount',
                     'GrainSize', 'GrainFrequency', 'SplitToningShadowHue', 'SplitToningShadowSaturation', 'SplitToningHighlightHue',
                     'SplitToningHighlightSaturation', 'PostCropVignetteMidpoint', 'PostCropVignetteFeather', 'PostCropVignetteRoundness'}

def fmt(k, v):
    if isinstance(v, bool):
        return 'True' if v else 'False'
    if k == 'Exposure2012':
        return f'{v:+.2f}'
    if k == 'SharpenRadius':
        return f'{v:+.1f}'
    v = int(round(v))
    return str(v) if k in INT_KEYS_UNSIGNED else f'{v:+d}'

def xmp(name, group, desc, s):
    from xml.sax.saxutils import escape
    name, group, desc = escape(name), escape(group), escape(desc)
    attrs = '\n'.join(f'   crs:{k}="{fmt(k, v)}"' for k, v in s.items())
    li = lambda t: f'    <rdf:Alt>\n     <rdf:li xml:lang="x-default">{t}</rdf:li>\n    </rdf:Alt>'
    return f'''<x:xmpmeta xmlns:x="adobe:ns:meta/" x:xmptk="Adobe XMP Core 7.0-c000 1.000000">
 <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
  <rdf:Description rdf:about=""
    xmlns:crs="http://ns.adobe.com/camera-raw-settings/1.0/"
   crs:PresetType="Normal"
   crs:Cluster=""
   crs:UUID="{uuid.uuid4().hex.upper()}"
   crs:SupportsAmount="False"
   crs:SupportsColor="True"
   crs:SupportsMonochrome="True"
   crs:SupportsHighDynamicRange="True"
   crs:SupportsNormalDynamicRange="True"
   crs:SupportsSceneReferred="True"
   crs:SupportsOutputReferred="True"
   crs:CameraModelRestriction=""
   crs:Copyright=""
   crs:ContactInfo=""
   crs:Version="15.0"
   crs:ProcessVersion="11.0"
{attrs}
   crs:HasSettings="True">
   <crs:Name>
{li(name)}
   </crs:Name>
   <crs:Group>
{li(group)}
   </crs:Group>
   <crs:Description>
{li(desc)}
   </crs:Description>
  </rdf:Description>
 </rdf:RDF>
</x:xmpmeta>
'''

# ---------------- Reno Portraits ----------------
# Base comum de retrato: sem nitidez agressiva, máscara de borda alta (não afia poros nem pelos finos),
# grão fino para tirar o "plástico" da limpeza de ruído da OPPO.
PB = {'Sharpness': 18, 'SharpenRadius': 0.8, 'SharpenDetail': 12, 'SharpenEdgeMasking': 65, 'GrainAmount': 5, 'GrainSize': 12, 'GrainFrequency': 60}
PORTRAITS = [
    ('RP 1 · Pele negra · Natural rica', 'Pele negra profunda e real: realces contidos (sem brilho estourado), sombras abertas sem acinzentar, cor quente e densa.',
     {**PB, 'Exposure2012': 0.05, 'Contrast2012': 6, 'Highlights2012': -32, 'Shadows2012': 12, 'Whites2012': -12, 'Blacks2012': -6,
      'Texture': 6, 'Clarity2012': 0, 'Vibrance': 8, 'Saturation': 0, 'IncrementalTemperature': 3,
      'SaturationAdjustmentOrange': 4, 'LuminanceAdjustmentOrange': 4, 'SaturationAdjustmentRed': -3, 'HueAdjustmentOrange': -2}),
    ('RP 2 · Pele negra · Brilho de estúdio', 'Pele negra com brilho especular controlado (testa, nariz, maçãs), como em beauty de estúdio; volume pela luz.',
     {**PB, 'Exposure2012': 0.0, 'Contrast2012': 12, 'Highlights2012': -18, 'Shadows2012': 6, 'Whites2012': 4, 'Blacks2012': -10,
      'Texture': 4, 'Clarity2012': -4, 'Dehaze': 3, 'Vibrance': 6, 'Saturation': 0,
      'LuminanceAdjustmentOrange': 6, 'SaturationAdjustmentOrange': 2, 'SaturationAdjustmentRed': -4}),
    ('RP 3 · Pele negra · Low-key dramático', 'Fundo escuro, luz lateral, pele com textura e cor contida (referência de retrato de autor tipo Joey L).',
     {**PB, 'Exposure2012': -0.30, 'Contrast2012': 16, 'Highlights2012': -22, 'Shadows2012': -4, 'Whites2012': -6, 'Blacks2012': -16,
      'Texture': 14, 'Clarity2012': 8, 'Vibrance': 0, 'Saturation': -10, 'PostCropVignetteAmount': -16, 'PostCropVignetteMidpoint': 40,
      'PostCropVignetteFeather': 70, 'SplitToningShadowHue': 30, 'SplitToningShadowSaturation': 6, 'SplitToningBalance': 0, 'GrainAmount': 8}),
    ('RP 4 · Textura de caráter', 'Rostos marcados e pele madura: rugas, poros e pelos com volume; cor dessaturada, fundo escuro (estilo retrato editorial).',
     {**PB, 'Exposure2012': -0.15, 'Contrast2012': 12, 'Highlights2012': -25, 'Shadows2012': 5, 'Whites2012': -5, 'Blacks2012': -12,
      'Texture': 28, 'Clarity2012': 14, 'Dehaze': 4, 'Vibrance': -4, 'Saturation': -14,
      'Sharpness': 32, 'SharpenRadius': 1.0, 'SharpenDetail': 30, 'SharpenEdgeMasking': 35, 'PostCropVignetteAmount': -18,
      'PostCropVignetteMidpoint': 40, 'PostCropVignetteFeather': 70, 'GrainAmount': 10}),
    ('RP 5 · Suavizar pele dura', 'Quando a pele ficar áspera ou com textura exagerada: suaviza só a microtextura, mantém contorno e cor. Melhor aplicado com máscara Pele do rosto.',
     {**PB, 'Contrast2012': -4, 'Highlights2012': -15, 'Shadows2012': 4, 'Texture': -22, 'Clarity2012': -8,
      'Sharpness': 10, 'SharpenEdgeMasking': 80, 'GrainAmount': 4}),
    ('RP 6 · Pele clara · Natural', 'Pele clara sem vermelhidão: realces suaves, cor neutra, textura real.',
     {**PB, 'Exposure2012': 0.0, 'Contrast2012': 4, 'Highlights2012': -25, 'Shadows2012': 8, 'Whites2012': -8, 'Blacks2012': -4,
      'Texture': 5, 'Vibrance': 4, 'SaturationAdjustmentOrange': -6, 'SaturationAdjustmentRed': -8, 'HueAdjustmentRed': 4}),
    ('RP 7 · Hasselblad · Cor natural', 'Cor fiel e transições suaves nas altas luzes (inspirado na ciência de cor natural da Hasselblad), microtextura fina.',
     {**PB, 'Contrast2012': 4, 'Highlights2012': -22, 'Shadows2012': 6, 'Whites2012': -10, 'Blacks2012': -4,
      'Texture': 10, 'Clarity2012': 0, 'Vibrance': 2, 'Saturation': 0}),
    ('RP 8 · Phase One · Estúdio', 'Retrato de estúdio limpo e definido: pele uniforme sem perder poros (inspirado no tratamento de pele de estúdio da Phase One).',
     {**PB, 'Contrast2012': 8, 'Highlights2012': -16, 'Shadows2012': 4, 'Whites2012': -4, 'Blacks2012': -8,
      'Texture': 8, 'Clarity2012': 3, 'Vibrance': 3, 'SaturationAdjustmentOrange': -3, 'LuminanceAdjustmentOrange': 3,
      'Sharpness': 28, 'SharpenRadius': 0.8, 'SharpenDetail': 20, 'SharpenEdgeMasking': 55}),
    ('RP 9 · P&B retrato denso', 'Preto e branco de retrato: pele com volume, pretos profundos (inspirado em Salgado).',
     {**PB, 'ConvertToGrayscale': True, 'Contrast2012': 20, 'Highlights2012': -20, 'Shadows2012': 0, 'Blacks2012': -14,
      'Texture': 18, 'Clarity2012': 12, 'GrayMixerRed': 10, 'GrayMixerOrange': 14, 'GrayMixerYellow': 4, 'GrayMixerGreen': -10,
      'GrayMixerAqua': -8, 'GrayMixerBlue': -12, 'PostCropVignetteAmount': -18, 'PostCropVignetteMidpoint': 40, 'PostCropVignetteFeather': 70, 'GrainAmount': 14}),
]

# ---------------- Reno Styles (tradução do X Cam) ----------------
COLOR_HSL = {  # matrizes de cor do X Cam -> ajustes HSL aproximados
    'NEUTRAL': {}, 'WARM': {'SaturationAdjustmentOrange': 4, 'HueAdjustmentBlue': 0},
    'CHROME': {'SaturationAdjustmentRed': 6, 'HueAdjustmentBlue': -6, 'SaturationAdjustmentAqua': 4},
    'PASTEL': {'SaturationAdjustmentRed': -6, 'SaturationAdjustmentBlue': -6, 'LuminanceAdjustmentOrange': 4},
    'KCHROME': {'SaturationAdjustmentRed': 14, 'LuminanceAdjustmentRed': -6, 'HueAdjustmentBlue': -12, 'SaturationAdjustmentAqua': 10, 'SaturationAdjustmentBlue': 6},
    'EKTAR': {'SaturationAdjustmentRed': 10, 'SaturationAdjustmentBlue': 8, 'HueAdjustmentBlue': -6},
    'TEALWARM': {'HueAdjustmentBlue': -10, 'SaturationAdjustmentOrange': 4, 'SplitToningShadowHue': 200, 'SplitToningShadowSaturation': 6},
}

def from_xcam(contrast, sat, warm, lift, shoulder, mono, mix, local=None, tone=None):
    s = {'Contrast2012': contrast * 100, 'Highlights2012': -shoulder * 300, 'Blacks2012': lift * 400 - (6 if contrast > .15 else 2),
         'Shadows2012': 4}
    if mono:
        if isinstance(mix, str): mix = {'PAN': [.30, .59, .11]}.get(mix, [.30, .59, .11])
        r, g, b = mix
        s.update({'ConvertToGrayscale': True, 'GrayMixerRed': (r - .30) * 200, 'GrayMixerOrange': (r - .30) * 120,
                  'GrayMixerYellow': (g - .59) * 100, 'GrayMixerGreen': (g - .59) * 150, 'GrayMixerAqua': (b - .11) * 150,
                  'GrayMixerBlue': (b - .11) * 400 - (r - .30) * 100, 'GrayMixerPurple': 0, 'GrayMixerMagenta': (r - .30) * 50})
    else:
        s.update({'Saturation': (sat - 1) * 70, 'Vibrance': (sat - 1) * 50, 'IncrementalTemperature': warm * 100})
        s.update(COLOR_HSL.get(mix, {}))
    if local:
        t, c, gr, v = local
        s.update({'Texture': t * 60, 'Clarity2012': c * 50})
        if gr: s.update({'GrainAmount': gr * 60, 'GrainSize': 18, 'GrainFrequency': 50})
        if v: s.update({'PostCropVignetteAmount': -v * 80, 'PostCropVignetteMidpoint': 40, 'PostCropVignetteFeather': 70})
    if tone:
        s.update(tone)
    return s

def read_xcam_styles():
    # Cópia local (vai junto no Git); se não existir, lê do X Cam vizinho no PC.
    path = os.path.join(HERE, 'StyleCatalog.java')
    if not os.path.exists(path):
        path = os.path.join(HERE, '..', 'X CAM', 'xcam', 'app', 'src', 'main', 'java', 'br', 'com', 'duvier', 'thenaturalcam', 'StyleCatalog.java')
    src = io.open(path, encoding='utf-8').read()
    out = []
    pat = re.compile(r'(?:add\(s,|new Style\()\s*"(\w+)",\s*"([^"]+)",\s*([-.\df]+),\s*([-.\df]+),\s*([-.\df]+),\s*([-.\df]+),\s*([-.\df]+),\s*(true|false),\s*(new float\[\]\{([^}]*)\}|\w+)\)'
                     r'(?:\s*\.local\(([^)]*)\))?(?:\s*\.tone\(([^)]*)\))?(?:\s*\.note\("([^"]*)"\))?')
    num = lambda x: float(x.replace('f', ''))
    for m in pat.finditer(src):
        fam, name = m.group(1), m.group(2)
        if fam == 'Original': continue
        vals = [num(m.group(i)) for i in range(3, 8)]
        mono = m.group(8) == 'true'
        mix = [num(x) for x in m.group(10).split(',')] if m.group(10) else m.group(9)
        local = [num(x) for x in m.group(11).split(',')] if m.group(11) else None
        tone = None
        if m.group(12):
            tv = [num(x) for x in m.group(12).split(',')]
            if tv[0] > 0: tone = {'SplitToningShadowHue': 38, 'SplitToningShadowSaturation': 22, 'SplitToningHighlightHue': 45, 'SplitToningHighlightSaturation': 14}
            else: tone = {'SplitToningShadowHue': 265, 'SplitToningShadowSaturation': 12}
        note = m.group(13) or f'Estilo {name} do X Cam.'
        out.append((fam, name, note, from_xcam(*vals, mono, mix, local, tone)))
    return out

EXTRA_STYLES = [  # não existem no X Cam: criados por inspiração (não reprodução de obra)
    ('Webb', 'AW · Cor e sombra', 'Inspirado em Alex Webb: cores saturadas e quentes, sombras profundas recortando a cena.',
     {'Contrast2012': 26, 'Highlights2012': -15, 'Shadows2012': -18, 'Blacks2012': -20, 'Vibrance': 14, 'Saturation': 16,
      'IncrementalTemperature': 6, 'SaturationAdjustmentRed': 10, 'SaturationAdjustmentOrange': 8, 'HueAdjustmentBlue': -6, 'Clarity2012': 6}),
    ('Webb', 'AW · Sol tropical', 'Luz dura de meio-dia: vermelho, amarelo e azul fortes, pretos fechados.',
     {'Contrast2012': 30, 'Highlights2012': -20, 'Shadows2012': -22, 'Blacks2012': -24, 'Vibrance': 18, 'Saturation': 20,
      'IncrementalTemperature': 8, 'SaturationAdjustmentYellow': 10, 'SaturationAdjustmentBlue': 10, 'Dehaze': 4}),
    ('McCurry', 'SM · Retrato Kodachrome', 'Inspirado em Steve McCurry: vermelhos densos, verdes e cianos ricos, olhar em destaque.',
     {'Contrast2012': 14, 'Highlights2012': -20, 'Shadows2012': 6, 'Blacks2012': -8, 'Vibrance': 12, 'Saturation': 8,
      'IncrementalTemperature': 4, 'SaturationAdjustmentRed': 12, 'LuminanceAdjustmentRed': -6, 'HueAdjustmentBlue': -10,
      'SaturationAdjustmentAqua': 10, 'Texture': 10, 'Clarity2012': 6, 'GrainAmount': 8, 'GrainSize': 16}),
    ('McCurry', 'SM · Rua e poeira', 'Cor quente de viagem, poeira dourada no ar, contraste firme.',
     {'Contrast2012': 18, 'Highlights2012': -18, 'Shadows2012': 4, 'Blacks2012': -10, 'Vibrance': 10, 'Saturation': 6,
      'IncrementalTemperature': 10, 'SaturationAdjustmentOrange': 8, 'Dehaze': -4, 'Texture': 8, 'GrainAmount': 10, 'GrainSize': 18}),
]

def main():
    out = os.path.join(HERE, 'estilos'); os.makedirs(out, exist_ok=True)
    for f in os.listdir(out): os.remove(os.path.join(out, f))
    files = []
    def save(name, group, desc, s):
        safe = re.sub(r'[^A-Za-z0-9]+', '_', name.encode('ascii', 'ignore').decode()).strip('_')
        fn = os.path.join(out, f'{group.replace(" ", "_").replace("·", "")}__{safe}.xmp')
        io.open(fn, 'w', encoding='utf-8', newline='\n').write(xmp(name, group, desc, s)); files.append(fn)
    for name, desc, s in PORTRAITS: save(name, 'Reno Portraits', desc, s)
    styles = read_xcam_styles()
    for fam, name, note, s in styles + EXTRA_STYLES: save(name, f'Reno Styles · {fam}', note, s)
    z = os.path.join(HERE, 'Reno16Pro_Portraits_e_Styles.zip')
    with zipfile.ZipFile(z, 'w', zipfile.ZIP_DEFLATED) as zf:
        for f in files: zf.write(f, os.path.basename(f))
        if os.path.exists(os.path.join(HERE, 'GUIA-RETRATOS.md')): zf.write(os.path.join(HERE, 'GUIA-RETRATOS.md'), 'GUIA-RETRATOS.md')
    print(len(PORTRAITS), 'retratos;', len(styles), 'estilos do X Cam;', len(EXTRA_STYLES), 'extras;', z)

if __name__ == '__main__':
    main()
