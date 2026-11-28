# warMod

Naciones gobernadas por jugadores sobre los marcadores de área de Dynmap —líderes, miembros,
facciones, colonias, guerras con batallas programadas y captura de estandarte— **más el calendario
anual** sincronizado con Serene Seasons que hasta ahora vivía en un mod aparte (SkipNight).

También lleva compañías de mercenarios con contratos y correo, clases con árboles de habilidades,
parties, una marca de combate y la gracia de las naciones nuevas (ver más abajo).

NeoForge · Minecraft 1.21.1 · Java 21

---

## Estado

**Backport a NeoForge 1.21.1 terminado, compilando y probado en un servidor real.** `./gradlew build`
produce `warmod-<versión>.jar` (ver `mod_version` en `gradle.properties`); un servidor NeoForge 21.1.250 con los cuatro jars arranca, registra
`/nation`, `/war`, `/fecha` y `/bounty`, conecta con la API de Dynmap y se apaga limpio, sin una sola
excepción. Ver [PORTING.md](PORTING.md).

La versión anterior —Fabric, Minecraft 26.1.2, Java 25— queda archivada en la rama **`fabric-26.1`**
de este mismo repositorio.

## Dynmap

Dynmap **no publica build de NeoForge. Para ninguna versión de Minecraft, nunca.** No es que falte la
de 1.21.1: la API de Modrinth devuelve cero resultados con el loader `neoforge`, y el repositorio
oficial tiene módulos `forge-*`, `fabric-*` y `spigot`, pero ninguno `neoforge`.

Conviene decirlo claro porque induce a error: sí existe `Dynmap-3.7-beta-8-forge-1.21.jar`, y declara
1.21 / 1.21.1 / 1.21.2. Pero es **Forge de verdad**, no NeoForge: trae `META-INF/mods.toml` con
`modLoader="javafml"` y `loaderVersion="[51,)"`, y sus clases referencian `net.minecraftforge.*`. En
NeoForge no carga, porque allí el manifiesto es `neoforge.mods.toml` y la API es `net.neoforged.*`.
(El repo `PGSCOM/dynmap-neoforge` tampoco vale: pese al nombre, sus releases son jars `forge-1.21`
para Arclight.)

Y Dynmap no es un extra de warMod: **las naciones SON marcadores de área suyos**. 26 de los 99
ficheros del mod lo tocan, `Zone`, `WarState`, los comandos y `BlockGuard` incluidos.

Por eso este repositorio incluye un **port propio de Dynmap a NeoForge**, en
[`../dynmap-neoforge`](../dynmap-neoforge). No es una recompilación del mod entero: el core, la API,
Jetty y los recursos web se toman tal cual del jar oficial de Forge, y solo se reescribe la capa de
plataforma (`org.dynmap.forge_1_21` → `org.dynmap.neoforge_1_21_1`, unas 2.900 líneas). Ver su
[README](../dynmap-neoforge/README.md).

El jar que va en `mods/` es el que produce ese proyecto:
`Dynmap-3.7-beta-8-neoforge-1.21.1.jar`.

### Qué versión debe correr el servidor: **1.21.1**

En NeoForge los `dependencies` son rangos de verdad, no coincidencias exactas como los `depends` de
Fabric, así que aquí no hace falta el baile de versiones que pedía 26.1 —ni la tarea `patchDynmap`
que reescribía el `fabric.mod.json` de Dynmap, que ha desaparecido—.

Queda un detalle que sí muerde, y es de ordenación de versiones, no de compatibilidad: Dynmap se
publica en beta, y en el orden de Maven **`3.7-beta-8` va ANTES que `3.7`**. Un rango `[3.7,)`
rechaza justamente el jar que hay que usar, con un mensaje que parece un fallo de compatibilidad y no
lo es:

```
Mod warmod requires dynmap 3.7 or above -- Currently, dynmap is 3.7-beta-8
```

Por eso `neoforge.mods.toml` declara `versionRange="[3.7-beta-8,)"`.

### Almacenamiento (SQL)

El port a NeoForge **no toca nada de esto**: el almacenamiento vive en DynmapCore, que se reutiliza
sin recompilar. Están los mismos backends (`filetree`, `sqllte`, `mysql`, `mariadb`, `mssql`,
`postgresql`, `aws_s3`) y los mismos drivers embebidos que en el jar oficial.

Lo que conviene saber, y que es igual en el Dynmap oficial:

| Backend | ¿Driver incluido? |
| --- | --- |
| `filetree` (por defecto) | No necesita |
| `postgresql` | **Sí**, va embebido en `org/dynmap/org/postgresql/` |
| `sqlite` | **No.** Busca `org.sqlite.JDBC` y si no está registra *"SQLite-JDBC classes not found - sqlite data source not usable"* |
| `mysql` / `mariadb` / `mssql` | **No.** Busca `com.mysql.cj.jdbc.Driver` y avisa igual |

Es decir: **SQLite y MySQL no funcionan tal cual en ningún Dynmap**, ni el oficial ni este — hay que
poner el driver JDBC en el classpath del servidor, que en Fabric es incómodo. Si quieres base de
datos sin pelearte, **PostgreSQL es el único que funciona de fábrica**. Si no la necesitas,
`filetree` es lo más simple y es el valor por defecto.

## Nombres de Minecraft: nada que traducir

El port a 26.1 empezó traduciendo cada nombre de Yarn al oficial de Mojang, porque Fabric dejó de
publicar mappings. Este backport **no repite ese trabajo**: NeoForge usa los nombres oficiales de
Mojang en 1.21.1 igual que 26.1, así que el punto de partida ya está en el idioma correcto.

