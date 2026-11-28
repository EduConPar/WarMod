# Sustituir menús por pantallas de FancyMenu

Cualquier menú de cofre del servidor (de warMod, de personajes, de bounty, de mazmorras o de otro mod) se puede sustituir por una pantalla propia de FancyMenu (una *custom GUI*). Su lógica no se toca: la pantalla enseña lo que hay en las casillas y sus botones las pulsan.

## 1. Saber la clave del menú

Con permisos de admin, escribe `/pantalla claves` y abre el menú. Encima de la barra de objetos sale su clave, por ejemplo `warmod:nacion/MainScreen`. Vuelve a escribir el comando para dejar de verlas.

Claves de tus mods:

| Menú | Clave |
|---|---|
| Nación (una por página) | `warmod:nacion/MainScreen`, `warmod:nacion/MembersScreen`, `warmod:nacion/RolesScreen`, … |
| Compañía (una por página) | `warmod:compania/CompanyMainScreen`, … y los apartados del libro, `warmod:compania/libro/correo` y `warmod:compania/libro/campamento` |
| Crónica de guerras | `warmod:guerra/WarListScreen`, `warmod:guerra/WarDetailScreen`, … |
| Contratos | `warmod:contratos/list`, `warmod:contratos/detail`, `warmod:contratos/tray` |
| Clase (sin personajes) | `warmod:clase`, `warmod:clase/confirmar`, `warmod:clase/arma` |
| Personajes | `personajes:slots`, `personajes:classes`, `personajes:new`, `personajes:delete` |
| Otros menús | `<mod>:<NombreDeLaClase>`, por ejemplo `bounty:BountyMenu` o `mazmorras:LootMenu` |
| Menús de Minecraft | su tipo, por ejemplo `minecraft:generic_9x3` |

## 2. Decir qué pantalla va con cada clave

En `config/warmod.json` del **servidor**:

```json
"fancyMenuScreens": {
  "warmod:nacion/MainScreen": "nacion_inicio",
  "warmod:guerra/*": "guerras"
}
```

- El valor es el nombre de la custom GUI de FancyMenu.
- Una clave acabada en `*` vale para todas las que empiecen igual.
- Lo que no aparezca aquí sigue siendo un cofre.

Para probar una pantalla en el servidor de verdad antes de ponerla para todos: `/pantalla probar <gui> <clave>`, por ejemplo `/pantalla probar company_menu warmod:compania/libro/*` (solo admin; el `*` vale como en la config). Vale solo para ti y hasta que salgas; `/pantalla probar quitar` lo deshace. Tu cliente tiene que tener esa custom GUI.

Para ver las pantallas sin ser de ninguna compañía ni nación: `/pantalla ejemplo compania` o `/pantalla ejemplo nacion` (solo admin). Abre el menú de una compañía o una nación inventadas, con miembros, roles, cartas, nexo, regiones, colonia y garantía de mentira, y entras como líder. Con `miembro` al final (`/pantalla ejemplo compania miembro`) entras con el rol más bajo y ves apagados los botones que no puede usar. Todo vive aparte y no se guarda: cambiar el nombre, los colores o los roles, contestar cartas o expulsar a alguien solo cambia el ejemplo, y volver a escribir el comando lo empieza de cero. Lo que saldría del ejemplo (plantar o mover el nexo, asentarse, contratos, mercenarios, el correo por chat, aportar material a la protección, el mapa de regiones) no hace nada y lo avisa en el chat.

La pantalla de elegir clase va aparte, en `classScreenFancyMenuGui`, porque su botón «Confirmar» crea el personaje. No pongas también `personajes:classes` en `fancyMenuScreens`: se abriría dos veces.

## 3. Lo que la pantalla puede leer

Mientras el menú está abierto, warMod rellena estas variables de FancyMenu. `N` es el número de casilla: la primera fila va de 0 a 8, la segunda de 9 a 17, y así.

| Variable | Contenido |
|---|---|
| `pantalla_clave` | la clave del menú |
| `pantalla_N_objeto` | id del objeto (para un elemento *Item*) |
| `pantalla_N_cantidad` | cuántos hay |
| `pantalla_N_nombre` | nombre del objeto, con sus colores `§` |
| `pantalla_N_descripcion` | las líneas de su descripción, separadas por saltos de línea |

