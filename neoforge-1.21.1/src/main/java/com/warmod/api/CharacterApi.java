package com.warmod.api;

import com.warmod.WarMod;
import com.warmod.classes.ClassAttributes;
import com.warmod.classes.ClassManager;
import com.warmod.classes.ClassStore;
import com.warmod.classes.PlayerClass;
import com.warmod.skills.SkillManager;
import com.warmod.skills.SkillStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/**
 * Lo que warMod le ofrece al mod de personajes: guardar, restaurar y borrar lo que un jugador lleva
 * hecho —su clase, su árbol de habilidades y lo que sabe ({@link CharacterKnowledge})— y avisar cuando gana un punto.
 *
 * <p>Existe porque los personajes viven en otro mod pero la clase y los árboles se quedan aquí: están
 * soldados a los atributos, a Epic Fight, a la barra de maná y a media docena de mixins, y sacarlos
 * sería partir warMod en dos. Así el otro mod guarda por cada slot un bloque de datos que no
 * necesita entender, y warMod sigue siendo el único que sabe qué hay dentro.
 */
public final class CharacterApi {
   private static final String CLASS_KEY = "warmod_class";
   private static final String SKILLS_KEY = "warmod_skills";
   private static final String KNOWLEDGE_KEY = "warmod_knowledge";

   private static final List<Consumer<ServerPlayer>> POINT_LISTENERS = new ArrayList<>();
   private static final Map<UUID, Integer> LAST_POINTS = new HashMap<>();
   private static volatile ClassChoiceHandler classChoiceHandler;

   /**
    * Quien se encarga de una elección hecha con {@code /clase elegir} cuando la clase no la da warMod
    * directamente: el mod de personajes, que la usa para crear el personaje en el hueco que se estaba
    * eligiendo.
    */
   @FunctionalInterface
   public interface ClassChoiceHandler {
      /**
       * @param weapon id del arma elegida, o null si la clase no elige arma
       * @param spells ids de los hechizos elegidos, vacía si la clase no elige hechizos
       * @return true si se ha usado la elección; si devuelve false, el propio manejador avisa al jugador
       */
      boolean choose(ServerPlayer player, String classId, String weapon, List<String> spells);
   }

   private CharacterApi() {
   }

   /** Las clases que se pueden elegir, por id. */
   public static List<String> classIds() {
      List<String> ids = new ArrayList<>();
      for (PlayerClass playerClass : PlayerClass.values()) {
         ids.add(playerClass.id);
      }

      return ids;
   }

   /** El nombre de la clase tal cual lo pinta warMod, con su código de color. */
   public static Optional<String> classLabel(String classId) {
      return PlayerClass.byId(classId).map(playerClass -> playerClass.label());
   }

   /** El icono con el que warMod representa la clase, para que los menús de fuera no lo inventen. */
   public static Optional<net.minecraft.world.item.Item> classIcon(String classId) {
      return PlayerClass.byId(classId).map(PlayerClass::icon);
   }

   /** La vida máxima de la clase, en corazones, para la ficha del personaje. */
   public static double classHearts(String classId) {
      return PlayerClass.byId(classId).map(playerClass -> playerClass.maxHealth / 2.0).orElse(10.0);
   }

   public static Optional<String> classOf(ServerPlayer player) {
      return ClassStore.get(player.getUUID()).map(playerClass -> playerClass.id);
   }

   /**
    * Le da una clase a un jugador, con su equipo inicial si se pide. Es lo que llama la pantalla de
    * creación de personaje al sellar un slot.
    *
    * @return false si no existe esa clase.
    */
   public static boolean chooseClass(ServerPlayer player, String classId, boolean withKit) {
      Optional<PlayerClass> playerClass = PlayerClass.byId(classId);
      if (playerClass.isEmpty()) {
         return false;
      }

      forget(player.getUUID());
      ClassManager.assign(player, playerClass.get(), withKit);
      return true;
   }

