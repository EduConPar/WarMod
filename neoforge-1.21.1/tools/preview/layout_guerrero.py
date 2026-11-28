"""Recoloca el árbol del guerrero sobre ramas curvas.

Cada rama es una curva suave: sale del tronco abriéndose y vuelve a cerrarse al llegar a su habilidad
grande, y después se abre otra vez hacia abajo. Los nodos se reparten a lo largo de la curva a distancias
iguales, así que se sigue de un vistazo aunque no sea una línea recta.

La resistencia va por el centro porque es la rama que enlaza con las otras dos.
"""
import json, math, os

P = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..",
                 "src/main/resources/data/warmod/warmod_skill_trees/guerrero.json")
d = json.load(open(P))
by = {n["id"]: n for n in d["nodes"]}
PAIR = 0.95

def bezier(p0, p1, p2, t):
    u = 1 - t
    return (u * u * p0[0] + 2 * u * t * p1[0] + t * t * p2[0],
            u * u * p0[1] + 2 * u * t * p1[1] + t * t * p2[1])

def along(p0, p1, p2, count):
    """Devuelve `count` puntos repartidos a distancias iguales por la curva, con su dirección."""
    fine = [bezier(p0, p1, p2, i / 400) for i in range(401)]
    acc, total = [0.0], 0.0
    for a, b in zip(fine, fine[1:]):
        total += math.dist(a, b)
        acc.append(total)
    out, step, j = [], total / count, 0
    for i in range(1, count + 1):
        target = step * i
        while j < len(acc) - 2 and acc[j + 1] < target:
            j += 1
        point = fine[j]
        nxt = fine[min(j + 1, len(fine) - 1)]
        angle = math.atan2(nxt[1] - point[1], nxt[0] - point[0])
        out.append((point, angle))
    return out

# Cada rama: los nodos en orden, y la curva por la que van.
branches = [
  # (nodos, p0, p1, p2)
  (["des_1","des_2","swordmaster","des_3","des_4","emergency_escape","des_5","des_6","des_7","phantom_ascent"],
   (-2.6, 5.7), (-6.9, 8.2), (-3.6, 12.0)),
  (["res_1","res_2","endurance","res_3","res_4","hypervitality",("res_5a","res_5b"),"res_6","res_7","res_8","death_harvest"],
   (0.0, 5.2), (0.0, 8.6), (0.0, 12.0)),
  (["fue_1","fue_2","fue_3","berserker","fue_4","fue_5","forbidden_strength","fue_6","fue_7","fue_8","demolition_leap"],
   (2.6, 5.7), (6.9, 8.2), (3.6, 12.0)),
  # Tramos finales: se abren otra vez hacia abajo.
  (["des_8","des_9","des_10","des_11","des_12","revelation"],
   (-3.6, 12.0), (-5.8, 15.2), (-4.2, 18.0)),
  ([("res_9b","res_9a"),"res_10","res_11","res_12","res_13"],
   (0.0, 12.0), (0.0, 15.2), (0.0, 18.0)),
  (["fue_9","fue_10","fue_11","fue_12","fue_13","meteor_slam"],
   (3.6, 12.0), (5.8, 15.2), (4.2, 18.0)),
]

def put(nid, x, y):
    by[nid]["x"], by[nid]["y"] = round(x, 2), round(y, 2)

for nodes, p0, p1, p2 in branches:
    for item, ((x, y), angle) in zip(nodes, along(p0, p1, p2, len(nodes))):
        if isinstance(item, tuple):
            # Par de elección: uno a cada lado de la curva. (px, py) apunta a la izquierda de la marcha,
            # así que el primero del par es el de la izquierda y el segundo el de la derecha.
            px, py = -math.sin(angle), math.cos(angle)
            for nid, sign in zip(item, (1, -1)):
                put(nid, x + px * PAIR * sign, y + py * PAIR * sign)
        else:
            put(item, x, y)

for nid, (x, y) in {"maestria_armas": (0, 0), "rodar": (-1.0, 1.05), "paso": (1.0, 1.05),
                    "tronco_vida": (0, 2.2), "guard": (0, 3.4),
                    "parrying": (-0.95, 4.3), "impact_guard": (0.95, 4.3)}.items():
    put(nid, x, y)

json.dump(d, open(P, "w"), ensure_ascii=False, indent=2)
xs = [n["x"] for n in d["nodes"]]; ys = [n["y"] for n in d["nodes"]]
print(f"ancho {max(xs)-min(xs):.1f} · alto {max(ys)-min(ys):.1f} unidades "
      f"({(max(xs)-min(xs))*30:.0f}×{(max(ys)-min(ys))*30:.0f} px)")