Un *Text* o un *Tooltip* enseña `pantalla_N_descripcion` en varias líneas: FancyMenu sustituye las variables antes de partir el texto en líneas. Un menú puede darle a la pantalla otro texto en lugar de la descripción, en el `custom_data` del objeto con la clave `warmod_pantalla_texto` (el correo lo usa para mandar el hilo sin partir, y que el libro lo parta a su ancho).

En FancyMenu se leen con `{"placeholder":"getvariable","values":{"name":"pantalla_13_nombre"}}`.

Ojo: `getvariable` devuelve `0` si la variable está vacía o no existe. Para esconder un elemento cuando su casilla está vacía, usa el requisito *Is Variable Value* con `pantalla_13_objeto:` en modo «no».

## 4. Lo que pueden hacer los botones

Acción *Send Message* con uno de estos comandos:

| Comando | Qué hace |
|---|---|
| `/pantalla clic N` | Clic izquierdo en la casilla N, como en el cofre |
| `/pantalla clic N derecho` | Clic derecho |
| `/pantalla clic N shift` | Shift + clic |
| `/pantalla texto <texto>` | En un cuadro de texto (los de renombrar), escribe ese texto. Luego confirma con `/pantalla clic 2`. En el correo de la compañía, contesta en el hilo abierto |
| `/pantalla buscar [texto]` | Lo escrito en el buscador de la pantalla (vacío para quitar el filtro). No hace falta ponerlo en un botón: ver abajo |
| `/pantalla cerrar` | Cierra el menú |

Para un cuadro de texto, usa un *Input Field* de FancyMenu que guarde en una variable, y un botón con dos acciones: `/pantalla texto {"placeholder":"getvariable","values":{"name":"mi_texto"}}` y `/pantalla clic 2`.

Un *Input Field* ligado a la variable `pantalla_buscar` busca mientras se escribe: cuando se deja de teclear un momento, warMod manda lo escrito con `/pantalla buscar`. Así se puede borrar la búsqueda (un botón no podría: con el cuadro vacío, `getvariable` da «0»). Pon en la acción de abrir la pantalla `set_variable` `pantalla_buscar:` para que empiece vacío, como el menú.

Enter dentro de un *Input Field* pulsa el botón visible que manda esa variable con `/pantalla texto`, como si se pulsara a mano. Si ese botón está escondido (por ejemplo, porque el cuadro está vacío), Enter no hace nada.

Para que un *Text* con *scroll* se pueda mover con la rueda, tiene que ser *interactable*. Cuando cambia la descripción de una casilla que enseña, vuelve arriba solo. Un *Text* sin *scroll* no recorta a su caja; uno con *scroll* sí, así que dale alto de sobra o las letras con rabito se cortan. Evita la negrita (`§l`): FancyMenu mide mal sus espacios y las letras se montan.

ESC cierra el menú entero (desde warMod 0.3.5; antes, FancyMenu volvía al cofre de detrás y había que poner `allow_esc = false` y un botón con `/pantalla cerrar`).

## Qué no se puede sustituir así

- **Menús donde se meten o sacan objetos:** el depósito de protección de la nación, `bounty:DepositMenu`, `bounty:RewardsMenu`, el almacén del nexo, el botín de hiddenspoils y los cofres de verdad. FancyMenu no puede arrastrar objetos. Déjalos como cofre; si quieres, decóralos con un *layout* de FancyMenu sobre `ContainerScreen`.
- **Pantallas que ya son de cliente**, como el árbol de habilidades o el yunque de forja. No hace falta nada de esto: FancyMenu las personaliza directamente, desde su menú de personalizar pantallas.

Solo ven las pantallas los jugadores que tengan FancyMenu, tu carpeta `config/fancymenu` y warMod en el cliente. Los demás siguen viendo los cofres.

## Pantalla de selección de personajes

Con el mod de personajes, abrir su menú le manda al cliente cada hueco. Para que salga tu pantalla, pon en `fancyMenuScreens`: `"personajes:slots": "character_selector"`.

| Variable | Contenido |
|---|---|
| `personaje_N_estado` | `bloqueado`, `vacio` u `ocupado` |
| `personaje_N_clase` | nombre de la clase con su color |
| `personaje_N_clase_id` | `guerrero`, `mago` o `ingeniero` |
| `personaje_N_nivel` | su nivel (hoy, los puntos de habilidad ganados) |

