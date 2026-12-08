package com.warmod.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.warmod.WarMod;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Configuración única del mod (config/warmod.json). Reúne lo que antes estaban en dos ficheros
 * separados: los ajustes de warMod (idioma, ruta web de Dynmap) y los del calendario que venía de
 * SkipNight. Los campos son públicos y se leen/escriben por reflexión con Gson, así que añadir uno
 * nuevo aquí basta para que aparezca en el JSON; los que ya existan en el fichero del usuario se
 * conservan y los que falten se rellenan con el valor por defecto al guardar.
 *
 * <p>La mecánica de saltar la noche de SkipNight no se ha portado, así que sus ajustes
 * (enableSleepSkip, showSleepProgress, nightSkipDelayTicks, preventPhantomsOnSleep y sus mensajes)
 * ya no existen.
 */
public final class WarModConfig {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   public static final String DEFAULT_LANGUAGE = "en_us";
   private static final String LEGACY_MSG_NEW_YEAR = "§d🎆 ¡Comienza el año %d!";
   public static final String DEFAULT_DYNMAP_WEB_PATH = "dynmap/web";

   // --- warMod ---
   public String language = DEFAULT_LANGUAGE;
   public String dynmapWebPath = DEFAULT_DYNMAP_WEB_PATH;

   // --- calendario ---
   public boolean enableCalendar = true;
   public boolean announceNewDay = true;
   /** Longitud del año cuando Serene Seasons no está instalado (calendario propio de respaldo). */
   public int fallbackYearLengthDays = 96;
   /**
    * Mantiene el ciclo de Serene Seasons pegado a la fecha del calendario.
    *
    * <p><b>Desactivado por defecto, y con motivo.</b> Al fijar el ciclo cada tick, el servidor movía
    * la posición de la estación a un ritmo distinto del que el cliente extrapola por su cuenta entre
    * sincronizaciones, así que los colores daban tirones y los chunks se repintaban a destiempo. Con
    * esto apagado, Serene Seasons avanza como siempre y los colores se comportan igual que antes de
    * separar el calendario del ciclo.
    *
    * <p>El precio de tenerlo apagado es que, como la fecha ahora va a 365 días y el ciclo a
    * 12 × subSeasonDuration, los dos se separan poco a poco. Para que no pase, lo que hay que ajustar
    * es la config de Serene Seasons para que su ciclo dure un año, no forzarlo desde aquí.
    */
   public boolean alignSeasonToCalendar = false;
   public boolean enableDynmapSeasonWidget = true;
   public boolean enableBookSignatures = true;
   public String msgNewDay = "§6📅 %s §7— §a%s §7(%s)";
   /**
    * El aviso de año nuevo ({@code %d} es el año). Vacío, sale el texto del idioma del servidor
    * ({@code warmod.calendar.new_year} en los ficheros de idioma).
    */
   public String msgNewYear = "";

