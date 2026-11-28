package com.warmod.classes;

import com.warmod.WarMod;
import com.warmod.i18n.Msg;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * El pegamento del sistema de clases: quién tiene clase, cuándo se le pregunta y qué se le impide.
 *
 * <p>Todo lo que hace es de servidor. No hay paquetes ni pantalla de cliente, porque el menú es un
 * contenedor normal y las restricciones se resuelven cancelando eventos, así que un jugador con el
 * cliente limpio ve y sufre exactamente lo mismo que uno con el mod.
 *
 * <p>Las armaduras no se cancelan, se retiran. Equipar una pieza puede pasar por sitios que no dan
 * un evento cancelable —un dispensador, un {@code /item replace}, el botón de equipar de otro mod—,
 * así que en vez de intentar tapar cada agujero se repasa el equipo una vez por segundo y lo que no
 * toca vuelve al inventario. Es un barrido de cuatro casillas por jugador: no se nota.
 */
public final class ClassManager {
   /** Cada cuánto se repasa el equipo y se reabre el menú a quien aún no ha elegido. */
   private static final int SWEEP_TICKS = 20;
   /** Los cuatro huecos de armadura de siempre, que es lo único que repasan los barridos. */
   private static final EquipmentSlot[] ARMOUR_SLOTS =
      {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
   /** Para no llenar el chat cuando alguien insiste en clicar lo que no puede. */
   private static final long MESSAGE_COOLDOWN_MS = 3000L;

   private static final Map<UUID, Long> LAST_MESSAGE = new HashMap<>();
   private static int tickCounter;
   /**
    * Si el sistema está encendido. Lo consulta el mixin de crafteo, que se aplica siempre —los mixins
    * se deciden antes de que exista la config— y tiene que poder apartarse solo.
    */
   private static volatile boolean enabled;

   /** Si hay otro mod llevando la elección de clase, cacheado: la lista de mods no cambia en caliente. */
   private static Boolean slotsModPresent;

   private ClassManager() {
   }

   /**
    * Si es warMod quien tiene que sacarle el menú de clase al que no la ha elegido.
    *
    * <p>Con el mod de personajes puesto, no: ahí la clase se elige dentro de la pantalla del
    * personaje, y si los dos menús se reabren cada segundo al mismo jugador se pelean entre ellos y
    * lo dejan sin poder hacer nada. Esto no depende de la config a propósito: quien instala los dos
    * mods no tiene por qué saber que además hay que apagar una opción.
    */
   static boolean ownsClassMenu() {
      if (slotsModPresent == null) {
         slotsModPresent = net.neoforged.fml.ModList.get().isLoaded("personajes");
      }

      return WarMod.config.enableClassSelection && !slotsModPresent;
   }

   /** Se llama desde el constructor del mod, con el bus de juego. */
   public static void init(IEventBus gameBus) {
      enabled = true;
      gameBus.addListener(ServerTickEvent.Post.class, event -> sweep(event.getServer()));

      gameBus.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            ClassStore.get(player.getUUID())
               .ifPresentOrElse(playerClass -> ClassAttributes.apply(player, playerClass), () -> {
                  if (ownsClassMenu()) {
                     ClassMenu.open(player);
                  }
               });
            sync(player);
            // Aparte del menú: con el mod de personajes la clase se elige en su pantalla, que warMod no
            // abre, y la de FancyMenu necesita la lista igual.
            ClassOffer.send(player);
         }
      });

      // Al reaparecer, la entidad del jugador es otra y sus atributos vuelven a los de fábrica.
      gameBus.addListener(PlayerEvent.PlayerRespawnEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            ClassStore.get(player.getUUID()).ifPresent(playerClass -> ClassAttributes.apply(player, playerClass));
         }
      });

      gameBus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> LAST_MESSAGE.remove(event.getEntity().getUUID()));

      gameBus.addListener(PlayerInteractEvent.RightClickBlock.class, event -> {
         if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
         }

         // Dos comprobaciones distintas: el bloque que se toca (las mesas de magia) y lo que se lleva
         // en la mano (un báculo de mago en manos de un guerrero).
         // Los bloques de una clase son lo que da la raíz de su árbol, así que también los usa quien lo compró.
         Optional<PlayerClass> block = ClassRules.blockOwner(event.getLevel().getBlockState(event.getPos()))
            .filter(owner -> !skillTreeGrants(player, owner));
         if (deny(player, block, "warmod.class.denied_block")
            || denyTree(player, TreeGates.of(event.getLevel().getBlockState(event.getPos())), "warmod.class.denied_tree_block")) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            return;
         }

         if (deny(player, ClassRules.useOwner(event.getItemStack()), "warmod.class.denied_item")
            || denyTree(player, TreeGates.of(event.getItemStack()), "warmod.class.denied_tree_item")) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
         }
      });

      gameBus.addListener(PlayerInteractEvent.RightClickItem.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player
            && (deny(player, ClassRules.useOwner(event.getItemStack()), "warmod.class.denied_item")
               || denyTree(player, TreeGates.of(event.getItemStack()), "warmod.class.denied_tree_item"))) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
         }
      });

      gameBus.addListener(PlayerInteractEvent.EntityInteract.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player
            && (deny(player, ClassRules.useOwner(event.getItemStack()), "warmod.class.denied_item")
               || denyTree(player, TreeGates.of(event.getItemStack()), "warmod.class.denied_tree_item"))) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
         }
      });

      gameBus.addListener(PlayerInteractEvent.LeftClickBlock.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player
            && (deny(player, ClassRules.useOwner(event.getItemStack()), "warmod.class.denied_item")
               || denyTree(player, TreeGates.of(event.getItemStack()), "warmod.class.denied_tree_item"))) {
            event.setCanceled(true);
         }
      });

      // Sin esto, un arma exclusiva seguiría pegando: lo anterior solo cubre el clic derecho.
      gameBus.addListener(AttackEntityEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player
            && (deny(player, ClassRules.useOwner(player.getMainHandItem()), "warmod.class.denied_item")
               || denyTree(player, TreeGates.of(player.getMainHandItem()), "warmod.class.denied_tree_item"))) {
            event.setCanceled(true);
         }
      });
   }

   /** Se llama al arrancar el servidor, cuando ya existe la carpeta del mundo. */
   public static void onServerStarted(java.nio.file.Path classesFile, java.util.List<String> namespaceOverride) {
      ClassStore.load(classesFile);
      ClassOffer.load(classesFile.resolveSibling("class_offers.json"));
      applyConfig(namespaceOverride);
   }

   /** Lo que sale de la config y se calcula una vez; se repite al recargarla con {@code /warmod recargar}. */
   public static void applyConfig(java.util.List<String> namespaceOverride) {
      CreateFamily.detect(namespaceOverride, WarMod.config.engineerCraftExclude);
      TreeGates.configure(WarMod.config.engineerMageTreeNamespaces, WarMod.config.engineerWarriorTreeNamespaces);
   }

   /**
    * Asigna la clase elegida: la guarda, aplica sus números y entrega el equipo inicial.
    *
    * @param chosenSpells ids de los hechizos que eligió el mago, ya comprobados; vacía para sortearlos
    */
   public static void choose(ServerPlayer player, PlayerClass playerClass, String chosenWeapon, java.util.List<String> chosenSpells) {
      if (ClassStore.has(player.getUUID())) {
         return;
      }

      assign(player, playerClass, true, chosenWeapon, chosenSpells);
      player.sendSystemMessage(Msg.ok("warmod.class.chosen", playerClass.label()));
   }

   /** Lo que usa {@code /clase set}: sin equipo inicial y sin importar si ya tenía otra. */
   public static void assign(ServerPlayer player, PlayerClass playerClass, boolean withKit) {
      assign(player, playerClass, withKit, null);
   }

   public static void assign(ServerPlayer player, PlayerClass playerClass, boolean withKit, String chosenWeapon) {
      assign(player, playerClass, withKit, chosenWeapon, java.util.List.of());
   }

   public static void assign(
      ServerPlayer player, PlayerClass playerClass, boolean withKit, String chosenWeapon, java.util.List<String> chosenSpells
   ) {
      PlayerClass previous = ClassStore.get(player.getUUID()).orElse(null);
      ClassStore.set(player.getUUID(), playerClass);
      ClassAttributes.apply(player, playerClass);
      sync(player);
      resetEpicFightSkills(player);
      skillsClassChanged(player, previous, playerClass);
      if (withKit) {
         ClassKits.give(player, playerClass, chosenWeapon, chosenSpells);
         // Ya ha gastado esta lista: el siguiente personaje que cree elegirá entre otros hechizos.
         ClassOffer.reroll(player);
      }
   }

   /** Deja al jugador sin clase y le devuelve sus atributos de fábrica. */
   public static void reset(ServerPlayer player) {
      PlayerClass previous = ClassStore.get(player.getUUID()).orElse(null);
      ClassStore.clear(player.getUUID());
      ClassAttributes.clear(player);
      sync(player);
      ClassOffer.send(player);
      resetEpicFightSkills(player);
      skillsClassChanged(player, previous, null);
   }

   /**
    * El árbol de habilidades es el de la clase: al cambiarla se devuelve lo gastado y el cliente pasa a
    * ver el árbol nuevo.
    */
   private static void skillsClassChanged(ServerPlayer player, PlayerClass previous, PlayerClass current) {
      if (WarMod.config.enableSkillTrees) {
         com.warmod.skills.SkillManager.onClassChanged(player, previous, current);
      }
   }

   /**
    * Borra las habilidades de Epic Fight al cambiar de clase.
    *
    * <p>No es limpieza opcional: el libro de habilidades es del guerrero, así que quien deja de serlo
    * ya no puede abrirlo — y si conservara lo aprendido, no habría manera de quitárselo nunca.
    */
   private static void resetEpicFightSkills(ServerPlayer player) {
      if (!WarMod.epicFightLoaded || !WarMod.config.epicFightResetSkillsOnClassChange) {
         return;
      }

      try {
         com.warmod.compat.EpicFightCompat.resetSkills(player);
      } catch (Throwable t) {
         WarMod.LOGGER.error("No se pudieron borrar las habilidades de Epic Fight al cambiar de clase", t);
      }
   }

   /**
    * Le manda al cliente su clase. Solo la necesita para el HUD; las restricciones se resuelven en el
    * servidor, así que si el paquete no llega —un cliente sin el mod— no se salta ninguna.
    */
   /** Lo mismo, para quien cambia la clase desde fuera: el mod de personajes al cambiar de slot. */
   public static void syncClass(ServerPlayer player) {
      sync(player);
   }

   private static void sync(ServerPlayer player) {
      if (!net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(player.connection, ClassSyncPayload.TYPE.id())) {
         return;
      }

      String id = ClassStore.get(player.getUUID()).map(playerClass -> playerClass.id).orElse("");
      net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new ClassSyncPayload(id));
   }

   /**
    * Una vez por segundo: reabre el menú a quien no haya elegido y devuelve al inventario la armadura
    * que no le corresponde.
    */
   private static void sweep(MinecraftServer server) {
      if (++tickCounter < SWEEP_TICKS) {
         return;
      }

      tickCounter = 0;

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         Optional<PlayerClass> playerClass = ClassStore.get(player.getUUID());
         if (playerClass.isEmpty()) {
            if (ownsClassMenu() && !(player.containerMenu instanceof ClassMenu)) {
               ClassMenu.open(player);
            }

            continue;
         }

         stripForbiddenArmour(player, playerClass.get());
      }
   }

   private static void stripForbiddenArmour(ServerPlayer player, PlayerClass playerClass) {
      for (EquipmentSlot slot : ARMOUR_SLOTS) {
         ItemStack worn = player.getItemBySlot(slot);
         Optional<PlayerClass> owner = ClassRules.useOwner(worn);
         if (owner.isEmpty() || owner.get() == playerClass) {
            continue;
         }

         ItemStack removed = worn.copy();
         player.setItemSlot(slot, ItemStack.EMPTY);
         // placeItemBackInInventory tira al suelo lo que no cabe, así que la pieza nunca se pierde.
         player.getInventory().placeItemBackInInventory(removed);
         message(player, Msg.err("warmod.class.armour_removed", removed.getHoverName().getString(), owner.get().label()));
      }
   }

   /**
    * @return true si hay que cancelar. Un jugador sin clase no tiene nada prohibido: está delante del
    *         menú de elección y encerrarle ahí no arregla nada.
    */
   private static boolean deny(ServerPlayer player, Optional<PlayerClass> owner, String messageKey) {
      if (owner.isEmpty()) {
         return false;
      }

      Optional<PlayerClass> actual = ClassStore.get(player.getUUID());
      if (actual.isEmpty() || actual.get() == owner.get()) {
         return false;
      }

      message(player, Msg.err(messageKey, owner.get().label()));
      return true;
   }

   /** Lo mismo pero para el crafteo, que se comprueba desde un mixin y no desde un evento. */
   public static boolean canCraft(ServerPlayer player, ItemStack result) {
      if (!enabled) {
         return true;
      }

      Optional<PlayerClass> owner = ClassRules.craftOwner(result);
      Optional<PlayerClass> actual = ClassStore.get(player.getUUID());
      if (owner.isPresent() && actual.isPresent() && actual.get() != owner.get()) {
         message(player, Msg.err("warmod.class.denied_craft", owner.get().label()));
         return false;
      }

      return !denyTree(player, TreeGates.of(result), "warmod.class.denied_tree_craft");
   }

   /**
    * Lo de Create que además pide un árbol (ver {@link TreeGates}).
    *
    * @return true si hay que cancelar
    */
   private static boolean denyTree(ServerPlayer player, Optional<PlayerClass> tree, String messageKey) {
      if (tree.isEmpty() || TreeGates.allows(player, tree.get())) {
         return false;
      }

      message(player, Msg.err(messageKey, PlayerClass.ENGINEER.label(), tree.get().label()));
      return true;
   }

   /** ¿Tiene lo de esa clase por haber comprado su árbol de habilidades? */
   private static boolean skillTreeGrants(ServerPlayer player, PlayerClass owner) {
      return WarMod.config.enableSkillTrees && com.warmod.skills.SkillManager.hasAccess(player, owner);
   }

   /** Mensajes de aviso con freno: el mismo jugador no recibe otro hasta pasados tres segundos. */
   private static void message(ServerPlayer player, net.minecraft.network.chat.Component text) {
      long now = System.currentTimeMillis();
      Long last = LAST_MESSAGE.get(player.getUUID());
      if (last != null && now - last < MESSAGE_COOLDOWN_MS) {
         return;
      }

      LAST_MESSAGE.put(player.getUUID(), now);
      player.sendSystemMessage(text);
      WarMod.LOGGER.debug("Clases: aviso a {}", player.getGameProfile().getName());
   }
}
