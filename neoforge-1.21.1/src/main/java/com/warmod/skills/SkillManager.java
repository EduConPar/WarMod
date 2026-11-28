package com.warmod.skills;

import com.google.gson.Gson;
import com.warmod.WarMod;
import com.warmod.classes.ClassStore;
import com.warmod.classes.PlayerClass;
import com.warmod.i18n.Msg;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * El pegamento de los árboles de habilidades con el juego: puntos, desbloqueos, efectos y paquetes.
 *
 * <p>Cada jugador usa el árbol de su clase. La raíz de cada árbol es lo que la clase ya traía —las
 * habilidades de arma del guerrero, las mesas de Iron's Spellbooks del mago— y lo siguen haciendo
 * cumplir las reglas de clase; en el árbol está para que se vea de dónde sale todo lo demás.
 *
 * <p>El árbol de otra clase se puede comprar con puntos ({@code skillOtherTreeCost}). Viene con su raíz, y
 * con ella lo que esa raíz da: las habilidades de arma o las mesas de Iron's Spellbooks (ver
 * {@link #hasAccess}). Lo demás de la clase —armaduras, vida, maná base— sigue siendo de la clase real.
 *
 * <p>Cambiar de clase borra lo desbloqueado y los árboles comprados, y devuelve los puntos: un mago no
 * puede quedarse con la fuerza que compró de guerrero.
 */
public final class SkillManager {
   private static final Gson GSON = new Gson();
   /** Cada cuánto se mira si alguien ha subido de nivel. */
   private static final int LEVEL_CHECK_TICKS = 20;

   private static int tickCounter;
   /** Jugadores a los que hay que devolverles sus habilidades de Epic Fight en cuanto se pueda. */
   private static final java.util.Set<java.util.UUID> PENDING_GRANT = java.util.concurrent.ConcurrentHashMap.newKeySet();
   /** Estadísticas ya sumadas de cada jugador conectado; se rehacen al comprar o al cambiar de clase. */
   private static final Map<java.util.UUID, Map<String, Integer>> TOTALS = new java.util.concurrent.ConcurrentHashMap<>();

   private SkillManager() {
   }

   public static void init(IEventBus gameBus) {
      gameBus.addListener(AddReloadListenerEvent.class, event -> event.addListener(new SkillTreeLoader()));

      // Llega al entrar cada jugador y tras cada /reload: en los dos casos hay que reenviar los árboles.
      gameBus.addListener(OnDatapackSyncEvent.class, event -> event.getRelevantPlayers().forEach(player -> {
         sendTrees(player);
         refresh(player, false);
      }));

      gameBus.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            refresh(player, false);
         }
      });

      gameBus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> forget(event.getEntity().getUUID()));

      // Al reaparecer, la entidad es nueva y los modificadores que no sean de fábrica no siempre pasan.
      gameBus.addListener(PlayerEvent.PlayerRespawnEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            applyEffects(player);
         }
      });

      gameBus.addListener(ServerTickEvent.Post.class, event -> checkLevels(event.getServer()));

      gameBus.addListener(LivingIncomingDamageEvent.class, event -> {
         float multiplier = 1.0F;
         if (event.getSource().getEntity() instanceof ServerPlayer attacker) {
            // Sin la comprobación de que tenga puntos: ahí dentro también se suma el daño de la joyería,
            // y un jugador con anillos y el árbol sin tocar tiene que notarlos igual.
            multiplier *= SkillEffects.outgoingMultiplier(attacker, event.getSource(), totals(attacker));
         }

         if (event.getEntity() instanceof ServerPlayer victim) {
            Map<String, Integer> totals = totals(victim);
            if (!totals.isEmpty()) {
               multiplier *= SkillEffects.incomingMultiplier(totals);
            }
         }

         if (multiplier != 1.0F) {
            event.setAmount(event.getAmount() * multiplier);
         }
      });
   }

   public static void onServerStarted(Path skillsFile) {
      SkillStore.load(skillsFile);
   }

   /** Petición del cliente al comprar una habilidad. */
   public static void unlock(ServerPlayer player, String treeId, String nodeId) {
      SkillTree tree = SkillTrees.all().get(treeId);
      SkillProgress progress = SkillStore.get(player.getUUID());
      if (tree == null || !SkillRules.hasAccess(tree, classId(player), progress)) {
         player.sendSystemMessage(Msg.err("warmod.skills.err.not_your_tree"));
         refresh(player, false);
         return;
      }

      Set<String> unlocked = progress.unlocked(treeId);
      SkillRules.Check check = SkillRules.check(tree, unlocked, nodeId, available(progress));
      if (check != SkillRules.Check.OK) {
         player.sendSystemMessage(Msg.err("warmod.skills.err." + check.name().toLowerCase(Locale.ROOT)));
         refresh(player, false);
         return;
      }

      SkillNode node = tree.nodes().get(nodeId);
      boolean learnedOnly = false;
      if (node.epicFightSkill() != null) {
         if (!WarMod.epicFightLoaded) {
            player.sendSystemMessage(Msg.err("warmod.skills.err.no_epicfight"));
            return;
         }

         SkillGrant grant;
         try {
            grant = com.warmod.compat.EpicFightCompat.learnSkill(player, node.epicFightSkill());
         } catch (Throwable t) {
            WarMod.LOGGER.error("No se pudo dar la habilidad {} de Epic Fight", node.epicFightSkill(), t);
            grant = SkillGrant.FAILED;
         }

         // Si Epic Fight no la acepta no se cobra: mejor que lo intente otra vez que perder el punto.
         if (grant == SkillGrant.FAILED) {
            player.sendSystemMessage(Msg.err("warmod.skills.err.epicfight_failed"));
            return;
         }

         // Aprendida pero sin hueco: hay que decirlo, o parece que el punto no ha servido de nada.
         if (grant == SkillGrant.LEARNED) {
            learnedOnly = true;
         }
      }

      unlocked.add(nodeId);
      SkillStore.save();
      refresh(player, false);
      player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.4F);
      player.sendSystemMessage(Msg.ok("warmod.skills.unlocked", node.title()));
      if (learnedOnly) {
         player.sendSystemMessage(Msg.info("warmod.skills.learned_only", node.title()));
      }
   }

   /**
    * Un cambio del editor visual. Solo para quien pueda usar comandos de administración: el cliente enseña
    * el modo de edición, pero quien decide es el servidor.
    */
   public static void edit(ServerPlayer player, String operation) {
      if (!player.hasPermissions(2)) {
         player.sendSystemMessage(Msg.err("warmod.skills.err.not_allowed"));
         return;
      }

      com.google.gson.JsonObject op;
      try {
         op = com.google.gson.JsonParser.parseString(operation).getAsJsonObject();
      } catch (RuntimeException e) {
         WarMod.LOGGER.warn("Editor de árboles: operación ilegible de {}", player.getGameProfile().getName());
         return;
      }

      String tree = op.has("tree") ? op.get("tree").getAsString() : "";
      String node = op.has("node") ? op.get("node").getAsString() : "";
      try {
         switch (op.get("op").getAsString()) {
            case "move" -> SkillTreeEditor.move(tree, node, op.get("x").getAsDouble(), op.get("y").getAsDouble());
            case "link" -> toggleLink(tree, node, op.get("parent").getAsString());
            case "addStat" -> SkillTreeEditor.addStat(
               tree, op.get("id").getAsString(), op.get("parent").getAsString(), op.get("stat").getAsString(), op.get("amount").getAsInt()
            );
            case "addSkill" -> SkillTreeEditor.addSkill(
               tree, op.get("id").getAsString(), op.get("parent").getAsString(), op.get("skill").getAsString(), op.get("title").getAsString()
            );
            case "remove" -> SkillTreeEditor.remove(tree, node);
            case "stat" -> SkillTreeEditor.setStat(
               tree, node, op.get("stat").getAsString(), op.get("amount").getAsInt(),
               op.has("only") && op.get("only").getAsBoolean()
            );
            case "cost" -> SkillTreeEditor.setNumber(tree, node, "cost", op.get("value").getAsInt());
            case "text" -> SkillTreeEditor.setString(tree, node, op.get("field").getAsString(), op.get("value").getAsString());
            case "save" -> {
               int written = SkillTreeEditor.save(player.server);
               player.sendSystemMessage(written < 0 ? Msg.err("warmod.skills.editor.save_failed") : Msg.ok("warmod.skills.editor.saved", written));
            }
            case "discard" -> {
               SkillTreeEditor.discard(player.server);
               player.sendSystemMessage(Msg.ok("warmod.skills.editor.discarded"));
            }
            default -> WarMod.LOGGER.warn("Editor de árboles: operación desconocida {}", op);
         }
      } catch (SkillTreeEditor.EditException e) {
         player.sendSystemMessage(Msg.err("warmod.skills.editor.failed", e.getMessage()));
         refresh(player, false);
         return;
      } catch (RuntimeException e) {
         WarMod.LOGGER.error("Editor de árboles: no se pudo aplicar {}", op, e);
         return;
      }

      refreshAll(player.server);
   }

   /** Enlazar o desenlazar: si ya colgaba de ese padre, se quita; si no, se añade. */
   private static void toggleLink(String treeId, String nodeId, String parent) {
      SkillTree tree = SkillTrees.all().get(treeId);
      if (tree == null || tree.node(nodeId).isEmpty()) {
         return;
      }

      List<String> parents = new ArrayList<>(tree.node(nodeId).get().requires());
      if (!parents.remove(parent)) {
         parents.add(parent);
      }

      if (parents.isEmpty()) {
         throw new SkillTreeEditor.EditException("Esa casilla se quedaría sin nada de lo que colgar");
      }

      SkillTreeEditor.setRequires(treeId, nodeId, parents);
   }

   /** Petición del cliente al comprar el árbol de otra clase. */
   public static void unlockTree(ServerPlayer player, String treeId) {
      SkillTree tree = SkillTrees.all().get(treeId);
      SkillProgress progress = SkillStore.get(player.getUUID());
      SkillRules.TreeCheck check = SkillRules.checkTree(tree, classId(player), progress, available(progress), points());
      if (check != SkillRules.TreeCheck.OK) {
         player.sendSystemMessage(Msg.err("warmod.skills.err.tree_" + check.name().toLowerCase(Locale.ROOT), WarMod.config.skillOtherTreeCost));
         refresh(player, false);
         return;
      }

      progress.extraTrees().add(treeId);
      SkillStore.save();
      refresh(player, false);
      player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 0.9F);
      player.sendSystemMessage(Msg.ok("warmod.skills.tree_unlocked", tree.title()));
   }

   /**
    * Borra lo desbloqueado en todos los árboles, quita los árboles comprados y devuelve los puntos. Lo
    * llaman el cambio de clase y {@code /habilidades reset}.
    */
   public static void resetTree(ServerPlayer player) {
      SkillProgress progress = SkillStore.get(player.getUUID());
      forgetEpicFight(player);
      progress.clearAll();
      SkillStore.save();
      refresh(player, false);
   }

   /**
    * Le quita las habilidades de Epic Fight que le dieron los árboles, tal y como están ahora mismo.
    *
    * <p>Solo esas: las que aprendiera por su cuenta con un libro no son de aquí y se le respetan.
    */
   public static void forgetEpicFight(ServerPlayer player) {
      if (!WarMod.epicFightLoaded) {
         return;
      }

      SkillProgress progress = SkillStore.get(player.getUUID());
      for (SkillTree tree : SkillTrees.all().values()) {
         for (String nodeId : progress.unlocked(tree.id())) {
            SkillNode node = tree.nodes().get(nodeId);
            if (node != null && node.epicFightSkill() != null) {
               try {
                  com.warmod.compat.EpicFightCompat.forgetSkill(player, node.epicFightSkill());
               } catch (Throwable t) {
                  WarMod.LOGGER.error("No se pudo quitar la habilidad {} de Epic Fight", node.epicFightSkill(), t);
               }
            }
         }
      }
   }

   /**
    * Le vuelve a dar las habilidades de Epic Fight que dicen sus árboles desbloqueados.
    *
    * <p>Hasta ahora una habilidad se daba <b>una sola vez</b>, en el momento de comprar el nodo, y
    * después vivía en los datos de Epic Fight por su cuenta. Eso se rompe en cuanto el progreso puede
    * ir y venir —al cambiar de personaje—: el árbol volvía con sus nodos comprados pero las
    * habilidades no, porque nadie las daba otra vez. Con esto lo que manda es el árbol: lo comprado
    * se tiene, se venga de donde se venga.
    *
    * <p>Es idempotente: pedir una que ya lleva puesta no la duplica ni gasta nada.
    */
   public static void grantEpicFight(ServerPlayer player) {
      if (!WarMod.epicFightLoaded) {
         return;
      }

      // Al entrar al servidor Epic Fight todavía no ha montado al jugador, y dárselas ahí no falla:
      // no hace nada. Se apunta y se vuelve a intentar en el repaso de cada segundo.
      if (!com.warmod.compat.EpicFightCompat.ready(player)) {
         PENDING_GRANT.add(player.getUUID());
         return;
      }

      PENDING_GRANT.remove(player.getUUID());
      SkillProgress progress = SkillStore.get(player.getUUID());
      for (SkillTree tree : accessibleTrees(player)) {
         for (String nodeId : progress.unlocked(tree.id())) {
            SkillNode node = tree.nodes().get(nodeId);
            if (node != null && node.epicFightSkill() != null) {
               try {
                  com.warmod.compat.EpicFightCompat.learnSkill(player, node.epicFightSkill());
               } catch (Throwable t) {
                  WarMod.LOGGER.error("No se pudo devolver la habilidad {} de Epic Fight", node.epicFightSkill(), t);
               }
            }
         }
      }
   }

   public static void givePoints(ServerPlayer player, int amount) {
      SkillStore.get(player.getUUID()).addBonusPoints(amount);
      SkillStore.save();
      refresh(player, false);
   }

   /** Abre la ventana en el cliente, con el estado al día. */
   public static void open(ServerPlayer player) {
      sendTrees(player);
      refresh(player, true);
   }

   /** Los puntos ganados en total, gastados o no: hoy hacen de «nivel» del personaje. */
   public static int earnedPoints(SkillProgress progress) {
      return points().earned(progress);
   }

   /** Los puntos libres del jugador, que son los mismos para todos sus árboles. */
   public static int availablePoints(ServerPlayer player) {
      return available(SkillStore.get(player.getUUID()));
   }

   /** Los árboles que puede usar: el de su clase y los que haya comprado. */
   public static List<SkillTree> accessibleTrees(ServerPlayer player) {
      String classId = classId(player);
      SkillProgress progress = SkillStore.get(player.getUUID());
      List<SkillTree> trees = new ArrayList<>();
      if (classId == null) {
         return trees;
      }

      for (SkillTree tree : SkillTrees.all().values()) {
         if (SkillRules.hasAccess(tree, classId, progress)) {
            trees.add(tree);
         }
      }

      return trees;
   }

   /**
    * Las estadísticas del jugador ahora mismo, sumando todos sus árboles. Vacío si no tiene ninguno.
    *
    * <p>Se guarda el resultado porque lo piden sitios que corren a menudo —cada golpe y cada barrido de
    * stamina—, y recorrer los árboles enteros ahí sería tirar CPU: solo cambia al comprar algo, así que se
    * rehace en {@link #applyEffects}.
    */
   public static Map<String, Integer> totals(ServerPlayer player) {
      return TOTALS.computeIfAbsent(player.getUUID(), uuid -> computeTotals(player));
   }

   private static Map<String, Integer> computeTotals(ServerPlayer player) {
      Map<String, Integer> totals = new LinkedHashMap<>();
      SkillProgress progress = SkillStore.get(player.getUUID());
      for (SkillTree tree : accessibleTrees(player)) {
         SkillRules.addTotals(totals, tree, progress.unlocked(tree.id()));
      }

      return totals;
   }

   /** Lo que multiplica la recuperación de stamina de warMod. Lo llama {@code EpicFightCompat}. */
   public static double staminaRegenMultiplier(ServerPlayer player) {
      if (WarMod.config == null || !WarMod.config.enableSkillTrees) {
         return 1.0;
      }

      return SkillEffects.staminaRegenMultiplier(totals(player));
   }

   public static void forget(java.util.UUID player) {
      TOTALS.remove(player);
      PENDING_GRANT.remove(player);
   }

   /** Los que se quedaron esperando a que Epic Fight los montara. */
   private static void retryGrants(MinecraftServer server) {
      if (WarMod.epicFightLoaded) {
         com.warmod.api.CharacterKnowledge.retryPending(server);
      }

      if (PENDING_GRANT.isEmpty()) {
         return;
      }

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (PENDING_GRANT.contains(player.getUUID())) {
            grantEpicFight(player);
         }
      }
   }

   /**
    * ¿Tiene lo que da la raíz del árbol de esa clase? Sí si es de esa clase o si ha comprado su árbol.
    *
    * <p>Es lo que miran las reglas de clase para las habilidades de arma y las mesas de magia. Con los
    * árboles apagados solo cuenta la clase, que es como funcionaba antes de existir.
    */
   public static boolean hasAccess(ServerPlayer player, PlayerClass playerClass) {
      if (ClassStore.get(player.getUUID()).orElse(null) == playerClass) {
         return true;
      }

      if (WarMod.config == null || !WarMod.config.enableClasses || !WarMod.config.enableSkillTrees) {
         return false;
      }

      Set<String> bought = SkillStore.get(player.getUUID()).extraTrees();
      for (String treeId : bought) {
         SkillTree tree = SkillTrees.all().get(treeId);
         if (tree != null && tree.classId().equals(playerClass.id)) {
            return true;
         }
      }

      return false;
   }

   /** Vuelve a poner los modificadores de atributo. Sin árboles, los quita. */
   public static void applyEffects(ServerPlayer player) {
      Map<String, Integer> totals = computeTotals(player);
      TOTALS.put(player.getUUID(), totals);
      SkillEffects.apply(player, totals);
   }

   /** Recalcula efectos y le manda al cliente cómo va. */
   public static void refresh(ServerPlayer player, boolean open) {
      applyEffects(player);
      // Quien lleve los personajes quiere enterarse de que este jugador ha ganado un punto.
      com.warmod.api.CharacterApi.notifyPoints(player);
      if (!NetworkRegistry.hasChannel(player.connection, SkillStatePayload.TYPE.id())) {
         return;
      }

      SkillProgress progress = SkillStore.get(player.getUUID());
      List<String> unlocked = new ArrayList<>();
      for (SkillTree tree : SkillTrees.all().values()) {
         for (String nodeId : progress.unlocked(tree.id())) {
            unlocked.add(tree.id() + SkillStatePayload.SEPARATOR + nodeId);
         }
      }

      String classId = classId(player);
      PacketDistributor.sendToPlayer(
         player,
         new SkillStatePayload(
            classId == null ? "" : classId,
            available(progress),
            WarMod.config.skillOtherTreeCost,
            new ArrayList<>(progress.extraTrees()),
            unlocked,
            open
         )
      );
   }

   /** Tras editar un árbol: todos los conectados reciben la versión nueva. */
   public static void refreshAll(MinecraftServer server) {
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         sendTrees(player);
         refresh(player, false);
      }
   }

   private static void sendTrees(ServerPlayer player) {
      if (NetworkRegistry.hasChannel(player.connection, SkillTreesPayload.TYPE.id())) {
         PacketDistributor.sendToPlayer(player, new SkillTreesPayload(SkillTrees.json(), GSON.toJson(SkillEffects.scaling())));
      }
   }

   private static String classId(ServerPlayer player) {
      return ClassStore.get(player.getUUID()).map(playerClass -> playerClass.id).orElse(null);
   }

   private static int available(SkillProgress progress) {
      return SkillRules.available(SkillTrees.all().values(), progress, points());
   }

   private static SkillRules.Points points() {
      return new SkillRules.Points(WarMod.config.skillStartingPoints, WarMod.config.skillPointEveryLevels, WarMod.config.skillOtherTreeCost);
   }

   /** Una vez por segundo: quien haya llegado a un nivel nuevo puede haber ganado un punto. */
   private static void checkLevels(MinecraftServer server) {
      if (++tickCounter < LEVEL_CHECK_TICKS) {
         return;
      }

      tickCounter = 0;
      retryGrants(server);
      boolean changed = false;
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         SkillProgress progress = SkillStore.get(player.getUUID());
         int before = available(progress);
         if (!progress.reachLevel(player.experienceLevel)) {
            continue;
         }

         changed = true;
         int after = available(progress);
         if (after > before && classId(player) != null) {
            player.sendSystemMessage(Msg.ok("warmod.skills.point_earned", after));
         }

         refresh(player, false);
      }

      if (changed) {
         SkillStore.save();
      }
   }

   /** Lo llama el sistema de clases al asignar o quitar una. */
   public static void onClassChanged(ServerPlayer player, PlayerClass previous, PlayerClass current) {
      if (previous != current) {
         resetTree(player);
      } else {
         refresh(player, false);
      }
   }
}
