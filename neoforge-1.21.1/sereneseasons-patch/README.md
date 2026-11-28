# Parche de Serene Seasons (fork de warMod)

Las doce clases que el fork cambia, portadas a **NeoForge 1.21.1**. Se compilan contra el jar público
`../libs/SereneSeasons-neoforge-1.21.1-10.1.0.9.jar` y se reinyectan encima para producir
`...10.1.0.9+warmod.jar`.

> **Serene Seasons es All Rights Reserved.** Este directorio guarda el *parche*, que es obra propia.
> El jar resultante es para este servidor: no está en git, no se publica y no se reparte a los
> jugadores.

## Qué cambia respecto al Serene Seasons público

- **Colores absolutos por subestación** (`api/season/Season`): paleta del fork para hierba, hojas,
  abedul y agua, con sus ratios de mezcla. `useAbsoluteColors()` devuelve `true`, así que el color no
  depende del bioma base.
- **Color del agua** (`util/SeasonColorUtil`, `season/SeasonColorHandlers`,
  `api/season/ISeasonColorProvider`) y la opción `change_water_color`.
- **Color por bioma más cercano** (`util/NearestBiomeColorFinder`, `init/ModTags`, opción
  `nearest_biome_color`): en playas, ríos y océanos el color se toma del bioma de tierra más cercano
  en vez del propio, para que la costa no corte. El tag de biomas afectados va en
  `data/sereneseasons/tags/worldgen/biome/nearest_color_biomes.json`.
- **Precipitación, nieve y hielo** (`season/SeasonHooks`): opciones `nearest_biome_precipitation`,
  `snow_accumulation`, `ice_formation`.
- **Contador de ciclos y enganche al día del mundo** (`season/SeasonSavedData`,
  `season/SeasonHandler`, `season/SeasonHandlerClient`, `network/SyncSeasonCyclePacket`): campos
  `completedCycles` y `dayTimeSynced`. En el primer tick la estación se sincroniza con el `dayTime`
  del mundo (`seasonCycleTicks = dayTime % cycleDuration`) en vez de arrancar en un punto aleatorio,
  y a partir de ahí se cuentan los ciclos completos. De ahí sale el año del calendario de warMod.

## Cómo se reconstruyó para 1.21.1

No se portó a mano. Serene Seasons publica su código y tiene **rama `1.21.1` y rama `26.1.2`**, así
que se pudieron separar las dos cosas que se mezclan en el fork:

- lo que **añade el fork**, comparándolo con su propia base (la rama `26.1.2`);
- lo que **cambió Minecraft**, comparando las dos ramas de upstream entre sí.

Lo segundo resultó ser poco: unas 500 líneas en nueve ficheros, y tres idénticos entre ambas
versiones. Casi todo el fork vale tal cual.

Dos cosas que salieron de ahí:

- **`ModClient` ya no está en el parche.** Frente a su base, el fork no le cambiaba nada: era solo
  reformateo. Conservarlo obligaba a portar el registro de colores de bloque entero —`BlockTintSource`
  no existe en 1.21.1— para acabar con el mismo comportamiento. Se deja la clase original del jar.
- **`SeasonSavedData` sí hubo que reescribirlo.** En 1.21.1 los `SavedData` todavía se guardan a mano
  en NBT (`save` y el `load` estático) y el identificador es un `String`; el `SavedDataType` con
  Codec es de 26.1.

## Recompilar

```sh
./gradlew :sereneseasons-patch:patchJar    # desde la raíz de warMod
```

`Biome.getTemperature(BlockPos)` es privado y los `BiomeColors.*_COLOR_RESOLVER` son `static final`.
En ejecución los abre el access transformer del propio Serene Seasons; para compilar hacen falta
igual, y de eso se encarga `accesstransformer.cfg` a través de ModDevGradle. Ya no hacen falta las
stubs de `BiomeColors` ni una copia de Minecraft parcheada a mano, que es como se hacía antes.

El jar público lo descarga `./gradlew setupLibs` de warMod; este subproyecto lo lee de `../libs/`
para no duplicarlo.