   /**
    * Lo mismo, con el arma y los hechizos ya elegidos. Llega de {@link ClassChoiceHandler}, así que
    * ya están comprobados contra lo que se le ofreció al jugador.
    */
   public static boolean chooseClass(ServerPlayer player, String classId, boolean withKit, String weapon, List<String> spells) {
      Optional<PlayerClass> playerClass = PlayerClass.byId(classId);
      if (playerClass.isEmpty()) {
         return false;
      }

      forget(player.getUUID());
      ClassManager.assign(player, playerClass.get(), withKit, weapon, spells);
      return true;
   }

   /**
    * Pide al cliente que abra la pantalla de FancyMenu de elegir clase (config
    * {@code classScreenFancyMenuGui}), con la lista de hechizos del mago ya puesta. Hay que llamarlo con
    * el contenedor de la página de clase <b>ya abierto</b>: si llegara antes, el cofre la taparía.
    *
    * @return false si no hay pantalla configurada o el cliente no lleva warMod; entonces se queda el cofre
    */
   public static boolean openClassScreen(ServerPlayer player) {
      // La pantalla que pinta warMod, si el cliente la tiene: no necesita FancyMenu ni ningún diseño.
      if (WarMod.config.nativeClassScreen
         && net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(
            player.connection, com.warmod.classes.NativeClassScreenPayload.TYPE.id())) {
         java.util.List<String> spells = com.warmod.classes.ClassOffer.spells(player);
         net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
            player,
            new com.warmod.classes.NativeClassScreenPayload(
               com.warmod.classes.ClassKits.choiceIds(com.warmod.classes.PlayerClass.WARRIOR), spells, com.warmod.classes.ClassOffer.spellsToPick(spells)
            )
         );
         return true;
      }

      String gui = WarMod.config.classScreenFancyMenuGui;
      if (gui == null || gui.isBlank()
         || !net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(
            player.connection, com.warmod.classes.OpenClassScreenPayload.TYPE.id())) {
         return false;
      }