Lo que sí cambia son los nombres que Mojang movió entre 1.21.1 y 26.1, que hay que deshacer uno a
uno, y toda la capa de loader. El detalle está en [PORTING.md](PORTING.md).

## Serene Seasons: sí hay fork, y no se redistribuye

Durante un tiempo el calendario funcionó contra el Serene Seasons público, deduciendo los años
completos de observar cuándo `seasonCycleTicks` daba la vuelta (`CycleCounter`). Eso ya no es así:
el fork volvió para lo que no se puede deducir observando —los colores absolutos por subestación, el
color del agua y el color por bioma más cercano—, y con él volvieron `completedCycles` y
`dayTimeSynced` como campos de verdad en `SeasonSavedData`.

Hoy warMod **compila y se ejecuta contra un Serene Seasons parcheado**. El parche vive en
[`sereneseasons-patch/`](sereneseasons-patch/README.md) como **código fuente**, no como un jar
opaco: son doce clases que se recompilan contra el jar público de NeoForge y se reinyectan encima.
De ahí sale `SereneSeasons-neoforge-1.21.1-10.1.0.9+warmod.jar`.

> **Serene Seasons es All Rights Reserved.** Ese jar parcheado es para este servidor; no está en
> git, no se publica, y repartirlo a los jugadores (por ejemplo con AutoModpack) es justo lo que la
> licencia no permite. Lo que este repositorio guarda es el parche, que es obra propia.

## El calendario

**Un día in-game es un día de calendario**, y los meses tienen su longitud real: 31 enero, 30 abril,
28 febrero —29 en los bisiestos, con la regla gregoriana completa, incluida la de los siglos—.

Las dos cosas a la vez no salían mientras la fecha se derivaba del ciclo de estaciones: el mes era la
subestación de Serene Seasons, las doce subestaciones miden todas lo mismo y los meses no. O los
meses duraban igual, o la fecha avanzaba a saltos.

Así que la fecha lleva ahora **su propia cuenta de días** (`CalendarDays`): el día del mundo más un
desplazamiento guardado en `data/warmod/calendar.json`, que solo mueve `/fecha set`. La conversión de
esa cuenta a una fecha la hace `java.time.LocalDate`, o sea el calendario gregoriano de la biblioteca
estándar. El día 0 es el 1 de marzo del año 1, que es donde arrancaba el ciclo, así que el punto de
partida no cambia.

**Las estaciones siguen exactamente igual.** De Serene Seasons se lee la subestación, que da el
nombre de la fase (Inicios/Mediados/Finales) y alimenta el blend de colores; el ciclo, el
desplazamiento de `SeasonShift` que ancla cada *mid* a su fecha real y el blend continuo no se
tocaron. `/fecha set` además mueve el ciclo con la fecha, para que la estación no se quede atrás.

De propina: al no depender ya el año de `completedCycles`, **el fork de Serene Seasons dejó de hacer
falta también en SkipNight**. Los dos proyectos funcionan contra el Serene Seasons público.

### Los colores no se desfasan

El ciclo de Serene Seasons avanza a su ritmo (12 × `subSeasonDuration` días) y la fecha al suyo (365),
así que por su cuenta se irían separando un poco más cada año. Para que no pase, warMod **fija el
ciclo a la fecha en cada tick**: la posición del ciclo pasa a ser una función de la fecha, no un
contador aparte, y por construcción no puede desfasarse.

Es solo asignar un entero, así que no cuesta nada: Serene Seasons ya guarda y sincroniza con los
clientes cada 20 ticks por su cuenta, y no hace falta forzar nada. Se incluye además la fracción del
día en curso, para que el blend de colores avance de forma continua en vez de congelarse durante el
día y saltar a medianoche. La correspondencia es la de siempre —marzo es la subestación 0— y el
desplazamiento de `SeasonShift` se respeta igual, así que la relación entre fecha y estación es la
que había antes de separar el calendario del ciclo.

Se puede apagar con `alignSeasonToCalendar` en la config, y solo se aplica al overworld. `/fecha set`
usa la variante inmediata, que además guarda y avisa a los clientes en el acto para que la estación
salte con la fecha.

## Clases

Al entrar por primera vez, un cofre virtual pide elegir entre **guerrero, mago e ingeniero**, y la
elección es para siempre. No hace falta que el jugador instale nada: el menú es un contenedor normal
—la misma idea que `/nation menu`— y las restricciones se resuelven cancelando eventos en el
servidor, así que un cliente vanilla ve y sufre exactamente lo mismo.

| | Guerrero | Mago | Ingeniero |
| --- | --- | --- | --- |
| Vida | 10 ❤ | **8 ❤** | 10 ❤ |
| Stamina | **100** | **50** | **75** |
| Daño cuerpo a cuerpo | normal | **×0,5** | normal |
| Maná | 100 | **200** | **50** |
| Armaduras de mago | ✗ | ✓ | ✗ |
| Mesas de Iron's Spellbooks | ✗ | ✓ | ✗ |
| Fabricar cosas de Create | ✗ | ✗ | ✓ |
| Libros de habilidad de Epic Fight | ✓ | ✗ | ✗ |
| Habilidades especiales de arma | ✓ | ✗ | ✗ |
| Barra de maná | contextual | **siempre** | contextual |
| Equipo inicial | cota de malla + un arma de hierro | armadura de mago errante + Ironbound Tome con 2 hechizos | llave inglesa, gafas y caja de herramientas |

Los 100 de maná del guerrero no son un regalo: son el valor por defecto de Iron's Spellbooks, que es
el que tiene todo el mundo si nadie lo toca.