   // --- clases ---
   /** El sistema de clases entero. Apagarlo deja el mod exactamente como estaba antes de añadirlo. */
   public boolean enableClasses = true;
   /**
    * Si warMod abre él mismo el menú de elegir clase.
    *
    * <p>Se pone en false cuando la clase la elige otro mod —el de personajes—: entonces warMod sigue
    * llevando las clases, los atributos y los árboles, pero no le saca el menú a nadie ni le insiste
    * al que todavía no tiene clase.
    */
   public boolean enableClassSelection = true;
   /**
    * Datos de jugador (attachments de NeoForge, por id) que son <b>conocimiento del personaje</b>: se
    * guardan con cada personaje y se pierden con él. Los hechizos aprendidos de Iron's Spellbooks y
    * las habilidades de Epic Fight van aparte, por su API, y no hace falta ponerlos aquí. Por defecto,
    * los patrones de joyería aprendidos de Iron's Gems 'n Jewelry.
    */
   public java.util.List<String> characterKnowledgeAttachments = new java.util.ArrayList<>(
      java.util.List.of("irons_jewelry:jewelcrafting_data"));
   /**
    * Qué namespaces reserva el ingeniero para fabricar.
    *
    * <p>Vacío —que es lo normal— significa <b>deducirlo solo</b>: Create más todo mod que dependa de
    * él, leído del grafo de dependencias al arrancar (ver {@code CreateFamily}). Rellenarlo desactiva
    * esa detección y usa exactamente lo que ponga aquí, que es la salida para un addon que no declare
    * a Create o para acotar la restricción a unos pocos mods.
    */
   public java.util.List<String> engineerCraftNamespaces = new java.util.ArrayList<>();
   /**
    * Mods que la detección automática metería en la familia de Create y no deben entrar. Sirve para
    * sacar un addon concreto —por ejemplo {@code createfood}, si su comida debe poder cocinarla
    * cualquiera— sin tener que escribir la lista entera en {@link #engineerCraftNamespaces}.
    */
   public java.util.List<String> engineerCraftExclude = new java.util.ArrayList<>();
   /**
    * Namespaces que, además de ser del ingeniero, piden haber comprado el árbol del <b>mago</b>: solo un
    * ingeniero con ese árbol puede fabricarlos, usar sus objetos y tocar sus bloques. Se suma a la
    * etiqueta {@code warmod:ingeniero_arbol_mago} (y su {@code _blocks}), que va objeto a objeto.
    */
   public java.util.List<String> engineerMageTreeNamespaces = new java.util.ArrayList<>(
      java.util.List.of("create_enchantment_industry"));
   /**
    * Lo mismo con el árbol del <b>guerrero</b>. La parte de Create de la forja va por etiqueta
    * ({@code warmod:ingeniero_arbol_guerrero}), porque el resto de la forja es de todos.
    */
   public java.util.List<String> engineerWarriorTreeNamespaces = new java.util.ArrayList<>();
   /**
    * Cuántos hechizos de nivel 1 lleva ya inscritos el Ironbound Tome con el que arranca el mago.
    *
    * <p>Se sortean entre los hechizos <b>comunes</b> a nivel 1 —lo que el propio Iron's Spellbooks
    * considera material de salida— y sin repetir. El tomo tiene seis huecos, así que por encima de
    * seis sobra. A 0 se entrega el libro vacío.
    */
   public int mageStartingSpells = 2;
   /**
    * Entre cuántos hechizos elige el mago los suyos al escoger clase (ver {@code mageStartingSpells}).
    *
    * <p>Salen de la misma lista que el sorteo —comunes a nivel 1— y son siempre los mismos para el mismo
    * jugador en el mismo mundo: la semilla es su UUID y la del mundo, así que salir y volver a entrar no
    * da otra tirada. Seis es lo que cabe en la pantalla de FancyMenu.
    */
   public int mageSpellOffer = 6;
   /**
    * Nombre de la pantalla de FancyMenu que sustituye a la página de elegir clase (la «custom GUI» de
    * FancyMenu, por ejemplo {@code "hola"}). Vacío para no usarla.
    *
    * <p>La abre el cliente cuando el servidor se lo pide (ver {@code CharacterApi.openClassScreen}). Un
    * cliente sin FancyMenu, o sin una pantalla con ese nombre, no hace nada y se queda con el cofre.
    */
   public String classScreenFancyMenuGui = "";
   /**
    * Qué pantalla de FancyMenu sustituye a cada menú, por su clave: {@code "warmod:nacion/MainScreen":
    * "nacion"}. Una clave acabada en {@code *} vale para todas las que empiecen igual
    * ({@code "warmod:nacion/*"}). Para ver la clave de un menú: {@code /pantalla claves} y abrirlo.
    *
    * <p>Los menús que no salen aquí siguen siendo cofres. Ver {@code com.warmod.fancymenu.MenuMirror}.
    */
   public java.util.Map<String, String> fancyMenuScreens = new java.util.LinkedHashMap<>();
   /**
    * El libro de la compañía lo pinta el propio warMod, sin FancyMenu ni ningún archivo de diseño, a
    * quien tenga un cliente que sepa hacerlo. Con {@code false} manda lo que diga
    * {@code fancyMenuScreens}, como antes.
    */
   public boolean nativeBook = true;
   /**
    * La pantalla de elegir clase la pinta el propio warMod, sin FancyMenu, a quien tenga un cliente que
    * sepa hacerlo. Con {@code false} se usa la de {@code classScreenFancyMenuGui}, si hay, o el cofre.
    */
   public boolean nativeClassScreen = true;