- **Elemento «Busto de personaje N»** (en *Añadir elemento*): la skin del jugador de pecho para arriba, con lo que llevaba ese personaje, recortada a la caja del elemento. Solo se ve si el hueco está ocupado; en el editor sale sin nada puesto para poder colocarlo.
- **Botones:** `/personaje nuevo N` va a elegir clase para un hueco libre; `/personaje usar N` entra con ese personaje.

## Dibujos (`config/fancymenu/assets`)

Van en carpetas, una por pantalla, y las rutas de los layouts llevan la carpeta:

| Carpeta | Qué hay |
|---|---|
| `libro/general/` | lo que comparten los apartados del libro: fondo, velo, flechas, filas elegida y de pasar el ratón, panel de confirmación |
| `libro/pestanas/` y `libro/pestanas/etiquetas/` | las pestañas (`<nombre>_page.png` y sus `_hover`, `_select` y `_off`) y los rótulos que salen al pasar el ratón |
| `libro/campamento/`, `libro/correo/`, `libro/miembros/`, `libro/roles/`, `libro/personalizacion/` | lo de cada apartado. Los iconos de los permisos van en `libro/roles/iconos/`, y las muestras y los tintes de color en `libro/personalizacion/muestras/` y `tintes/` |
| `clases/` | la pantalla de clases (`hola_layout.txt`) |
| `personajes/` | el selector de personajes |
| `comun/` | lo que usan dos pantallas: los marcos `weapon_frame*` (clases y roles) y `hjikh.png` / `jhjok.png` (clases y personajes) |

Un dibujo nuevo va en la carpeta de su pantalla, y en el layout con esa ruta: `[source:local]/config/fancymenu/assets/libro/roles/mi_dibujo.png`.

## Libro de la compañía

Con `"warmod:compania/libro/*": "company_menu"` en `fancyMenuScreens`, el menú de la compañía se abre como un libro por el apartado de campamento; cada apartado es una clave `warmod:compania/libro/…` y todos llevan las pestañas en las casillas 8, 17, 26, 35 y 44. Al abrir el libro, cambiar de apartado o abrir una conversación suena el pasar página. Sin esa línea, la portada sigue siendo la de siempre. Sin FancyMenu, la misma página se ve como un cofre y se usa igual.

| Casilla | Qué es | Objeto (para los requisitos) |
|---|---|---|
| 10, 11, 12, 19, 20, 21, 28, 29, 30 | los nueve hilos de la página, lo último primero | `writable_book` con algo sin leer, `book` leído, `written_book` el abierto |
| 24 | el hilo abierto: el nombre es quién participa, y la descripción son los mensajes, del más nuevo al más viejo, sin partir (el libro los parte a su ancho) | `written_book`, o `map` si no hay ninguno abierto |
| 32 | Responder: con un hilo abierto, o escribiendo una carta nueva | `feather` |
| 37 | Escribir una carta nueva; mientras se elige o se escribe, Cancelar | `paper`, o `barrier` para cancelar |
| 18 | modo de la hoja: con brújula, se está eligiendo a quién escribir | `compass` |
| 4, 5, 6 | eligiendo: naciones, compañías, jugadores | `map` el elegido, `paper` los demás |
| 13, 14, 15, 16, 22, 23, 24, 25 | eligiendo: los ocho de la página, por orden alfabético | cabeza o estandarte |
| 40 / 42 | eligiendo: página anterior / siguiente de la lista | `arrow` |
| — | eligiendo: el buscador de abajo filtra la lista por el nombre, sin mayúsculas ni tildes; si no queda nadie, la casilla 13 es una barrera «Nadie coincide» | `barrier` |
| 45 / 43 | página anterior / siguiente | `arrow` |
| 46 … 52 | un punto por página, centrados; la cantidad es el número de página | `paper`, y `book` la actual |
| 8, 17, 26, 35, 44 | pestañas: campamento, contratos, correo, miembros, personalización | cristal gris si el rol no puede abrirla |
| 53 | pestaña del almacén del nexo: abre el cofre del almacén, no una página del libro. Apagada, con el motivo en la descripción, si el rol no puede usarlo, si no hay nexo plantado o si lo están atacando | `chest`, o `light_gray_dye` |