### Los números son atributos, no casos especiales

Vida, daño y maná se aplican como **modificadores de atributo** con un id fijo
(`warmod:class_max_health`, `warmod:class_melee`, `warmod:class_max_mana`). De ahí salen tres cosas
gratis: se guardan solos en el NBT del jugador, cambiar de clase no deja rastro porque antes de
aplicar nada se borran los tres, y el maná funciona sin que warMod dependa de Iron's Spellbooks para
compilar —el atributo `irons_spellbooks:max_mana` se busca por nombre, y si el mod no está, no pasa
nada—.

Lo que guarda cada clase es el valor **absoluto**, y el modificador es la diferencia contra el valor
base. Así «8 corazones» siguen siendo 8 aunque otro mod suba la vida base.

El daño va con `ADD_MULTIPLIED_TOTAL` y no con un `ADD_VALUE` fijo, porque en 1.21 el daño del arma
es también un modificador sobre ese mismo atributo: multiplicar sobre el total es lo único que
reduce a la mitad tanto el puñetazo como el hachazo.

### Ampliarlo es editar un JSON

Cada clase tiene tres etiquetas en `data/warmod/tags/`. Añadir un objeto exclusivo más adelante es
meter su id ahí —en el mod o en un datapack del servidor, que manda sobre el del mod—, sin tocar Java
ni recompilar.

| Etiqueta | Qué restringe |
| --- | --- |
| `warmod:<clase>_only` (objetos) | empuñarlo o vestirlo |
| `warmod:<clase>_craft_only` (objetos) | fabricarlo a mano |
| `warmod:<clase>_blocks` (bloques) | interactuar con él |

`<clase>` es `guerrero`, `mago` o `ingeniero` —el mismo nombre que se guarda y que se escribe en
`/clase set`, a propósito: con dos nombres para la misma clase, la etiqueta acaba desalineada y la
restricción deja de aplicarse **sin dar ningún error**, porque una etiqueta que no existe está vacía.
Por eso `/clase info` cuenta lo que ha resuelto cada una.

De fábrica solo vienen dos rellenas: `warmod:mago_only`, que incluye las cuatro etiquetas de armadura
de Iron's Spellbooks, y `warmod:mago_blocks`, con la mesa de inscripción, la forja de pergaminos y el
yunque arcano. El caldero del alquimista no está; si se quiere reservar también, es una línea más.

Las tres restricciones están separadas a propósito, porque no siempre van juntas: el ingeniero es el
único que fabrica cosas de Create, pero cualquiera puede subirse a un tren ya construido.

### El arma del guerrero

Sale con la **cota de malla entera** —que es la armadura que no se puede fabricar, así que se regala
sin adelantarle el hierro— y **un arma de hierro que elige él**: la espada de vanilla o una de las
cinco de Epic Fight (espada larga, mandoble, tachi, lanza y daga).

Elegir arma añade un tercer paso al menú, después de confirmar la clase. Solo aparece para las clases
que ofrecen varias, así que mago e ingeniero siguen entrando en dos clics.

La pantalla se pinta con las armas que **existen de verdad** en este servidor, no con la lista
escrita: sin Epic Fight aparecería solo la espada de hierro en vez de seis huecos rotos. Y lo que se
entrega se valida contra esa misma lista al recibir el clic — un menú es cliente, y de un cliente no
se fía uno.

`/clase equipo` no puede preguntar, así que en ese caso da la primera disponible.

### Los hechizos del tomo

El Ironbound Tome no sale en blanco: lleva **dos hechizos de nivel 1 sorteados al azar**, sin repetir.
Son suyos y puede cambiarlos en una mesa de inscripción cuando quiera —se inscriben desbloqueados—.
El número está en `mageStartingSpells`; el tomo tiene seis huecos, así que por encima de seis sobra,
y a 0 se entrega vacío.

El sorteo se limita a los hechizos **comunes a nivel 1** y a los que el servidor no tenga desactivados
en la config de Iron's Spellbooks. Conviene no exagerar lo que ese filtro hace: de los 112 hechizos
registrados, 111 entran en el sorteo. La rareza en ese mod **sube con el nivel**, así que a nivel 1
casi todo es común por construcción; el filtro solo aparta lo que arranca ya por encima de común.
`/clase info` dice cuántos candidatos hay, que es la forma de ver si la config del servidor ha dejado
el sorteo corto.

Esto es lo **único** de warMod que se compila contra las clases de Iron's Spellbooks, y por eso vive
aislado en `com.warmod.compat.SpellbookCompat`, detrás de una comprobación de `ModList`. Todo lo demás
que el mod toca de ahí —el atributo de maná, las armaduras, las mesas— va por id de registro y
funciona igual si no está instalado. La diferencia es que el contenedor de hechizos es un componente
con formato propio: escribirlo a mano sería inventarse su serialización y que dejara de encajar en la
siguiente versión sin un solo error de compilación.

### Create se detecta solo

La única regla que no cabe en una etiqueta es la del ingeniero: Create y sus derivados son miles de
objetos repartidos por un puñado de mods, sin nada que los agrupe, y enumerarlos caducaría en cuanto
se añadiera un addon. Lo que sí es cierto de todos ellos es que declaran a `create` como dependencia
**obligatoria**, así que la familia se deduce del grafo de dependencias que FML ya tiene cargado:
`create` más todo lo que dependa de él, a cualquier profundidad.