      com.warmod.classes.ClassOffer.send(player);
      net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new com.warmod.classes.OpenClassScreenPayload(gui.trim()));
      return true;
   }

   /** El nivel del personaje que está jugando: hoy, los puntos de habilidad que lleva ganados. */
   public static int level(ServerPlayer player) {
      return SkillManager.earnedPoints(SkillStore.get(player.getUUID()));
   }

   /** Lo mismo para uno guardado, a partir de lo que devolvió {@link #export}. */
   public static int level(CompoundTag tag) {
      return SkillManager.earnedPoints(SkillStore.parse(tag.getString(SKILLS_KEY)));
   }

   /** La clase de uno guardado, a partir de lo que devolvió {@link #export}. Vacío si no tenía. */
   public static Optional<String> classOf(CompoundTag tag) {
      return tag.contains(CLASS_KEY) ? PlayerClass.byId(tag.getString(CLASS_KEY)).map(playerClass -> playerClass.id) : Optional.empty();
   }

   /**
    * Le manda a su cliente los huecos de personaje, para la pantalla de selección de FancyMenu: variables
    * {@code personaje_N_estado}, {@code _clase}, {@code _nivel}, y el elemento «Busto de personaje N».
    * Sin warMod en el cliente no hace nada.
    */
   public static void sendCharacterSlots(ServerPlayer player, List<CharacterPreview> slots) {
      if (net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(
         player.connection, com.warmod.fancymenu.CharacterSlotsPayload.TYPE.id()
      )) {
         net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new com.warmod.fancymenu.CharacterSlotsPayload(List.copyOf(slots)));
      }
   }

   /** Ver {@link ClassChoiceHandler}. Solo hay uno: registrar otro sustituye al anterior. */
   public static void onClassChosen(ClassChoiceHandler handler) {
      classChoiceHandler = handler;
   }

   public static Optional<ClassChoiceHandler> classChoiceHandler() {
      return Optional.ofNullable(classChoiceHandler);
   }

   /** Todo lo que warMod sabe de este personaje, para guardarlo en su slot. */
   public static CompoundTag export(ServerPlayer player) {
      CompoundTag tag = new CompoundTag();
      classOf(player).ifPresent(id -> tag.putString(CLASS_KEY, id));
      tag.putString(SKILLS_KEY, SkillStore.exportJson(player.getUUID()));
      tag.put(KNOWLEDGE_KEY, CharacterKnowledge.export(player));
      return tag;
   }

   /**
    * Le devuelve a un jugador lo que tenía guardado en un slot. Sin equipo inicial: los objetos los
    * restaura el mod de personajes, que es quien los guardó.
    */
   public static void restore(ServerPlayer player, CompoundTag tag) {
      UUID uuid = player.getUUID();
      // Primero se le quitan las habilidades de Epic Fight del personaje que dejaba, mientras su
      // árbol todavía está cargado y se sabe cuáles eran. Después ya no habría forma de saberlo.
      SkillManager.forgetEpicFight(player);
      // Lo que sabe ese personaje: hechizos, habilidades de Epic Fight, patrones de joyería.
      CharacterKnowledge.restore(player, tag.getCompound(KNOWLEDGE_KEY));

      SkillStore.importJson(uuid, tag.getString(SKILLS_KEY));
      String classId = tag.getString(CLASS_KEY);
      Optional<PlayerClass> playerClass = classId.isEmpty() ? Optional.empty() : PlayerClass.byId(classId);
      if (playerClass.isPresent()) {
         ClassStore.set(uuid, playerClass.get());
         ClassAttributes.apply(player, playerClass.get());
      } else {
         ClassStore.clear(uuid);
      }

      // El cliente tiene que enterarse del cambio de clase: de él dependen el color del nombre, la
      // barra de maná y qué árbol le pinta la ventana de habilidades. Sin esto seguía viendo la
      // clase del personaje anterior hasta la siguiente reconexión.
      ClassManager.syncClass(player);

      SkillStore.save();
      // Otro personaje, otra cuenta de puntos: comparar con la del anterior haría creer que acaba de
      // ganar puntos (y el mod de personajes le devolvería la vida perdida al cambiar).
      forget(uuid);
      SkillManager.refresh(player, false);
      // Y por último, con la clase ya puesta —hace falta para saber a qué árboles tiene acceso—, las
      // habilidades de Epic Fight que le tocan por lo que lleva comprado.
      SkillManager.grantEpicFight(player);
   }

   /** Borra clase y progreso: el personaje ya no existe. */
   public static void wipe(ServerPlayer player) {
      // Antes de borrar nada: lo que le dieron los árboles se le quita mientras se sabe qué era.
      SkillManager.forgetEpicFight(player);
      // Y lo que sabía se va con él.
      CharacterKnowledge.wipe(player);
      ClassManager.reset(player);
      SkillStore.clear(player.getUUID());
      SkillStore.save();
      forget(player.getUUID());
      SkillManager.refresh(player, false);
   }

   // --- puntos de habilidad --------------------------------------------------------------------

   /**
    * Avisa cuando a un jugador le sube el número de puntos disponibles.
    *
    * <p>Lo usa el mod de personajes para quitar el estado de última vida: ganar un punto es lo que
    * devuelve el corazón perdido.
    */
   public static void onPointGained(Consumer<ServerPlayer> listener) {
      POINT_LISTENERS.add(listener);
   }

   /** Lo llama warMod cada vez que recalcula los puntos de un jugador. */
   public static void notifyPoints(ServerPlayer player) {
      if (POINT_LISTENERS.isEmpty()) {
         return;
      }

      int now = SkillManager.availablePoints(player);
      Integer before = LAST_POINTS.put(player.getUUID(), now);
      if (before != null && now > before) {
         for (Consumer<ServerPlayer> listener : POINT_LISTENERS) {
            try {
               listener.accept(player);
            } catch (RuntimeException e) {
               WarMod.LOGGER.error("Un oyente de puntos de habilidad ha fallado", e);
            }
         }
      }
   }

   /** Al desconectarse se olvida la cuenta: al volver se parte de la que tenga entonces. */
   public static void forget(UUID player) {
      LAST_POINTS.remove(player);
   }
}