Salen todos los hilos de la compañía. Abrir uno lo marca como leído. Para contestar sin salir del libro, `/pantalla texto <respuesta>` lo publica en el hilo abierto: el libro lo hace con un *Input Field* ligado a la variable `carta_respuesta` y el botón «Enviar». Escribir abre la lista de destinatarios; al elegir uno, la hoja pasa a «Para: …» y la carta se escribe y se manda igual que una respuesta. En el cofre, elegir destinatario abre el chat con el comando.

**Botones sin permiso**: si el rol no puede hacer lo de un botón, su casilla lleva un tinte gris claro (`light_gray_dye`) con el motivo en la descripción, en vez de no llevar nada. El libro pone encima una copia del botón inactiva (requisito de activo de FancyMenu), con el sprite `<botón>_off.png` y el motivo como tooltip. Pasa con Escribir (37) sin permiso de correo, Plantar o Mover (29 / 31) y Nación (33) en el campamento, y Gestionar roles (29), Cambiar rol (31) y Expulsar (33) en miembros; estos dos también salen apagados con un miembro de rango igual o superior, o con uno mismo. Las pestañas que el rol no puede abrir llegan con el cristal gris y se pintan con `<nombre>_page_off.png`.

**Elemento «Objeto de casilla»** (en *Añadir elemento*): pinta el objeto de una casilla del menú tal cual, con sus datos, así que las cabezas salen con su skin y los estandartes con su dibujo. La casilla es la propiedad `menu_slot` del layout; en el editor sale una cabeza para poder colocarlo.

### Campamento (`warmod:compania/libro/campamento`)

| Casilla | Qué es | Objeto (para los requisitos) |
|---|---|---|
| 4 | el nombre de la compañía, en su color de relleno, con el de borde como contorno (`warmod_contorno`); el elemento «Texto de casilla» lo pinta | un estandarte |
| 13 | el nexo: su `custom_data` lleva el estandarte (`warmod_nexo_estandarte`), y el elemento «Nexo de casilla» lo pinta | `lodestone` |
| 21 | vida del nexo en el nombre («♥ 100/100»; «?» si nadie anda cerca y no está cargado); para la pantalla, la descripción es el porcentaje (para una *Progress Bar*) | `red_dye`, solo con nexo plantado |
| 22 | coordenadas en el nombre («X … Y … Z …»); la dimensión en la descripción | `compass`, solo con nexo |
| 23 | si se puede mover o cuánto falta; sin nexo, cuánto queda para plantarlo | `clock` |
| 29 | plantar el nexo donde estás (sin nexo) | `white_banner` |
| 31 | mover: retirarlo para plantarlo en otro sitio | `barrel`, o `barrier` esperando confirmación |
| 33 | asentarse como nación | `bell`, o `barrier` esperando confirmación |

Mover y asentarse piden confirmar: el primer clic deja la casilla con una barrera y su descripción es el texto del panel de confirmación del libro; un segundo clic en la misma casilla lo hace, y un clic en cualquier otra (el libro usa la 0) lo cancela.

**Elemento «Texto de casilla»** (`warmod_menu_text`): el nombre del objeto de la casilla `menu_slot`, centrado y tan grande como quepa en la caja, en el color RGB que traiga, y con contorno si su `custom_data` lleva `warmod_contorno`.

**Colores de warMod en los textos**: los códigos `§g`, `§h`, `§i`, `§j`, `§p`, `§q` y `§s` pintan del color que dé el menú abierto, en la lista `warmod_colores` del `custom_data` de un objeto (el primero, `§g`; el segundo, `§h`…), y `§t` vuelve al color normal del texto. `§r` no quita estos colores, solo los de Minecraft: para volver al normal hace falta `§t`. El correo los usa para que cada nombre salga del color de relleno de su compañía o nación. Vanilla no los conoce: en un cofre no pintan nada.

**Elemento «Nexo de casilla»** (en *Añadir elemento*): pinta el nexo de la compañía con su estandarte, el de la casilla `menu_slot`. Se balancea un poco de lado a lado y el estandarte ondea como en el mundo.

### Miembros (`warmod:compania/libro/miembros`)