Con el modpack de este servidor eso da `create`, `createbigcannons`, `railways`, `pipeorgans`,
`aeronautics`, `offroad` y `simulated`, y recogerá solo cualquier addon que se añada después.
`/clase info` enseña lo que ha detectado. Se deja fuera `sable`, que pese al nombre es una librería
de render que ni depende de Create ni Create de ella. Solo se siguen las dependencias `required`: una
`optional` es «si está, me integro con él», y eso no convierte a nadie en un addon.

### Dónde se corta cada cosa

El crafteo se corta en `AbstractContainerMenu#clicked` y no en `Slot#mayPickup`, que sería lo
evidente, porque `mayPickup` no cubre todas las formas de vaciar la casilla de resultado: el
shift+clic va por el `quickMoveStack` de cada menú, que no lo consulta, y lo mismo pasa con el
intercambio por tecla numérica. `clicked` es por donde pasan todas.

**Las máquinas automáticas de Create siguen produciendo para todos**, y es una decisión, no un
descuido: un Mechanical Crafter no tiene jugador que haga clic, así que una fábrica montada por el
ingeniero le sirve a la nación entera. Lo que tiene dueño es el crafteo a mano.

Las armaduras no se cancelan, **se retiran**. Equipar una pieza puede pasar por sitios que no dan un
evento cancelable —un dispensador, un `/item replace`, el botón de equipar de otro mod—, así que en
vez de tapar cada agujero se repasa el equipo una vez por segundo y lo que no toca vuelve al
inventario. Son cuatro casillas por jugador: no se nota.

### Comandos y ajustes

```
/clase                        tu clase y tus números
/clase info                   qué ha detectado como Create y qué resuelve cada etiqueta  (admin)
/clase set <clase> [jugador]  cambiar de clase, sin repartir equipo                      (admin)
/clase equipo [jugador]       entregar el equipo inicial de la clase que ya se tenga     (admin)
/clase reset [jugador]        dejar sin clase: volverá a elegir al entrar                (admin)
```

El jugador es **opcional** y por defecto eres tú, como en `/gamemode`, para que probar una clase sea
`/clase set mago` y nada más. Ese orden —clase primero— tampoco es capricho: con el jugador delante,
Brigadier no podría distinguir `/clase set mago` entre una clase y un jugador que se llame «mago».

`set` no reparte equipo a propósito, porque cambiar de clase diez veces seguidas probando algo
llenaría el inventario de armaduras de mago. Cuando sí haga falta, `/clase equipo` lo entrega aparte
—y se puede repetir, que es lo que se quiere de un comando de administrador—.

En `config/warmod.json`: `enableClasses` apaga el sistema entero, y `engineerCraftNamespaces`
—vacío por defecto— desactiva la detección automática y usa exactamente la lista que se le ponga.

El estado vive en `data/warmod/classes.json`, aparte de `state.json`: la política se reescribe entera
cada vez que algo cambia, y la clase de un jugador se elige una vez y no se vuelve a tocar, así que
mezclarlos solo serviría para que un fichero corrupto se llevara al otro por delante.

## Espadas de Iron's Spellbooks: sin receta

Las armas cuerpo a cuerpo de Iron's Spellbooks ya no se fabrican. **No hay ningún jar modificado**:
lo que hace warMod es traer sus propias copias de esas recetas en
`data/irons_spellbooks/recipe/`, idénticas a las originales salvo por una condición que nunca se
cumple:

```json
"neoforge:conditions": [ { "type": "neoforge:false" } ]
```

Es la forma que NeoForge da para desactivar una receta, y tiene la ventaja de que la receta
**desaparece también de JEI**: no queda como algo que parece fabricable y luego no sale, que es lo que
pasaría bloqueándolo al sacar el resultado.

| Arma | Cómo se hacía | Estado |
| --- | --- | --- |
| Amethyst Rapier | mesa de crafteo | anulada |
| Spellbreaker | mesa de crafteo | anulada |
| Boreal Blade | mesa de crafteo | anulada |
| Legionnaire Flamberge | yunque de herrería, sobre una Decrepit Flamberge | anulada |
| Hellrazor | yunque de herrería, sobre una Decrepit Scythe | **se mantiene** — es una guadaña, no una espada |

Magehunter, Claymore, Misery, Decrepit Flamberge y Decrepit Scythe no llevaban receta de entrada: solo
salen de botín, y ahí siguen. Anular las recetas no retira las espadas que ya existan en un mundo.

### Que esto funcione depende del orden de carga

Los `data/` de todos los mods se funden en un único pack, y cuando dos traen el mismo fichero gana el
que se cargue después. warMod declara a `irons_spellbooks` con `ordering="AFTER"` en su
`neoforge.mods.toml` justamente por esto, y además el orden alfabético cae del mismo lado, así que van
dos motivos independientes.

Comprobado en un servidor de verdad: con las anulaciones puestas el servidor carga **1519** recetas y
sin ellas **1523**, las cuatro de diferencia. Si alguna vez volviera a haber cinco espadas fabricables,
la señal es esa cuenta en el log (`Loaded N recipes`), y la salida segura es mover estos cuatro
ficheros a un datapack del mundo (`world/datapacks/`), que gana siempre sobre cualquier mod.

## Epic Fight: stamina y descanso

El servidor llevaba **Stamina Interactions Reworked** y se retiró. De sus cuatro cosas solo interesaban
dos, y las otras dos no se podían apagar:

| | |
| --- | --- |
| Coste de stamina por arma | **se queda**, reimplementado aquí |
| Descanso junto a la hoguera | **se queda**, reimplementado aquí |
| Regeneración propia | **se queda**, reimplementada aquí — sin la bonificación por agacharse |
| Stamina guardada entre sesiones | **se queda**, reimplementada aquí |
| Agotamiento al llegar a cero | fuera — su `StaminaMonitor` no consultaba la config en ningún punto |
| Postura de «cansado» | fuera — imposible de cancelar, ver abajo |