   // --- árboles de habilidades ---
   /**
    * Los árboles de habilidades del guerrero y del mago. Necesitan {@link #enableClasses}: el árbol de
    * cada jugador es el de su clase. Las habilidades en sí están en
    * {@code data/warmod/warmod_skill_trees/*.json} y se pueden cambiar con un datapack.
    */
   public boolean enableSkillTrees = true;
   /**
    * Puntos que cuesta abrir el árbol de otra clase. Se abre con su raíz desbloqueada y lo que esta da
    * (las habilidades de arma del guerrero o las mesas del mago); sale de la misma bolsa de puntos.
    */
   public int skillOtherTreeCost = 3;
   /** Puntos con los que empieza todo el mundo. Con uno se elige la primera habilidad del árbol. */
   public int skillStartingPoints = 1;
   /**
    * Un punto más cada tantos niveles de experiencia. Cuenta el nivel más alto alcanzado, no el actual,
    * así que morir no quita puntos. A 0 solo se ganan con {@code /habilidades puntos}.
    */
   public int skillPointEveryLevels = 5;
   /** Daño extra con armas de fuerza ({@code warmod:armas_fuerza}) por cada punto de fuerza: 0.05 es +5 %. */
   public double skillStrengthDamagePerPoint = 0.05;
   /** Lo mismo con las armas de destreza ({@code warmod:armas_destreza}). */
   public double skillDexterityDamagePerPoint = 0.05;
   /**
    * Daño recibido de menos por cada punto de resistencia: 0.03 es −3 %.
    *
    * <p>Se multiplica con la armadura y con Protección, y eso no lo hace pequeño: una reducción que
    * multiplica sube la vida efectiva en {@code 1/(1-r)} pase lo que pase en las capas de antes, así que
    * un −30 % es un +43 % de aguante con cualquier equipo.
    *
    * <p>Está calibrado al tope de nivel: con veinte puntos, la rama de resistencia llega a diez puntos
    * de la estadística, que a 0.03 son exactamente el {@link #skillResistanceMax}. Así el tope no es un
    * muro que se choca a media rama, es el premio de especializarse en ella.
    */
   public double skillResistancePerPoint = 0.03;
   /**
    * Tope de la reducción por resistencia, para que nadie llegue a ser inmortal. 0.3 es −30 %.
    *
    * <p>Lo pone un jefe de Cataclysm: están topados a 20-25 de daño por golpe y a 12-20 por segundo, y
    * un guerrero con netherita y Protección IV ya solo recibe el 14 % de eso. Reducirlo otra mitad
    * dejaba al Netherite Monstrosity sin poder matar a nadie.
    */
   public double skillResistanceMax = 0.3;
   /** Stamina máxima extra por punto. */
   public double skillStaminaPerPoint = 5.0;
   /** Vida máxima extra por punto, en medios corazones: 1.0 es medio corazón. */
   public double skillHealthPerPoint = 1.0;
   /**
    * Recuperación de stamina más rápida por punto: 0.05 es +5 %.
    *
    * <p>Multiplica la regeneración que lleva warMod ({@link #epicFightStaminaRegenPerSecond}), igual que
    * hace el descanso de hoguera, así que necesita {@link #epicFightCustomStaminaRegen}.
    */
   public double skillStaminaRegenPerPoint = 0.05;
   /** Tope de la recuperación extra: 1.0 es el doble de rápida. */
   public double skillStaminaRegenMax = 1.0;
   /** Maná máximo extra por punto. */
   public double skillManaPerPoint = 20.0;
   /** Regeneración de maná extra por punto de carisma: 0.05 es +5 %. */
   public double skillCharismaPerPoint = 0.05;
   /** Poder de una escuela extra por punto: 0.05 es +5 % de daño a los hechizos de esa escuela. */
   public double skillSpellPowerPerPoint = 0.05;

   // --- combate entre jugadores ---
   /**
    * Segundos que dura la marca de combate tras un golpe entre jugadores. Desconectarse marcado mata
    * al personaje. 0 la desactiva.
    */
   public int combatTagSeconds = 20;

   // --- protección de territorio ---
   /**
    * El apartado de protección de las naciones: el depósito que se paga para que nadie de fuera pueda
    * tocar bloques en su territorio, y su botón en el menú. Apagado, el territorio de una nación no
    * protege nada y el depósito que hubiera ni se gasta ni se pierde. Los campamentos y las naves de
    * las compañías se protegen igual, porque eso lo da el nexo.
    */
   public boolean territoryProtection = true;

   // --- naciones nuevas ---
   /** Días de reloj (no jugados) en que a una nación recién fundada no se le puede declarar la guerra ni puede declararla. */
   public double nationWarGraceDays = 7.0;
   /**
    * Protección de territorio gratis al fundar, en días para un solo chunk. Con más chunks dura menos
    * en proporción: una nación que nace de una compañía (9 chunks) tiene esto entre nueve.
    */
   public double nationStarterProtectionDays = 7.0;

