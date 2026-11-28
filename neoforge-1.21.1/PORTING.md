# Backport a NeoForge 1.21.1

warMod y bounty estaban en **Fabric, Minecraft 26.1.2, Java 25**. Esto los baja a **NeoForge,
Minecraft 1.21.1, Java 21**. La versión anterior queda intacta en la rama `fabric-26.1`.

Son dos trabajos distintos que se hacen a la vez, y conviene no mezclarlos al leer el diff:

1. **Cambio de loader**, Fabric API → NeoForge. Afecta a pocos ficheros pero los cambia enteros.
2. **Retroceso de API de Minecraft**, 26.1.2 → 1.21.1. Afecta a casi todo, poquito en cada sitio.

Lo que **no** hubo que hacer: traducir nombres. NeoForge trabaja con los nombres oficiales de Mojang
igual que 26.1, así que toda la tabla Yarn→Mojang del port anterior sobra aquí.

## Hecho

- **Buildscript**: ModDevGradle 2.0.146 (`net.neoforged.moddev`) en vez de Loom, NeoForge 21.1.250,
  `options.release = 21`, `gradle/gradle-daemon-jvm.properties` a 21.
- **Metadatos**: `fabric.mod.json` → `META-INF/neoforge.mods.toml` en los dos mods.
- **De 336 errores de compilación a 0** en warMod, y de 90 a 0 en bounty.
- **`./gradlew build` en verde** en los cuatro proyectos.
- **Probado en un servidor real** (ver más abajo). No solo compila: arranca.

## Los cuatro entregables

El encargo eran tres mods, pero Dynmap obligó a un cuarto.

| | Qué es |
| --- | --- |
| **warMod** | 17.242 líneas, 99 ficheros, 10 mixins. |
| **bounty** | 4.726 líneas, 28 ficheros, sin mixins. |
| **sereneseasons-patch** | Doce clases de Serene Seasons recompiladas y reinyectadas. |
| **dynmap-neoforge** | Port de la capa de plataforma de Dynmap a NeoForge. No estaba previsto. |

### Por qué hay que portar Dynmap

**Dynmap no publica build de NeoForge para ninguna versión de Minecraft.** Su jar
`forge-1.21` es Forge de verdad (`META-INF/mods.toml`, `net.minecraftforge.*`) y en NeoForge no
carga. Como las naciones de warMod *son* marcadores de área de Dynmap, sin Dynmap no hay mod.

La salida fue portar solo su capa de plataforma —11 ficheros, ~2.900 líneas— y reutilizar el core, la
API, Jetty y los recursos web del jar oficial sin recompilarlos. Ver
[`../dynmap-neoforge/README.md`](../dynmap-neoforge/README.md).

## El cambio de loader

La superficie de Fabric API era pequeña (31 imports en warMod, 11 en bounty) y todo tenía
equivalente directo.