Lo del agotamiento se llegó a resolver con un mixin que cancelaba su tick. Lo de la animación **no
tiene solución limpia**: ese mod la aplica con un `@Inject` en el `TAIL` de
`AbstractClientPlayerPatch.updateMotion`, y Mixin **renombra los manejadores al fusionarlos**
(`handler$<hash>$<nombre>`), así que no queda un nombre estable al que engancharse. Se probó, el
servidor se negó a arrancar con un `could not find any targets matching 'updateMotionPostInject'`, y
ahí se acabó esa vía. Deshacerlo después tampoco valía: el `updateMotion` de Epic Fight deja quince
posturas posibles —`SIT`, `SLEEP`, `FALL`, `SNEAK`, `RUN`, `CLIMB`…—, así que «volver a poner IDLE»
te dejaría de pie estando sentado en una barca.

Con las dos mitades buenas cabiendo en un fichero, salía más limpio quedárselas y soltar el mod.

### Lo que es del guerrero

Dos cosas de Epic Fight quedan reservadas al guerrero, y cada una se corta donde toca:

- **Los libros de habilidad** van por etiqueta, `warmod:guerrero_only`, así que los bloquea el mismo
  camino que todo lo demás.
- **Las habilidades especiales de arma** no. Se cortan al *lanzarlas*, enganchando `SkillCastEvent`
  y mirando si el hueco es `WEAPON_INNATE`. Prohibir solo el libro no bastaría: un arma puede traer
  la suya de fábrica y se colaría igual.

A quien no es guerrero se le **oculta además el icono de carga de esa habilidad**, cancelando
`BattleModeGui.renderWeaponInnateSkill`. Dejarlo puesto solo serviría para que la intentara y no
entendiera por qué no sale.

El libro se corta en **`SkillBookItem.use`**, y costó dos intentos fallidos llegar ahí:

1. Cancelar `PlayerInteractEvent` solo valía en el servidor, y la ventana la abre el cliente: se
   cancelaba el uso pero el menú salía igual.
2. Cancelar `PlayerPatch.openSkillBook` tampoco, y por un motivo más sutil: **`LocalPlayerPatch` lo
   sobrescribe**, así que en el cliente corría la versión de la subclase y el mixin sobre la clase
   base no se ejecutaba nunca. El libro seguía abriéndose *y gastándose*.

El objeto es el único punto por el que pasan las dos. Se devuelve `fail` y no `pass`, que es lo que
evita que se consuma. Y como **solo hay una clase de libro** —el hechizo que contiene es un componente
del objeto, no un item distinto—, cortar ahí cubre de una vez todas las habilidades que vengan de un
libro: pasivas, guardia, esquive, activas y especiales.

Al cambiar de clase se le **borran las habilidades** de Epic Fight
(`epicFightResetSkillsOnClassChange`). No es limpieza opcional: quien deja de ser guerrero ya no puede
abrir el libro, así que lo aprendido se le quedaría puesto para siempre.

Se hace con el comando del propio mod, `/epicfight skill clear <jugador>`, y no llamando a su
`clearContainersAndLearnedSkills`. La diferencia no es de estilo: ese método borra el estado del
servidor pero **el cliente se queda con el suyo**, así que los huecos siguen pintados como ocupados,
la habilidad ya no está, y encima cuenta como aprendida — de modo que no se puede volver a aprender.
El comando hace lo mismo y además manda el paquete que pone al cliente al día.

### Ojo: varias cosas de Epic Fight son *game rules*, no config

Y engaña, porque `epicfight-common.toml` tiene entradas con esos mismos nombres —`maxPassiveSkills`,
`canSwitchPlayerMode`, `keepSkills`— que **solo son el valor con el que nace un mundo**. Cambiarlas ahí
en un mundo que ya existe no hace absolutamente nada, y no avisa de ello.

Por eso warMod las fija al arrancar el servidor, con `epicFightGameRules` en su config. Vienen dos:

| Regla | Valor | Por qué |
| --- | --- | --- |
| `maxPassiveSkills` | `3` | Cuántas pasivas se pueden llevar. Ver abajo: **la regla sola no basta**. |
| `canSwitchPlayerMode` | `false` | Apaga la tecla que alterna modo. Solo la mira el gestor de teclado, así que no estorba al cambio automático por arma. |

Admite cualquier regla, no solo las de Epic Fight. Vaciar el mapa desactiva todo esto.

#### Y la regla de las pasivas, sola, no sirve de nada

Epic Fight **solo comprueba `maxPassiveSkills` en una de las tres vías** por las que su pantalla
equipa una pasiva: la mira `equipPassive` —el botón que la coloca sola— y no la miran ni el clic sobre
un hueco concreto ni `EquipSkillButton`. Y como el servidor acepta el paquete `CPChangeSkill` sin
validar nada, se podía dejar la regla en 3 y llenar igualmente los dieciséis huecos. Con `/gamerule
maxPassiveSkills` devolviendo 3, que es lo que despista.

Se ataca por los dos lados, y hacen falta los dos.

**En el origen** (`PassiveContainerFilterMixin`, sobre `PlayerSkills.getSkillContainersFor`): el
jugador pasa a tener de verdad tres huecos de pasiva en vez de dieciséis con un tope puesto por
encima. Al pulsar «Learn», el libro pide los contenedores de la categoría y, si hay más de uno, abre
`SlotSelectScreen` con el conjunto entero — de ahí los dieciséis cuadrados. Recortando ese conjunto se
arregla la pantalla sin tocarla.