| Casilla | Qué es | Objeto (para los requisitos) |
|---|---|---|
| 13, 14, 15, 16, 22, 23, 24, 25 | los ocho de la página: cabeza y nombre; la descripción de la pantalla es su rol. Eligiendo rol, son los roles que se le pueden dar, con su descripción (`§r` si no tiene) | `player_head`, o el objeto del rol |
| 0 | qué fila está elegida (eligiendo rol, la del rol que lleva ahora): la cantidad es el número de fila | `glowstone_dust` |
| 1 y 2-7 | el elegido: su cabeza (de ahí sale la skin) y lo que lleva (cabeza, pecho, piernas, pies, mano, mano izquierda), del jugador si está conectado o de su ficha si no | `player_head` |
| 10 / 11 / 12 | su nombre / «Clase · Nivel N» / su rol, en el nombre | |
| 18 | eligiendo rol | `name_tag` |
| 29 | gestionar roles: el apartado de roles del libro (o, sin libro, la lista de siempre) | `writable_book` |
| 31 | cambiar rol; eligiendo rol, volver | `name_tag`, o `arrow` |
| 33 | expulsar; `barrier` esperando confirmación, con el texto del panel en la descripción. Cancela un clic en la 36 | `iron_door` o `barrier` |
| 40 / 42 | página anterior / siguiente | `arrow` |

**Elemento «Jugador de casilla»** (`warmod_menu_player`): un jugador de cuerpo entero; la cabeza de la casilla `menu_slot` dice quién es y las seis siguientes qué lleva. La cabeza sigue al ratón.

### Roles (`warmod:compania/libro/roles`)

Se llega con «Gestionar roles» desde los miembros. A la derecha, los roles de arriba abajo, que es la jerarquía; a la izquierda, el editor del rol elegido. El editor trabaja sobre un borrador: nombre, color, permisos y descripción cambian el borrador, y solo «Guardar» los pasa al rol. «Crear rol» abre el borrador de uno nuevo, que no existe hasta que se guarda («Descartar» lo tira). Solo se toca lo que está por debajo del rol propio: el líder y los de encima se ven con todo apagado.

| Casilla | Qué es | Objeto (para los requisitos) |
|---|---|---|
| 36 … 43 | los ocho roles de la página: el objeto del rol, con el nombre en su color. Los que se pueden mover llevan `warmod_arrastrable` en el `custom_data` | el objeto del rol |
| 0 | qué fila está elegida: la cantidad es el número de fila | `glowstone_dust` |
| 45 / 47 | página anterior / siguiente | `arrow` |
| 46 | crear rol | `writable_book`, o `light_gray_dye` sin permiso |
| 4 | qué hay en la hoja izquierda: un rol, uno nuevo, o nada (cristal) | `writable_book` o `book` |
| 1 | el nombre del borrador, en su color; da la variable `pantalla_texto_rolnombre` | `name_tag` |
| 2 | el color del borrador: el nombre es el hexadecimal y va en ese color; da la variable `pantalla_texto_rolcolor`. Un clic abre o cierra el selector de color | `white_dye` |
| 3 | «Puesto N de M · K lo llevan», en el nombre | `paper` |
| 5 | eligiendo el color | `brush` |
| 6 | el rol no se puede tocar; el nombre dice por qué | `iron_bars` |
| 9-13 / 18-25 | los permisos del día a día y los de administración, en el orden del catálogo. Cantidad 2 si el borrador lo tiene y 1 si no; un clic lo cambia | un objeto por permiso |
| 27 | la descripción del borrador; da la variable `pantalla_texto_roldesc` | `paper` |
| 30 | guardar | `lime_dye`, o `light_gray_dye` sin cambios o sin poder |
| 32 | eliminar (descartar si es nuevo); `barrier` esperando confirmación, con el texto del panel en la descripción. Cancela la 48 | `red_dye`, `barrier` o `light_gray_dye` |

Lo que se escribe llega con `/pantalla texto rolnombre …`, `roldesc …` y `rolcolor …`. Los cuadros ligados a `pantalla_texto_<palabra>` lo mandan al dejarlos, y también justo antes de cualquier clic en la pantalla, para que «Guardar» nunca llegue antes que lo escrito. Vaciar un cuadro también se manda. La rueda de color, si su variable es una `pantalla_texto_…`, manda el color al soltarla.