   // --- compañías de mercenarios ---
   /** Días sin que nadie de una compañía se conecte antes de que se disuelva sola. */
   public int companyInactivityDays = 14;
   /** Vida del nexo. Se lee al registrar la entidad: cambiarla pide reiniciar. */
   public double nexusHealth = 500.0;
   /** Horas para volver a plantar el nexo tras retirarlo a propósito, antes de que la compañía se disuelva. */
   public double nexusRelocateHours = 48.0;
   /** Horas para volver a plantarlo si se lo han roto. */
   public double nexusDestroyedHours = 96.0;
   /** Horas que pasan desde que se planta hasta que se puede volver a mover. */
   public double nexusMoveCooldownHours = 48.0;
   /** Como mucho un aviso de «están atacando el nexo» cada tantos segundos por compañía. */
   public int nexusAlertSeconds = 30;
   /**
    * Segundos sin golpes que tiene que pasar el nexo para que su almacén se vuelva a abrir. Un golpe
    * cierra el almacén a quien lo tenga abierto: desde el menú se abre desde cualquier sitio, y si no,
    * se vaciaría en pleno asalto.
    */
   public int nexusStorageAttackLockSeconds = 30;
   /** Segundos que el nexo puede estar encerrado, sin salida al exterior, antes de que su campamento o nave pierdan la protección. */
   public int nexusEnclosedGraceSeconds = 30;

   // --- correo ---
   /** Días que se guarda un mensaje desde que lo vieron todos sus destinatarios. */
   public double mailSeenDays = 7.0;
   /** Días que se guarda como mucho un mensaje que nadie lee. 0 para guardarlo hasta que se lea. */
   public double mailMaxAgeDays = 60.0;

   // --- contratos ---
   /** Días que se espera a una permanencia sin fondos antes de darla por terminada. */
   public double contractGraceDays = 3.0;
   /** Días que se guardan los contratos ya cerrados, para consultarlos. */
   public double contractHistoryDays = 30.0;

   // --- armadura cosmética (Epic Knights) ---
   /**
    * Marca en el tooltip la armadura que no protege.
    *
    * <p>Esas piezas se llevan puestas como cualquier otra y se dejaron sin defensa a propósito: son
    * solo el aspecto. Sin una línea que lo diga, un jugador que se ponga el peto gótico creyendo que
    * le protege se entera cuando le matan, así que el aviso no es decorativo.
    *
    * <p>Qué piezas son sale de {@code warmod:armadura_cosmetica}, no de una lista aquí: el servidor
    * puede sumar las suyas sin recompilar.
    */
   public boolean cosmeticArmourTooltip = true;

   // --- Epic Fight ---
   /**
    * Lo que cuesta de stamina cada golpe, por categoría de arma de Epic Fight.
    *
    * <p>Sustituye a Stamina Interactions Reworked, que se retiró: de lo suyo solo interesaban esto y el
    * descanso de hoguera, y sus otras dos mitades —la penalización al llegar a cero y la postura de
    * «cansado»— no se podían apagar.
    *
    * <p>Las categorías son las de Epic Fight y admiten las que añadan otros mods. Las que no aparezcan
    * aquí no cuestan nada: por eso no están {@code fist}, {@code shield} ni {@code not_weapon}.
    * Vaciar el mapa deja los golpes gratis.
    */
   public java.util.Map<String, Double> epicFightWeaponStaminaCosts = new java.util.LinkedHashMap<>(java.util.Map.of(
      "sword", 2.5, "axe", 3.5, "spear", 3.0, "greatsword", 4.0, "dagger", 1.2,
      "uchigatana", 3.2, "tachi", 3.5, "longsword", 3.0, "trident", 3.5, "hoe", 1.5
   ));

   /**
    * La regeneración de stamina la lleva warMod en vez de Epic Fight.
    *
    * <p>Al encenderlo se pone a cero el atributo {@code epicfight:stamina_regen}, porque su código
    * comprueba {@code if (regen > 0)} antes de regenerar y así se aparta solo. Sin eso habría dos
    * regeneraciones sumándose a espaldas la una de la otra.
    */
   public boolean epicFightCustomStaminaRegen = true;
   /** Stamina por segundo, una vez pasado el retraso. */
   public double epicFightStaminaRegenPerSecond = 6.0;
   /** Cuánto hay que estar sin gastar antes de empezar a recuperar, en ticks. */
   public int epicFightStaminaRegenDelayTicks = 40;

