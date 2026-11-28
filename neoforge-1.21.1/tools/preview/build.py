"""Genera la pagina de vista previa de los arboles de habilidades.

Lee los arboles de `data/warmod/warmod_skill_trees`, saca los iconos de los jars de `libs/` y del
cliente de Minecraft, y los pega en `template.html`. La pagina sale en `build/preview/` y es la que
se publica como artifact. Necesita Pillow.

Uso: python3 tools/preview/build.py
"""
import json, zipfile, base64, io, os, shutil, sys
from PIL import Image
HERE=os.path.dirname(os.path.abspath(__file__))
R=os.path.abspath(HERE+"/../..")+"/"
OUT=R+"build/preview/"
jars=[R+"build/moddev/artifacts/neoforge-21.1.250-client-extra-aka-minecraft-resources.jar",
      R+"libs/irons_spellbooks-1.21.1-3.16.3.jar",
      R+"libs/epic-fight-21.17.3.1-mc1.21.1-neoforge.jar"]
zips=[zipfile.ZipFile(j) for j in jars]
def read(path):
    for z in zips:
        try: return z.read(path)
        except KeyError: pass
    return None
def img(path):
    d=read(path); return Image.open(io.BytesIO(d)).convert("RGBA") if d else None
def texpath(ref):
    ns,p=ref.split(":",1) if ":" in ref else ("minecraft",ref)
    return f"assets/{ns}/textures/{p}.png"
def item_icon(ref):
    ns,p=ref.split(":",1)
    model=read(f"assets/{ns}/models/item/{p}.json")
    if model:
        m=json.loads(model); tex=m.get("textures",{})
        layers=[tex[k] for k in sorted(tex) if k.startswith("layer")]
        base=None
        for l in layers:
            im=img(texpath(l))
            if im is None: continue
            im=im.crop((0,0,im.width,im.width))
            base=im if base is None else Image.alpha_composite(base.resize(im.size), im)
        if base is not None: return base
        if m.get("parent")=="builtin/entity" and p=="shield":
            sh=img("assets/minecraft/textures/entity/shield_base_nopattern.png")
            if sh: return sh.crop((2,2,14,24)).resize((16,16), Image.NEAREST)
    for cand in (f"assets/{ns}/textures/item/{p}.png", f"assets/{ns}/textures/block/{p}.png"):
        im=img(cand)
        if im: return im.crop((0,0,im.width,im.width))
    bm=read(f"assets/{ns}/models/block/{p}.json")
    if bm:
        tex=json.loads(bm).get("textures",{})
        for key in ("front","side","all","top","texture"):
            if key in tex:
                im=img(texpath(tex[key]))
                if im: return im.crop((0,0,im.width,im.width))
    return None
# Por defecto, los árboles del mod; con un argumento, los de otra carpeta —por ejemplo el datapack que
# escribe el editor en el mundo: <mundo>/datapacks/warmod_arboles/data/warmod/warmod_skill_trees
SRC = sys.argv[1] if len(sys.argv) > 1 else R + "src/main/resources/data/warmod/warmod_skill_trees"
trees = {}
for name in sorted(os.listdir(SRC)):
    if name.endswith(".json"):
        trees[name[:-5]] = json.load(open(os.path.join(SRC, name), encoding="utf8"))
print("árboles:", ", ".join(trees))
wanted=set()
for t in trees.values():
    wanted.add(t["icon"])
    for n in t["nodes"]:
        wanted.add(n.get("icon","minecraft:book"))
        if n.get("texture"): wanted.add("tex:"+n["texture"])
icons={}; missing=[]
for w in sorted(wanted):
    im = img("assets/"+w[4:].replace(":","/",1)) if w.startswith("tex:") else item_icon(w)
    if im is None: missing.append(w); continue
    if im.size!=(16,16): im=im.resize((16,16), Image.NEAREST)
    buf=io.BytesIO(); im.save(buf,"PNG")
    icons[w]="data:image/png;base64,"+base64.b64encode(buf.getvalue()).decode()
if missing:
    print("Sin textura (saldrá un hueco gris):", missing)
os.makedirs(OUT, exist_ok=True)
data=json.dumps({"trees":trees,"icons":icons}, ensure_ascii=False)
page=open(HERE+"/template.html", encoding="utf8").read().replace("__DATA__", data)
open(OUT+"skilltree-preview.html","w",encoding="utf8").write(page)
for f in ("Monocraft.ttf","Monocraft-LICENSE.txt"):
    shutil.copy(R+"src/main/resources/assets/warmod/web/"+f, OUT+f)
print(f"{len(icons)} iconos, {sum(len(t['nodes']) for t in trees.values())} habilidades")
print("pagina:", OUT+"skilltree-preview.html", os.path.getsize(OUT+"skilltree-preview.html"), "bytes")
