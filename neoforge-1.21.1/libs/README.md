# libs/

Dependencias que **no están en git** (ver `.gitignore`). Todas son `compileOnly`: hacen falta para
compilar, no se empaquetan.

| Jar | De dónde sale |
| --- | --- |
| `SereneSeasons-neoforge-1.21.1-10.1.0.9.jar` | Modrinth, con `./gradlew setupLibs` (verifica SHA-1). |
| `Camerapture-1.10.12+mc1.21.1-neoforge.jar` | Modrinth, con `./gradlew setupLibs` (verifica SHA-1). |
| `epic-fight-21.17.3.1-mc1.21.1-neoforge.jar` | Modrinth, con `./gradlew setupLibs` (verifica SHA-1). |
| `irons_spellbooks-1.21.1-3.16.3.jar` | Modrinth, con `./gradlew setupLibs` (verifica SHA-1). |
| `sable-neoforge-1.21.1-2.0.5.jar` | Modrinth (Sable, lo trae Create Aeronautics). Copiar de la carpeta `mods` del perfil. |
| `sable-companion-common-1.21.1-1.6.0.jar` | Va dentro del jar de Sable: `unzip -j sable-neoforge-*.jar 'META-INF/jarjar/sable-companion-common-*.jar'`. |
| `StreamsReflowing-1.21.1-neoforge-2.13.1.jar` | Modrinth. Copiar de la carpeta `mods` del perfil. El parche apunta a nombres internos de esta versión exacta. |
| `voicechat-neoforge-1.21.1-2.6.23.jar` | Modrinth, con `./gradlew setupLibs` (verifica SHA-1). Su API va dentro del jar. |
| `DynmapCoreAPI-3.7.jar` | Se compila del módulo `DynmapCoreAPI` del repo de Dynmap (ver abajo). |

```sh
./gradlew setupLibs
```

## Por qué la API de Dynmap va aparte

warMod no compila contra el jar entero de Dynmap, solo contra su **API**, que es agnóstica del
loader: `org.dynmap.DynmapCommonAPI`, `DynmapCommonAPIListener` y `org.dynmap.markers.*`. Eso
desacopla la compilación del port a NeoForge de `../dynmap-neoforge`, que es lo que hace falta en
ejecución pero no para compilar.

Para regenerarlo, desde un clon de `webbukkit/dynmap` en el tag `v3.7-beta-8`:

```sh
javac --release 21 -d /tmp/dmapi $(find DynmapCoreAPI/src/main/java -name '*.java')
jar cf DynmapCoreAPI-3.7.jar -C /tmp/dmapi .
```

## Lo que ya no está

El jar de Serene Seasons **parcheado** ya no vive aquí: lo produce el subproyecto
`sereneseasons-patch` en `sereneseasons-patch/build/patched/`, y warMod compila directamente contra
esa ruta.