Se filtra ahí y no en la pantalla porque esta guarda su lista con `toList()`, que es inmutable, y
además recalcula la visibilidad de los botones al hacer scroll: esconderlos se desharía solo al primer
movimiento de rueda. Y de propina, `getFirstEmptyContainer` y `hasEmptyContainer` se apoyan en ese
método, así que con los tres llenos el botón de aprender se apaga solo.

**En el cliente** (`SkillBookScreenMixin`, sobre `acquireSkillTo`): es el método que corre al pulsar
«Learn» en el libro, y hace las cosas en este orden:

```java
container.setSkill(skill);   // se la pone en LOCAL
...
CPChangeSkill                // y después avisa al servidor
```

Por eso rechazar el paquete no bastaba: cancelarlo impedía que cuajara de verdad, pero no deshacía lo
que el cliente ya se había aplicado — salía el aviso y la habilidad se quedaba puesta igual. Cortando
en la cabecera de ese método no llega a ocurrir ninguna de las dos cosas.

**En el servidor** (`PassiveSkillLimitMixin`, sobre `handleChangeSkill`): es el que manda. La pantalla
vive en el cliente y de un cliente no se fía uno. Con los huecos ocultos no debería saltar nunca en
juego normal. Se rechaza solo *ocupar un hueco vacío* estando ya en el tope; sustituir lo que hay no
sube la cuenta y se deja pasar.

Ese mixin es una **interfaz** y no una clase, porque su objetivo lo es. Mixin exige que coincidan y
con una clase el arranque se cae con «target type mismatch».

### El modo de combate deja de ser una tecla

Se enciende al empuñar un arma cuerpo a cuerpo y se apaga al guardarla. La tecla de Epic Fight
(`key.epicfight.switch_mode`) **no hace falta desmapearla**: el ajuste se aplica al final de cada tick
de cliente, así que una pulsación se deshace dentro del mismo tick, antes de dibujar nada. El
resultado es que la tecla no hace nada, sin haber tenido que pelearse con su gestión de entrada.

Qué cuenta como arma sale de la **categoría** que Epic Fight le da al objeto, no de una lista de ids
(`epicFightBattleModeCategories`). Así entra cualquier arma de cualquier mod que declare la suya, sin
enumerarlas. Pico, pala y azada tienen categoría en Epic Fight pero no están en la lista: son
herramientas, y empuñarlas no debería meterte en postura de combate.

El cambio de modo solo se pide **cuando hace falta**. `toEpicFightMode` y `toVanillaMode` reinician la
animación, y llamarlos cada tick dejaría al jugador congelado en el primer fotograma.

> **Esto sustituye a Epic Fight - Smart Items Addon**, que hacía lo mismo al revés: su lista es de
> objetos que *fuerzan* el modo vanilla, de modo que para dejar solo las armas habría que enumerar el
> resto del juego. Con los dos instalados se pelearían cada tick, así que ese mod se desactiva.

### La barra de maná, por clase

Iron's Spellbooks tiene `manaBarDisplay`, pero es **un solo valor para todo el mundo**. La mitad la
hace ese ajuste puesto en `Contextual` —guerrero e ingeniero solo la ven al empuñar algo mágico o al
no tener el maná lleno— y la otra mitad un mixin sobre `shouldShowManaBar`, que es público y estático:
para el mago devuelve siempre `true`.

Eso obliga a que **el cliente sepa su clase**, que hasta ahora no hacía falta porque todo se resolvía
en el servidor. De ahí `ClassSyncPayload`, que se manda al entrar y al cambiar de clase. Va con el id
de texto y no con el `ordinal()`, por lo mismo que el fichero de guardado.

Un cliente que mintiera ahí no se saltaría nada: solo decide si se pinta una barra.

### Coste por golpe

`EpicFightCompat` se suscribe a `ComboAttackEvent`, que es del bus propio de Epic Fight y es el único
punto que ve un ataque ya validado y todavía cancelable. Cobra según la categoría del arma
(`epicFightWeaponStaminaCosts` en la config), y si no llega, cancela el golpe.

El cobro pasa por `getModifiedStaminaConsume`, o sea que se le pregunta a Epic Fight cuánto cuesta
**de verdad**: hay habilidades y objetos que abaratan el consumo, y saltárselo sería cobrar de más a
quien se lo ha ganado.

Las categorías se resuelven **al arrancar el servidor, no al construir el mod**, y no es un detalle
de estilo: las de Epic Fight son un *enum extensible* que se rellena durante la carga, así que en el
constructor no existe ninguna y todas las búsquedas devuelven `null`. Se descubrió arrancando un
servidor de verdad —las diez categorías salían como «desconocida» en el log—, no leyendo el código.
Por eso el arranque dice cuántas resolvió:

```
Epic Fight: 10 categorías de arma con coste de stamina
```

Las que no aparezcan en la config no cuestan nada, que es por lo que no están `fist`, `shield` ni
`not_weapon`.

### Regeneración

La lleva warMod, no Epic Fight. Al encenderlo (`epicFightCustomStaminaRegen`) se pone a **cero** el
atributo `epicfight:stamina_regen`, y eso basta para que Epic Fight se aparte: su código comprueba
`if (regen > 0)` antes de regenerar. Sin ese paso habría dos regeneraciones sumándose a espaldas la
una de la otra.

`epicFightStaminaRegenPerSecond` y `epicFightStaminaRegenDelayTicks` son los dos únicos mandos: cuánto
recupera por segundo y cuánto hay que estar sin gastar antes de empezar.

