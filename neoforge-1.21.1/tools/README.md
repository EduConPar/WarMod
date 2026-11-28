# tools/

## `linkcheck.py` — ¿existe de verdad todo lo que este jar llama?

Compilar contra Minecraft 1.21.1 garantiza que las llamadas existían **al compilar**. Esto comprueba
lo mismo sobre el jar ya empaquetado, que es lo que de verdad se instala, y cubre caminos de código
que arrancar el servidor no llega a ejecutar.

Lee todas las referencias a `net.minecraft` del bytecode y las busca en el Minecraft de destino,
resolviendo por herencia y comparando **descriptores JVM completos**, no solo el nombre: el mismo
nombre de método con otra firma es una referencia rota igual.

```sh
python3 tools/linkcheck.py <minecraft.jar> <mod.jar> <prefijo/de/paquete/>
```

El Minecraft de NeoForge sale del propio build:

```sh
python3 tools/linkcheck.py \
    build/moddev/artifacts/neoforge-21.1.250.jar \
    build/libs/warmod-0.2.0.jar \
    com/warmod/
```

Resultado esperado: `referencias QUE NO EXISTEN: 0`. Los cuatro jars del backport pasan (ver
[PORTING.md](../PORTING.md)).

## Lo que había antes

El port a 26.1 traía aquí la tabla de traducción Yarn → Mojang (`yarn2moj.json`, `scoped.json`) y los
scripts que la aplicaban (`bulkrename.py`, `fixnames.py`). El backport a NeoForge no los necesita:
NeoForge usa los nombres oficiales de Mojang en 1.21.1, igual que 26.1, así que no hay nada que
traducir. Siguen en la rama `fabric-26.1`.