| Fabric | NeoForge 21.1 |
| --- | --- |
| `ModInitializer.onInitialize` | `@Mod` + constructor que recibe el `IEventBus` del mod |
| `ClientModInitializer` | Otra clase `@Mod(value = MOD_ID, dist = Dist.CLIENT)` |
| `ServerTickEvents.END_SERVER_TICK` | `ServerTickEvent.Post` |
| `ServerTickEvents.END_LEVEL_TICK` | `LevelTickEvent.Post` |
| `UseBlockCallback` | `PlayerInteractEvent.RightClickBlock` |
| `UseItemCallback` | `PlayerInteractEvent.RightClickItem` |
| `AttackEntityCallback` | `AttackEntityEvent` |
| `PlayerBlockBreakEvents.BEFORE` | `BlockEvent.BreakEvent` |
| `ServerPlayerEvents.ALLOW_DEATH` | `LivingDeathEvent` (cancelable) |
| `ServerPlayerEvents.AFTER_RESPAWN` | `PlayerEvent.PlayerRespawnEvent` |
| `ServerLivingEntityEvents.AFTER_DAMAGE` | `LivingDamageEvent.Post` |
| `ServerPlayConnectionEvents.JOIN` / `DISCONNECT` | `PlayerEvent.PlayerLoggedInEvent` / `PlayerLoggedOutEvent` |
| `CommandRegistrationCallback` | `RegisterCommandsEvent` |
| `ServerLifecycleEvents.SERVER_STARTED` / `STOPPING` | `ServerStartedEvent` / `ServerStoppingEvent` |
| `PayloadTypeRegistry` + `registerGlobalReceiver` | `RegisterPayloadHandlersEvent` → `PayloadRegistrar` |
| `ServerPlayNetworking.send` | `PacketDistributor.sendToPlayer` |
| `ClientPlayNetworking.send` | `PacketDistributor.sendToServer` |
| `…Networking.canSend` | `NetworkRegistry.hasChannel` |
| `FabricLoader.isModLoaded` | `ModList.get().isLoaded` |
| `FabricLoader.getConfigDir` / `getGameDir` | `FMLPaths.CONFIGDIR` / `FMLPaths.GAMEDIR` |
| `ItemComponentTooltipProviderRegistry` | `ItemTooltipEvent` |
| `Registry.register` a mano | `DeferredRegister` sobre el bus del mod |
| `@Environment(EnvType.CLIENT)` | la sección `client` de `warmod.mixins.json` ya lo decide |
| accesswidener | `META-INF/accesstransformer.cfg` |

Dos consecuencias que van más allá de cambiar un import:

- **Los registros se congelan.** No vale `Registry.register` al arrancar: el componente
  `book_signature` y el serializador `book_signature_cloning` pasan por `DeferredRegister`, y las
  constantes dejan de ser el objeto para ser un `Supplier` (de ahí los `.get()` en los usos).
- **El manejador de un paquete se declara en el arranque común**, así que tiene que poder cargarse
  también en un servidor dedicado. Por eso el estado del modo espectador vive en
  `SpectateClientState`, una clase sin nada de cliente dentro, y no en `WarModClient`.

## El retroceso de API de Minecraft

### Nombres que Mojang movió entre 1.21.1 y 26.1

| 26.1.2 | 1.21.1 |
| --- | --- |
| `Identifier` | `ResourceLocation` |
| `ResourceKey.identifier()` | `ResourceKey.location()` |
| `ContainerInput` | `ClickType` |
| `ServerExplosion` | `Explosion` |
| `TeleportTransition` | `DimensionTransition` |
| `Relative` | `RelativeMovement` |
| `NameAndId` | `GameProfile` (authlib), con `getId()` / `getName()` |
| `Villager` en `entity.npc.villager` | en `entity.npc` |
| `Registry.getValue(id)` | `Registry.get(id)` |
| `Level.getOverworldClockTime()` | `Level.getDayTime()` |
| `Entity.entityTags()` | `Entity.getTags()` |
| `Level.getMinY()` | `Level.getMinBuildHeight()` |
| `ChunkPos.pack()` | `ChunkPos.asLong()` |
| `MinecraftServer.services().nameToIdCache()` | `MinecraftServer.getProfileCache()` |
| `PlayerList.getPlayer(String)` | `PlayerList.getPlayerByName(String)` |
| `source.permissions()` con `LEVEL.check()` | `source.hasPermission(int)` |
| `player.permissions()` | `player.hasPermissions(int)` |
| `Commands.hasPermission(n)` | `source -> source.hasPermission(n)` |
| `ChunkPos.x()` / `.z()` | vuelven a ser campos: `.x` / `.z` |

### APIs que cambiaron de forma, no solo de nombre