El retraso se mide con **dos relojes**, y hacen falta los dos.

El primero es de Epic Fight: `getTickSinceLastAction()` se queda **congelado mientras dura la
animación** y solo empieza a contar cuando el jugador puede volver a actuar. Sin él la recuperación
parecía instantánea, y el motivo es sutil: `ComboAttackEvent` salta al *iniciar* el golpe, así que
midiendo desde ahí el retraso se consumía entero durante el propio mandoble y la stamina volvía nada
más terminarlo. De paso cubre gratis esquives y guardias.

El segundo es propio, por si la stamina baja sin que Epic Fight lo considere una acción suya —otro
addon, un comando—, que su contador no vería.

No hay bonificación por agacharse.

Si algo no cuadra, `epicFightStaminaDebug` escupe en el log la stamina y **a cuánto está el atributo
de regeneración de Epic Fight**: si no sale `0.00`, la que está regenerando es la suya. Y para que eso
no pueda pasar de forma silenciosa, el apagado se reafirma en cada barrido en lugar de solo al entrar.

El modificador que apaga la regeneración nativa es **transitorio**, así que no sobrevive a cerrar
sesión: se vuelve a poner al entrar y al reaparecer, que es cuando los atributos vuelven a los de
fábrica.

### La stamina se guarda

Con `epicFightPersistStamina`, la stamina sobrevive a cerrar sesión en vez de volver al máximo. Se
guarda en el NBT persistente del jugador y no en un fichero aparte, porque es un dato suyo: si se
borra su partida, se va con ella.

Al entrar **no se devuelve en el acto**. Epic Fight todavía no ha terminado de montar el parche del
jugador en ese momento, así que asignarla ahí se pierde sin dar ningún error. Queda pendiente y la
devuelve el primer barrido que encuentre el parche listo.

### El medidor circular

La barra de stamina de Epic Fight se sustituye por una **rueda al estilo de Breath of the Wild**, que
es lo que hace DawnCraft. Se apaga con `staminaWheel`, y se coloca con `staminaWheelOffsetX/Y`,
`staminaWheelRadius` y `staminaWheelThickness`.

Se coloca en caliente con **`/rueda`**, que es un comando de cliente y no pide permisos:

```
/rueda                             ver los valores actuales
/rueda pos <x> <y>                 mover respecto al centro de la pantalla
/rueda tamano <radio> <grosor>     redimensionar
/rueda on | off                    encender o apagar
```

La X va desde el centro de la pantalla y la **Y hacia arriba desde el borde inferior**, que es como
se coloca el resto del HUD: así la rueda se queda pegada a la barra rápida en vez de despegarse al
cambiar de resolución o de escala de GUI.

Por defecto cae en el **hueco entre la vida y la comida**. Ese hueco mide unos 20 píxeles de GUI, de
ahí que el radio por defecto sea 10 y no más.

Guarda los cambios en el `warmod.json` del jugador, así que sobreviven al reinicio. Existe porque
colocar un HUD a ojo editando un JSON es insufrible: cada píxel costaría cerrar el juego, tocar el
fichero y volver a entrar.

Lo que acabas de gastar **se queda en rojo** un momento antes de recogerse
(`staminaWheelSpentHoldTicks`, a 0 se desactiva). En una rueda que se vacía deprisa, es la única
forma de ver de un vistazo lo que te ha costado el último golpe. Cuenta cualquier bajada —golpe,
esquive, guardia—, así que no depende de conocer una a una las cosas que gastan stamina. Mientras
quede rojo por recoger, la rueda no se desvanece aunque la stamina ya esté llena.

Se comporta como la del juego original: **no está mientras esté llena**, aparece en cuanto gastas, se
queda un momento y se desvanece al recuperarte. Si te quedas a cero se pinta entera y en naranja —
entonces lo que importa no es cuánto queda, sino que no queda nada— y no se va hasta que vuelvas a
llenarla.

Está dibujada **sin texturas**, con dos anillos de triángulos generados en el momento
(`TRIANGLE_STRIP` sobre `POSITION_COLOR`). Así no hay que mantener un PNG por cada tamaño: cambiar el
radio o el grosor desde la config no deja nada borroso. El ángulo cero es arriba y crece en el
sentido de las agujas del reloj, como se vacía la rueda en el original.

La barra propia de Epic Fight se cancela en `BattleModeGui.renderStaminaBar`, que es un método suyo,
público y estable. Es la diferencia con el intento de quitar la animación de «cansado» de Stamina
Interactions Reworked: aquello era un manejador fusionado por Mixin, sin nombre fijo al que apuntar.
Solo se cancela la barra de stamina; los iconos de habilidad y la barra de carga siguen igual.

**Es de cliente.** Apagarlo o moverlo en el servidor no se lo cambia a nadie: cada jugador tiene su
`warmod.json`.

#### Lo que se probó y lo que no

El cliente de desarrollo arranca entero con warMod y Epic Fight **sin un solo error de mixin**, que
era el riesgo serio: un mixin de cliente que falle tumba el juego al arrancar, no en el servidor.

Cómo se ve la rueda en partida no se ha comprobado. Es un HUD, y hay que mirarlo.

### Descanso de hoguera

Agachado diez segundos a menos de cinco bloques de una hoguera **encendida**: tres minutos de
`epicFightCampfireBonusStamina` de stamina máxima de más, la regeneración multiplicada por
`epicFightCampfireRegenMultiplier`, y Regeneración y Fuerza de vanilla.

