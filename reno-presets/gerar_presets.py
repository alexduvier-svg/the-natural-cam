"""Gera os presets do Lightroom (.xmp) para os arquivos do OPPO Reno16 Pro e o pacote .zip.

Calibração (01/12/2026), mesma cena (Colgate): o JPEG do X8 Ultra sai ~0,9 EV mais escuro que o
Alta resolução 50 MP do Reno, com realces contidos (p95 188 contra 236), 60 % mais saturação
(0,170 contra 0,105) e um pouco mais quente. Os presets levam o Reno nessa direção, sem forçar.
Valores de partida: ajuste fino é feito no Lightroom.
"""
import io, os, uuid, zipfile

GROUP = 'Reno16 Pro'
COMMON_JPEG = {
    # Arquivos da câmera da OPPO (JPEG já processado): nada de nitidez forte; textura e grão leve
    # para tirar o aspecto "plástico" da limpeza de ruído da OPPO.
    'GrainAmount': 8, 'GrainSize': 12, 'GrainFrequency': 60,
    'LuminanceSmoothing': 0, 'ColorNoiseReduction': 0,
}
PRESETS = [
    ('Reno 1 - Alta resolução 50MP (tele 3,5x)', 'Alta resolução 50 MP na tele. Exportar com o lado maior em 6000 px (24 MP).', {
        'Exposure2012': -0.60, 'Contrast2012': 6, 'Highlights2012': -35, 'Shadows2012': 8, 'Whites2012': -15, 'Blacks2012': -6,
        'Texture': 12, 'Clarity2012': 4, 'Dehaze': 0, 'Vibrance': 20, 'Saturation': 8, 'IncrementalTemperature': 3, 'IncrementalTint': 0,
        'Sharpness': 15, 'SharpenRadius': 0.6, 'SharpenDetail': 15, 'SharpenEdgeMasking': 60, **COMMON_JPEG}),
    ('Reno 2 - Retrato', 'Modo Retrato (tele). Nitidez mínima para não reforçar o recorte do desfoque.', {
        'Exposure2012': -0.30, 'Contrast2012': 4, 'Highlights2012': -25, 'Shadows2012': 5, 'Whites2012': -10, 'Blacks2012': -4,
        'Texture': 8, 'Clarity2012': 0, 'Dehaze': 0, 'Vibrance': 10, 'Saturation': 3, 'IncrementalTemperature': 2, 'IncrementalTint': 0,
        'Sharpness': 8, 'SharpenRadius': 0.6, 'SharpenDetail': 10, 'SharpenEdgeMasking': 70, **COMMON_JPEG, 'GrainAmount': 6}),
    ('Reno 3 - 7x e 10x (tele recortada)', '7x/10x da câmera normal com a tele. Mais textura e grão contra o liso da limpeza de ruído.', {
        'Exposure2012': -0.30, 'Contrast2012': 5, 'Highlights2012': -25, 'Shadows2012': 6, 'Whites2012': -10, 'Blacks2012': -5,
        'Texture': 18, 'Clarity2012': 3, 'Dehaze': 0, 'Vibrance': 12, 'Saturation': 4, 'IncrementalTemperature': 2, 'IncrementalTint': 0,
        'Sharpness': 12, 'SharpenRadius': 0.7, 'SharpenDetail': 15, 'SharpenEdgeMasking': 55, **COMMON_JPEG, 'GrainAmount': 12, 'GrainSize': 14}),
    ('Reno 4 - MAX.dng do Reno Native RAW', 'DNG do app (fusão Detalhe, sem limpeza). Limpeza e nitidez moderadas; equilíbrio de branco como foi fotografado.', {
        'Exposure2012': -0.30, 'Contrast2012': 12, 'Highlights2012': -35, 'Shadows2012': 12, 'Whites2012': -10, 'Blacks2012': -8,
        'Texture': 12, 'Clarity2012': 5, 'Dehaze': 0, 'Vibrance': 18, 'Saturation': 5,
        'Sharpness': 35, 'SharpenRadius': 1.0, 'SharpenDetail': 20, 'SharpenEdgeMasking': 35,
        'LuminanceSmoothing': 25, 'LuminanceNoiseReductionDetail': 50, 'LuminanceNoiseReductionContrast': 0,
        'ColorNoiseReduction': 30, 'ColorNoiseReductionDetail': 50, 'ColorNoiseReductionSmoothness': 50,
        'GrainAmount': 0}),
]

def fmt(k, v):
    if isinstance(v, float):
        s = f'{v:+.2f}' if k.startswith(('Exposure', 'SharpenRadius')) is False else (f'{v:+.2f}' if k.startswith('Exposure') else f'{v:+.1f}')
        return s
    if k in ('Sharpness', 'SharpenDetail', 'SharpenEdgeMasking', 'LuminanceSmoothing', 'ColorNoiseReduction', 'GrainAmount', 'GrainSize',
             'GrainFrequency', 'LuminanceNoiseReductionDetail', 'LuminanceNoiseReductionContrast', 'ColorNoiseReductionDetail', 'ColorNoiseReductionSmoothness'):
        return str(int(v))
    return f'{int(v):+d}'

def xmp(name, desc, settings):
    attrs = '\n'.join(f'   crs:{k}="{fmt(k, v)}"' for k, v in settings.items())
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
    <rdf:Alt>
     <rdf:li xml:lang="x-default">{name}</rdf:li>
    </rdf:Alt>
   </crs:Name>
   <crs:ShortName>
    <rdf:Alt>
     <rdf:li xml:lang="x-default"/>
    </rdf:Alt>
   </crs:ShortName>
   <crs:SortName>
    <rdf:Alt>
     <rdf:li xml:lang="x-default"/>
    </rdf:Alt>
   </crs:SortName>
   <crs:Group>
    <rdf:Alt>
     <rdf:li xml:lang="x-default">{GROUP}</rdf:li>
    </rdf:Alt>
   </crs:Group>
   <crs:Description>
    <rdf:Alt>
     <rdf:li xml:lang="x-default">{desc}</rdf:li>
    </rdf:Alt>
   </crs:Description>
  </rdf:Description>
 </rdf:RDF>
</x:xmpmeta>
'''

def main():
    here = os.path.dirname(os.path.abspath(__file__))
    out = os.path.join(here, 'presets'); os.makedirs(out, exist_ok=True)
    files = []
    for name, desc, settings in PRESETS:
        fn = os.path.join(out, name.replace('ç','c').replace('ã','a').replace(' - ', '_').replace(' ', '_').replace(',', '').replace('/', '-') + '.xmp')
        io.open(fn, 'w', encoding='utf-8', newline='\n').write(xmp(name, desc, settings)); files.append(fn)
    z = os.path.join(here, 'Reno16Pro_presets_Lightroom.zip')
    with zipfile.ZipFile(z, 'w', zipfile.ZIP_DEFLATED) as zf:
        for f in files: zf.write(f, os.path.basename(f))
    print('\n'.join(files)); print(z)

if __name__ == '__main__':
    main()