| Qué | Cómo queda en 1.21.1 |
| --- | --- |
| **NBT** | `getString`/`getBoolean` devuelven el valor, no un `Optional`. `getBooleanOr(k, true)` hay que rehacerlo mirando si la clave existe, o el valor por defecto se pierde. |
| **Recetas** | `RecipeSerializer` vuelve a ser interfaz: el record `RecipeSerializer(MapCodec, StreamCodec)` de 26.1 es `SimpleCraftingRecipeSerializer`. `CustomRecipe` exige `CraftingBookCategory` en el constructor, `assemble` recupera el parámetro `HolderLookup.Provider` y hay que implementar `canCraftInDimensions`. |
| **Perfiles** | El authlib de 1.21.1 no tiene `GameProfile(id, nombre, PropertyMap)` ni `PropertyMap(Multimap)`: se construye el perfil y se le añaden las propiedades después. `ResolvableProfile.createResolved(p)` es `new ResolvableProfile(p)`. |
| **Reaparición** | No existe `ServerPlayer.RespawnConfig`: es `setRespawnPosition(dimensión, pos, ángulo, forzado, mensaje)`, y borrarlo es pasar la posición a `null`. |
| **Teletransporte** | `teleportTo(...)` pierde el `boolean` final, y `player.teleport(t)` es `player.changeDimension(t)`. |
| **Partículas** | `sendParticles` pierde el segundo `boolean`. |
| **`ServerBossEvent`** | sin `UUID` delante. |
| **`ServerPlayer.level()`** | devuelve `Level`; el `ServerLevel` se pide con `serverLevel()`. |
| **`spawnAtLocation`** | sin el `Level` delante. |
| **`Connection.send`** | el oyente es `PacketSendListener`, no el `ChannelFutureListener` de Netty. |
| **`LevelRenderer.visibleSections`** | vuelve a ser privado: hace falta un access transformer. |
| **Colores de bloque** | `BlockTintSource` no existe; es la lambda `BlockColor` de siempre. |
| **`ItemCooldowns`** | `addCooldown(Item, int)`, no `(ItemStack, int)`. |

### Trampas del pase global de renombres

Como en el port anterior, renombrar a ciegas hace daño. Dos que costaron tiempo:

1. **`.name()` no siempre es de un `GameProfile`.** También lo tienen los `enum` y los `record` del
   propio mod (`card.name()`, `flag.name()`). Renombrar `.name()` → `.getName()` en bloque rompe
   código que estaba bien. Hay que anclar al receptor: `getGameProfile().name()`.
2. **`.getValue()` es `Map.Entry.getValue()` casi siempre.** Solo el de los registros pasa a
   `.get()`. Se ancló a `.getValue(ResourceLocation.` para no tocar los bucles sobre mapas.

## Los mixins: lo que compilar no comprueba

Un mixin apunta a su método **por una cadena de texto**. El compilador no la mira, así que un mixin
puede compilar perfectamente y reventar el servidor al arrancar. Aquí pasó:

```
Critical injection failure: @Inject annotation on warmod$warBannerTakesNoDamage
could not find any targets matching 'hurtServer' in net/minecraft/world/entity/item/ItemEntity
```

Los once objetivos se auditaron uno a uno contra las fuentes de 1.21.1. Nueve estaban bien. Los
cambios:

| Mixin | Qué pasó |
| --- | --- |
| `ItemEntityMixin` | `hurtServer(ServerLevel, DamageSource, float)` → `hurt(DamageSource, float)`. |
| `EntityExplosionMixin` | **Nuevo.** En 1.21.1 `ignoreExplosion` lo declara `Entity`, no `ItemEntity`, y un mixin no puede inyectar en un método que su objetivo solo hereda. Se separó, con la comprobación de tipo dentro. |
| `UseCooldownComponentMixin` | **Eliminado.** El componente `UseCooldown` no existe en 1.21.1. Su trabajo —alargar el enfriamiento de la perla en combate— lo hace ahora `EnderpearlItemMixin` sobre `EnderpearlItem.use`, que es quien aplica el enfriamiento en esta versión. |
| `ExplosionImplMixin` | **Eliminado.** No se sustituye por otro mixin: NeoForge da `ExplosionEvent.Detonate` con la lista de bloques afectados ya montada y mutable, que es exactamente el mismo punto de corte. Un mixin menos. |
| `WarModMixinPlugin` | `FabricLoader` → `LoadingModList` (y no `ModList`: cuando se aplican los mixins la carga aún no ha terminado y `ModList` todavía no existe). |