   /** Descansar agachado diez segundos junto a una hoguera encendida da tres minutos de buff. */
   public boolean epicFightCampfireRest = true;
   /** Cuánta stamina máxima de más da el descanso. */
   public double epicFightCampfireBonusStamina = 20.0;
   /** Por cuánto multiplica el descanso la regeneración. Solo si la lleva warMod. */
   public double epicFightCampfireRegenMultiplier = 1.5;

   /** La stamina sobrevive a cerrar sesión en vez de volver al máximo al entrar. */
   public boolean epicFightPersistStamina = true;

   /**
    * El modo de combate de Epic Fight se enciende solo al empuñar un arma cuerpo a cuerpo y se apaga
    * al guardarla, en vez de alternarse con una tecla.
    *
    * <p>De paso deja la tecla sin efecto: esto se aplica al final de cada tick de cliente, así que
    * una pulsación se deshace antes de dibujar nada. No hay que desmapear nada.
    */
   public boolean epicFightAutoBattleMode = true;
   /**
    * Qué categorías de arma de Epic Fight encienden el modo de combate.
    *
    * <p>Va por categoría y no por id, así entra cualquier arma de cualquier mod que declare la suya.
    * Pico, pala y azada tienen categoría pero no están aquí: son herramientas.
    */
   public java.util.Set<String> epicFightBattleModeCategories = new java.util.LinkedHashSet<>(java.util.List.of(
      "sword", "axe", "spear", "greatsword", "dagger", "uchigatana", "tachi", "longsword", "trident"
   ));

   /**
    * Solo el guerrero puede usar las habilidades especiales de arma de Epic Fight.
    *
    * <p>Se corta al lanzarlas y no al aprenderlas, porque un arma puede traer la suya de fábrica: con
    * prohibir solo el libro de habilidades se colarían igual.
    */
   public boolean epicFightWarriorOnlyWeaponSkills = true;

   /**
    * Al cambiar de clase se le borran al jugador las habilidades de Epic Fight, equipadas y
    * aprendidas.
    *
    * <p>Va encendido porque el libro de habilidades es del guerrero: quien deja de serlo no puede
    * volver a abrirlo, así que lo aprendido se le quedaría puesto para siempre.
    */
   public boolean epicFightResetSkillsOnClassChange = true;

   /**
    * Hace cumplir {@code maxPassiveSkills} en el servidor.
    *
    * <p>Hace falta porque Epic Fight <b>solo comprueba esa regla en una de las tres vías</b> por las
    * que su pantalla equipa una pasiva, y el servidor acepta el paquete sin validar: sin esto se puede
    * dejar la regla en 3 y llenar igualmente los dieciséis huecos.
    */
   public boolean epicFightEnforcePassiveLimit = true;

   /**
    * Las habilidades de Epic Fight solo se consiguen en el árbol del guerrero: los libros de habilidad
    * dejan de salir en cofres y de soltarlos los monstruos, y los que ya hubiera no se pueden usar.
    */
   public boolean epicFightSkillsOnlyFromTree = true;

   /**
    * Las pasivas de Epic Fight no dan estadísticas por llevarlas equipadas: se quedan en su habilidad.
    *
    * <p>De fábrica varias regalan vida o stamina (Endurance +2 de vida y +4 de stamina, Berserker +6 de
    * stamina, Adaptive Skin +6 de vida…), y eso se solapa con lo que dan los árboles de habilidades.
    */
   public boolean epicFightPassivesNoBonusStats = true;

   /**
    * Reglas de juego de Epic Fight que warMod fija al arrancar el servidor.
    *
    * <p>Existe porque varias cosas de ese mod <b>no son opciones de config, son game rules</b>, y eso
    * engaña: {@code epicfight-common.toml} tiene entradas con esos mismos nombres, pero solo son el
    * valor con el que nace un mundo. Cambiarlas ahí en un mundo que ya existe no hace nada, y no avisa.
    *
    * <p>Las dos que vienen puestas:
    * <ul>
    *   <li>{@code maxPassiveSkills} — cuántos huecos de habilidad pasiva hay.</li>
    *   <li>{@code canSwitchPlayerMode} — si la tecla alterna entre el modo de Epic Fight y el vanilla.
    *       A {@code false} porque el cambio lo lleva {@code BattleModeSwitcher} según el arma. Esa
    *       regla solo la mira el gestor de teclado, así que apaga la tecla sin estorbar al cambio
    *       automático.</li>
    * </ul>
    *
    * <p>Admite cualquier regla, no solo las de Epic Fight. Vaciar el mapa desactiva todo esto.
    */
   public java.util.Map<String, String> epicFightGameRules = new java.util.LinkedHashMap<>(java.util.Map.of(
      "maxPassiveSkills", "3",
      "canSwitchPlayerMode", "false"
   ));