Cada permiso tiene su icono: si existe su dibujo en `config/fancymenu/assets/libro/roles/iconos/`, el libro lo pinta a su tamaño (un píxel del dibujo, uno de pantalla; los de 25×21 caben justos) y centrado en el marco; si no, pinta el objeto de la casilla. Los dibujos son `mail_permission_icon.png`, `customization_permission_icon.png`, `invitations_permission_icon.png`, `contract_permission_icon.png` y `banner_permission_icon.png` para el correo, la personalización, las invitaciones, los contratos y mover el nexo, y `permiso_<id>.png` para los demás (por ejemplo `permiso_members_view.png`). Para que tome el tamaño de un dibujo nuevo, hay que volver a generar el layout. Los marcos son los de las armas de la pantalla de clases: `weapon_frame.png` apagado, `weapon_frame_selected.png` encendido y `weapon_frame_hover.png` al pasar el ratón. Los ids son `members_view`, `build`, `containers`, `storage` (día a día) y `members_manage`, `invites`, `roles`, `customize`, `mail`, `contracts`, `nexus`, `company` (administración).

**Elemento «Lista que se arrastra»** (`warmod_drag_list`): va encima de las filas de una lista, cada una una casilla (`menu_slots`, de arriba abajo, separadas por comas). Un clic manda `/pantalla clic <casilla>`; arrastrar una fila que lleve `warmod_arrastrable` y soltarla en otro hueco manda `/pantalla texto mover <fila> <hueco>`, contados desde arriba de la página. Pinta `hover_texture` en la fila de debajo del ratón, `grip_texture` o `lock_texture` a la derecha de cada fila, y la fila arrastrada sobre `ghost_texture` por encima de todo, con una raya de `line_color` donde caerá. Va en el layout antes que los iconos y nombres de las filas, para que el resaltado quede debajo.

**Elemento «Color de casilla»** (`warmod_menu_color`): un cuadro lleno del color del nombre del objeto de `menu_slot`.

El **texto de casilla** (`warmod_menu_text`) admite ahora `text_align = left`, `text_scale` (tamaño fijo; lo que no quepa acaba en «…») y `text_shadow`.

Los roles pueden tener ahora un color exacto (`rgb`), que se elige con la rueda; donde solo caben los 16 colores del chat sale el más parecido.

### Personalización (`warmod:compania/libro/personalizacion`)

| Casilla | Qué es | Objeto (para los requisitos) |
|---|---|---|
| 1 | el nombre; da la variable `pantalla_texto_nombre` | `name_tag` |
| 2 | el color de relleno de ahora en hexadecimal; da la variable `color_elegido` | `paper` |
| 13 | el estandarte (o el borrador, al editar), para el elemento «Nexo de casilla» | |
| 31 | editar estandarte (solo con permiso de personalizar) | `loom` |

`/pantalla texto nombre <texto>` cambia el nombre, y `/pantalla texto relleno <hex>` o `borde <hex>` los colores.

**Editor de estandarte** (con un telar en la casilla 9): tintes en 0-7 y 36-43, el elegido en la 10; dibujos en 18-25 y 27-30 (cada uno ya pintado del color elegido), con páginas en 31 y 32; «fondo de este color» en la 34; las capas en 45-50 (clic para quitarla); guardar 51, cancelar 52, quitar la última 14. Hasta 6 capas.

**Variables desde el servidor**: un objeto con `warmod_variable` en su `custom_data` le da su nombre a esa variable de FancyMenu cuando cambia (no mientras se está escribiendo en su cuadro). **Cuadros que confirman al dejarlos**: un *Input Field* ligado a `pantalla_texto_<palabra>` manda `/pantalla texto <palabra> <texto>` al salir de él o con Enter, si ha cambiado.

**Elemento «Rueda de color»** (`warmod_color_picker`): un cuadrado de saturación y brillo y una barra de tono que se arrastran, y una franja con el color. Guarda el hexadecimal (`FF8800`) en la variable `picker_variable`, y se pone en el color de esa variable si cambia por otro lado.

Contratos lleva, de momento, a su menú de cofre de siempre, y su botón de volver regresa al libro.

**Pestañas**: cada una usa `<nombre>_page_hover.png` al pasar el ratón y `<nombre>_page_select.png` cuando su apartado (`warmod:compania/libro/<nombre>`) es el abierto, con el mismo lienzo que `<nombre>_page.png`. El layout comprueba si esos ficheros existen (requisito *File Exists*), así que basta con ponerlos en `config/fancymenu/assets/libro/pestanas/`: si falta alguno, se queda la normal. Al pasar el ratón, cada pestaña enseña su nombre en una etiqueta (`libro/pestanas/etiquetas/libro_etiqueta_<nombre>.png`) a su derecha, del ancho del nombre y en el color de la pestaña.