## Serene Seasons: el parche, reconstruido

warMod necesita cuatro métodos que el Serene Seasons público no tiene
(`getWaterColor`, `getWaterBlendRatio`, `useAbsoluteColors`, `getColorBlendRatio`) y dos campos de
`SeasonSavedData` (`completedCycles`, `dayTimeSynced`). Sin el parche no compila.

El parche no se portó a mano. Serene Seasons publica su código y tiene **rama `1.21.1` y rama
`26.1.2`**, así que se pudo aislar qué añade el fork (comparándolo con su propia base) y qué cambió
Minecraft (comparando las dos ramas entre sí). Resultado: entre 1.21.1 y 26.1.2 el mod apenas se
movió —unas 500 líneas en nueve ficheros, y tres idénticos—, así que casi todo el fork vale tal cual.

Dos hallazgos que ahorraron trabajo y riesgo:

- **`ModClient` salió del parche.** Comparado con su base, el fork no le cambiaba nada: era solo
  reformateo. Mantenerlo obligaba a portar el registro de colores de bloque entero (`BlockTintSource`
  no existe en 1.21.1) para no cambiar nada. Se dejó la clase original del jar.
- **`SeasonSavedData` sí hubo que reescribirlo**: 1.21.1 aún guarda con `save`/`load` en NBT, sin el
  `SavedDataType` con Codec de 26.1.

El parche ahora es un **subproyecto de Gradle** con su propio access transformer, en vez del apaño
anterior de stubs de `BiomeColors` y una copia de Minecraft con `Biome.getTemperature` abierto a mano:

```sh
./gradlew :sereneseasons-patch:patchJar
```

## Verificación

### En ejecución

Servidor **NeoForge 21.1.250 / Minecraft 1.21.1** con los cuatro jars más GlitchCore:

- Arranca: `Done (2.941s)!`
- `warMod initialized (Serene Seasons: true, Dynmap: true)` — las dos dependencias detectadas.
- `Dynmap API enabled` — el puente de warMod habla con el Dynmap portado.
- `Calendario activo. Fecha actual: 01/03/1` — el calendario lee el contador de ciclos del parche.
- Dynmap levanta su web en el 8123, carga 27 shaders, 83 perspectivas y los mapas de los tres mundos.
- `/nation`, `/war`, `/fecha`, `/bounty` y `/dynmap` registrados con sus subcomandos; `/fecha`
  responde `01/03/1`.
- Apagado limpio, **cero excepciones** en toda la ejecución.

### Estática

`tools/linkcheck.py` comprueba que cada referencia a `net.minecraft` de un jar existe de verdad en el
Minecraft de destino, resolviendo por herencia y comparando descriptores JVM completos. Cubre
caminos que el arranque no ejecuta:

| Jar | Referencias a `net.minecraft` | Rotas |
| --- | --- | --- |
| warmod | 830 | **0** |
| bounty | 401 | **0** |
| Dynmap (NeoForge) | 197 | **0** |
| Serene Seasons parcheado | 337 | **0** |

## Pendiente

Lo que el arranque en seco no puede probar, porque hace falta gente jugando:

- El ciclo completo de una guerra: declarar, batalla programada, captura de estandarte, victoria.
- Las órdenes de captura de bounty de principio a fin, incluido el destierro al End.
- Los menús de cofre (`/nation menu`), que solo se abren con un jugador de verdad delante.
- El degradado de color de las estaciones y el widget de temporada en Dynmap, que necesitan cliente.
- El modo espectador de las batallas, que es lo único que usa la red cliente-servidor.