   /**
    * Escupe en el log, cuatro veces por segundo y por jugador, la stamina y a cuánto está el atributo
    * de regeneración de Epic Fight. Es para cuando la stamina no se comporta como dice la config:
    * si ese atributo no sale a 0.00, la que está regenerando es la suya y no la de warMod.
    */
   public boolean epicFightStaminaDebug = false;

   /**
    * Sustituye la barra de stamina de Epic Fight por un medidor circular al estilo de Breath of the
    * Wild: no está mientras esté llena, aparece al gastar y cambia de color al quedarse a cero.
    *
    * <p>Es de cliente: apagarlo en el servidor no se lo quita a nadie, cada jugador tiene el suyo.
    */
   public boolean staminaWheel = true;
   /**
    * Dónde va la rueda, en píxeles de GUI. La X es respecto al centro de la pantalla y la Y se mide
    * <b>hacia arriba desde el borde inferior</b>, que es como se coloca el resto del HUD: así se
    * queda pegada a la barra rápida y no se despega al cambiar de resolución.
    *
    * <p>Por defecto cae en el hueco que queda entre la vida y la comida. Ese hueco mide unos 20
    * píxeles, de ahí que el radio sea 10.
    */
   public int staminaWheelOffsetX = 0;
   public int staminaWheelOffsetY = 40;
   public int staminaWheelRadius = 7;
   /** Lo ancha que es la banda. El agujero del centro es {@code radio - grosor}. */
   public int staminaWheelThickness = 4;
   /**
    * Cuánto aguanta en rojo lo que acabas de gastar antes de empezar a desaparecer, en ticks.
    *
    * <p>Sirve para ver de un vistazo cuánto te ha costado el último golpe, que en una rueda que se
    * vacía deprisa es difícil de seguir. A 0 no se pinta nada rojo.
    */
   public int staminaWheelSpentHoldTicks = 20;


   // --- color de estación en cliente ---
   public boolean gradualSeasonColorRefresh = true;
   public int seasonColorRefreshBatchSize = 12;
   public int seasonColorRefreshIntervalTicks = 5;

   public WarModConfig() {
   }

   public WarModConfig(String language) {
      this.language = language;
   }

   public String language() {
      return this.language;
   }

   public String dynmapWebPath() {
      return this.dynmapWebPath;
   }

   public static WarModConfig load(Path configDir) throws IOException {
      Path file = configDir.resolve("warmod.json");
      WarModConfig config = new WarModConfig();
      if (Files.exists(file)) {
         WarModConfig loaded = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), WarModConfig.class);
         if (loaded != null) {
            config = loaded;
         }
      }

      if (config.language == null || config.language.isBlank()) {
         config.language = DEFAULT_LANGUAGE;
      }

      // Hasta la 0.3.6 el aviso de año nuevo venía escrito en español en la config. Si sigue el de
      // entonces, se vacía para que salga en el idioma del servidor.
      if (config.msgNewYear == null || config.msgNewYear.equals(LEGACY_MSG_NEW_YEAR)) {
         config.msgNewYear = "";
      }

      if (config.dynmapWebPath == null || config.dynmapWebPath.isBlank()) {
         config.dynmapWebPath = DEFAULT_DYNMAP_WEB_PATH;
      }

      config.file = file;
      config.save(file);
      return config;
   }

   /** Dónde se cargó, para poder reescribirla sin que quien la toca tenga que saberlo. */
   private transient Path file;

   /** Reescribe el fichero con los valores actuales. Lo usa el comando que mueve la rueda. */
   public void saveInPlace() {
      if (this.file == null) {
         return;
      }

      try {
         this.save(this.file);
      } catch (IOException e) {
         WarMod.LOGGER.error("No se pudo guardar la config", e);
      }
   }

   private void save(Path file) throws IOException {
      Files.createDirectories(file.getParent());
      Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
   }
}
