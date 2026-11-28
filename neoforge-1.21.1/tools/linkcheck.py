import zipfile, struct, collections, sys

def parse(data):
    if data[:4] != b'\xca\xfe\xba\xbe': return None
    off = 8                                    # magic(4) + minor(2) + major(2)
    n = struct.unpack_from('>H', data, off)[0]; off += 2
    cp = {}; i = 1
    while i < n:
        tag = data[off]; off += 1
        if tag == 1:
            ln = struct.unpack_from('>H', data, off)[0]; off += 2
            cp[i] = ('utf8', data[off:off+ln].decode('utf-8', 'replace')); off += ln
        elif tag in (7, 8, 16, 19, 20):
            cp[i] = (tag, struct.unpack_from('>H', data, off)[0]); off += 2
        elif tag == 15:
            cp[i] = (tag, None); off += 3
        elif tag in (3, 4, 12, 17, 18):
            cp[i] = (tag, struct.unpack_from('>HH', data, off)); off += 4
        elif tag in (9, 10, 11):
            cp[i] = (tag, struct.unpack_from('>HH', data, off)); off += 4
        elif tag in (5, 6):
            cp[i] = (tag, None); off += 8; i += 1
        else:
            return None
        i += 1
    def utf(x): return cp[x][1]
    def cls(x): return utf(cp[x][1])
    off += 2
    this = cls(struct.unpack_from('>H', data, off)[0]); off += 2
    si = struct.unpack_from('>H', data, off)[0]; off += 2
    sup = cls(si) if si else None
    ni = struct.unpack_from('>H', data, off)[0]; off += 2
    ifaces = [cls(struct.unpack_from('>H', data, off + 2*k)[0]) for k in range(ni)]
    off += 2*ni
    mem = {}
    for kind in ('f', 'm'):
        cnt = struct.unpack_from('>H', data, off)[0]; off += 2
        s = set()
        for _ in range(cnt):
            _, nidx, didx, acnt = struct.unpack_from('>HHHH', data, off); off += 8
            s.add((utf(nidx), utf(didx)))
            for _a in range(acnt):
                _ai, alen = struct.unpack_from('>HI', data, off); off += 6 + alen
        mem[kind] = s
    refs = []
    for v in cp.values():
        if v[0] in (9, 10, 11):
            ci, nti = v[1]
            try:
                nidx, didx = cp[nti][1]
                refs.append(('f' if v[0] == 9 else 'm', cls(ci), utf(nidx), utf(didx)))
            except Exception:
                pass
    return this, sup, ifaces, mem['f'], mem['m'], refs

mc_jar, target_jar, prefix = sys.argv[1], sys.argv[2], sys.argv[3]
mc = {}
with zipfile.ZipFile(mc_jar) as z:
    for n in z.namelist():
        if n.endswith('.class'):
            r = parse(z.read(n))
            if r: mc[r[0]] = r
print(f"Minecraft indexado: {len(mc)} clases")

unknown_owners = collections.Counter()


def has(owner, kind, name, desc, seen=None):
    seen = seen if seen is not None else set()
    if owner in seen: return False
    seen.add(owner)
    c = mc.get(owner)
    if c is None:
        # La clase dueña no está en este Minecraft. Puede ser de otro mod —fuera de alcance— o que
        # el jar venga en nombres intermediarios (class_1234), que es lo que publican los mods de
        # Fabric: entonces NADA resuelve y dar todo por bueno da un "0 rotas" que no significa nada.
        unknown_owners[owner] += 1
        return True
    if (name, desc) in (c[3] if kind == 'f' else c[4]): return True
    for p in ([c[1]] if c[1] else []) + list(c[2]):
        if has(p, kind, name, desc, seen): return True
    return False

missing = collections.Counter(); total = 0; scanned = 0
with zipfile.ZipFile(target_jar) as z:
    for n in z.namelist():
        if not n.endswith('.class') or not n.startswith(prefix): continue
        r = parse(z.read(n))
        if not r: continue
        scanned += 1
        for kind, owner, name, desc in r[5]:
            if not owner.startswith('net/minecraft/'): continue
            total += 1
            if not has(owner, kind, name, desc):
                missing[f"{owner}.{name}{desc}"] += 1
print(f"clases analizadas: {scanned} | referencias a net.minecraft: {total}")

intermediary = sum(v for k, v in unknown_owners.items() if "class_" in k)
if intermediary:
    print()
    print(f"AVISO: {intermediary} referencias apuntan a nombres intermediarios (class_1234), que no")
    print("existen en un Minecraft sin ofuscar. Este jar está remapeado a intermediary, así que la")
    print("comprobación no dice nada: hay que partir del código fuente, no del jar publicado.")
elif unknown_owners:
    print(f"({len(unknown_owners)} clases dueñas no son de este Minecraft; se dan por fuera de alcance)")

print(f"referencias QUE NO EXISTEN: {len(missing)}")
for k, v in missing.most_common(25):
    print("   ", k)