La stamina de más va como modificador **transitorio** y no como efecto propio: un transitorio no se
guarda en el NBT, así que un servidor que se cae a mitad del buff no deja a nadie con stamina de más
para siempre, y de paso no hay que registrar un MobEffect solo para esto. La regeneración extra no es
un atributo, la aplica el propio bucle de regeneración — multiplicar `stamina_regen` no serviría de
nada estando a cero.

### La stamina base

Epic Fight da **15** de stamina, que se queda muy corto; aquel mod la subía a 100. Ahora eso es parte
del sistema de clases: `maxStamina` en `PlayerClass`, aplicado por el mismo camino que la vida y el
maná —modificador con id fijo sobre `epicfight:stamina`, buscado por nombre, ignorado si Epic Fight
no está—. Las tres clases llevan 100, y el sitio natural para diferenciarlas es ese: subirle la del
guerrero es cambiar un número.

## Parties

`/party` junta a hasta **seis** jugadores. Solo el líder gestiona (`invitar`, `expulsar`, `lista`,
`disolver`); los demás aceptan, rechazan o salen. Cada subcomando tiene también su nombre en inglés.
Las parties se guardan en `data/warmod/parties.json` y sobreviven a reinicios; las invitaciones
caducan a los 5 minutos.

- **Sin daño entre miembros**: golpes, flechas y pociones de otro miembro se cancelan.
- **Barra de localización**: la de la 1.21.6, traída a la 1.21.1 y solo con los de tu party. Ocupa
  el sitio de la barra de experiencia y le cede el sitio 5 s al ganar experiencia, igual que vanilla.
- **Grupo de voz** (Simple Voice Chat, opcional): al fundar la party se crea un grupo privado y entra
  el líder, salvo que ya estuviera en otro; quien acepta después entra si el grupo sigue existiendo y
  él no está en otro. Si todos lo dejan, SVC lo borra y la party no vuelve a meter a nadie.
- **Mazmorras**: el mod `mazmorras` lee `com.warmod.api.PartyApi` y mete a toda la party en la misma
  sala de espera.

## Marca de combate

Un golpe entre dos jugadores los deja **en combate** a los dos durante `combatTagSeconds` (20 s).
Desconectarse marcado mata al personaje con el daño `warmod:combat_log`, que atraviesa armadura,
escudo y tótem, y la muerte se la apunta el último que le pegó. Vale en guerra y fuera. Los golpes
cancelados —entre miembros de una party o dentro de una zona protegida— no marcan. Otros mods pueden
marcar con `com.warmod.combat.CombatTag.tag`; bounty lo hace con cada avistamiento.

Sustituye a la antigua marca de guerra, y con ella desaparecen el bloqueo de perlas de ender y el de
cohetes con élitros.

## Naciones nuevas

- **Gracia contra la guerra** (`nationWarGraceDays`, 7): durante esos días desde la fundación, la
  nación no declara ni recibe guerras, no se une a ellas y no se ve arrastrada como garante ni por su
  facción.
- **Protección de territorio gratis** (`nationStarterProtectionDays`, 7): días por chunk, repartidos
  entre los que tenga (1 chunk, 7 días; 9 chunks, 7/9 de día). Ampliar la acorta, se gasta antes que
  el depósito de hierro y se renuncia con `/nation protection drop confirm`.
- **Colonias**: al hacerse colonia, la nación se queda con la protección que le quede a la capital.
- Las naciones fundadas antes de esto no tienen ninguna de las dos.

## Qué cambió al fusionar

| | |
| --- | --- |
| Mod id | Sigue siendo `warmod`. Los ids de registro que venían de SkipNight pasan a `warmod:` (componente `book_signature` y receta `book_signature_cloning`). |
| Config | Un solo `config/warmod.json` con los ajustes de los dos mods. |
| Calendario | `com.warmod.calendar` — la fecha ya no se lee por soft-dependency: `SkipNightApi` es ahora `CalendarApi`, interno. |
| Widget de Dynmap | De `dynmap/web/skipnight/` a `dynmap/web/warmod/`, junto a las banderas. El parcheo de `index.html` limpia también el `<script>` viejo. |
| **Fuera: saltar la noche** | `SleepSkipHandler` y sus ajustes no se han portado. Era la otra mitad de SkipNight y no entra aquí. |
| **Fuera: compat de Camerapture** | Su `PictureItem` ya no tiene el concepto de "copiado por" al que se enganchaba el arreglo de shift-click, así que el compat y su mixin desaparecen. La firma de libros propia sigue igual. |
| Fuera: `DynmapMarkerCleanup` | Solo borraba un marcador huérfano de una versión antigua de SkipNight. En un mundo nuevo no existe. |

## Compilar

Necesitas **JDK 21** (NeoForge 1.21.1; la versión de Fabric 26.1 pedía 25).

```sh
./gradlew setupLibs   # dependencias de Modrinth a libs/ (Serene Seasons, Camerapture, Iron's Spellbooks)
./gradlew build       # jar en build/libs/
```

`build` construye antes el Serene Seasons parcheado, porque warMod compila contra él: el parche es un
subproyecto y la dependencia está declarada, así que no hay que acordarse de nada.

Y aparte, el Dynmap para NeoForge, que es un proyecto hermano:

```sh
cd ../dynmap-neoforge && ./gradlew build
```

Las dependencias de `libs/` no están en git — ver [libs/README.md](libs/README.md).

## El backport a NeoForge 1.21.1

Está documentado en [PORTING.md](PORTING.md): el cambio de loader, qué APIs de Minecraft hubo que
deshacer entre 26.1 y 1.21.1, los mixins que cambiaron de objetivo y cómo se verificó.

## Licencia

MIT, ver [LICENSE](LICENSE).
