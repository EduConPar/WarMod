package com.warmod.war;

import net.minecraft.core.HolderLookup;
import com.warmod.WarMod;
import com.warmod.calendar.CalendarApi;
import com.warmod.domain.BannerData;
import com.warmod.domain.ChunkKey;
import com.warmod.domain.ChunkSets;
import com.warmod.domain.Faction;
import com.warmod.domain.War;
import com.warmod.domain.WarRecord;
import com.warmod.domain.Zone;
import com.warmod.dynmap.DynmapBridge;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.minecraft.world.level.block.AbstractBannerBlock;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.entity.BannerPatternLayers.Layer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.core.Holder;
import net.minecraft.core.Holder.Reference;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType;
import net.minecraft.network.chat.numbers.FixedFormat;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.chunk.LevelChunk;

public final class WarTicker {
   private final WarState state;
   private final DynmapBridge bridge;
   private final Map<String, WarTicker.Capture> captures = new HashMap<>();
   private final Map<String, Long> cooldownUntil = new HashMap<>();
   private final Set<String> overlaysDrawn = new HashSet<>();
   private int tickCounter;
   private final Set<String> droppedBanners = ConcurrentHashMap.newKeySet();
   static final int RESPAWN_BASE_SECONDS = 5;
   static final int RESPAWN_PER_DEATH_SECONDS = 10;
   static final int RESPAWN_MAX_SECONDS = 300;
   static final int POINTS_CAPTURE = 50;
   static final int POINTS_CAPITAL = 150;
   static final int POINTS_BREAK_BANNER = 50;
   static final int POINTS_KILL = 30;
   static final int POINTS_HOLD_PER_MINUTE = 5;
   private final Map<UUID, Integer> holdSeconds = new HashMap<>();
   private final Map<String, Integer> teamDeaths = new HashMap<>();
   private final Map<UUID, WarTicker.PendingRespawn> pendingRespawns = new HashMap<>();
   private final Map<UUID, WarTicker.SavedLoadout> savedLoadouts = new HashMap<>();
   private static final double ORBIT_DISTANCE = 4.0;
   private int overlayRefresh;
   /** Lo remarcable de la batalla que se está peleando, hasta que acabe y se guarde con ella. */
   private final Map<String, List<String>> battleHighlights = new HashMap<>();
   private final Map<String, Set<Boolean>> bannersGiven = new HashMap<>();
   private final Map<String, WarTicker.GroundState> grounds = new HashMap<>();
   private static final String WAR_BANNER_TAG = "warmod_war";
   private static final String WAR_BANNER_SIDE_TAG = "warmod_atk";
   private final Map<String, UUID> bannerHolders = new HashMap<>();
   static final long LEADERBOARD_MILLIS = 10000L;
   private static final String LEADERBOARD_OBJECTIVE = "warmod_contrib";
   private final List<WarTicker.LeaderboardView> leaderboards = new ArrayList<>();
   static final int CAPTURE_CONTEST_DELAY_SECONDS = 5;
   static final double COMBAT_AREA_RADIUS = 50.0;
   static final double COMBAT_AREA_RADIUS_SQ = COMBAT_AREA_RADIUS * COMBAT_AREA_RADIUS;
   static final int COMBAT_AREA_VERTICAL_RANGE = 20;
   private int captureParticleTicker;

   public void clearBattleRuntime(MinecraftServer server, War war) {
      Iterator<Entry<String, WarTicker.Capture>> it = this.captures.entrySet().iterator();

      while (it.hasNext()) {
         Entry<String, WarTicker.Capture> entry = it.next();
         if (entry.getValue().war == war) {
            entry.getValue().bar.removeAllPlayers();
            this.destroyCaptureBanner(server, entry.getValue());
            it.remove();
         }
      }

      removeWarBanners(server, war.id);
      this.bridge.clearBattleOverlays(war.id);
      this.overlaysDrawn.remove(war.id);
      this.bannersGiven.remove(war.id);
      this.grounds.remove(war.id);
      this.bannerHolders.keySet().removeIf(k -> k.startsWith(war.id + "|"));
      this.droppedBanners.removeIf(k -> k.startsWith(war.id + "|"));
      this.teamDeaths.keySet().removeIf(k -> k.startsWith(war.id + "|"));
      this.pendingRespawns.values().removeIf(r -> {
         if (!r.warId.equals(war.id)) {
            return false;
         } else {
            r.releaseAt = 0L;
            return false;
         }
      });
   }

   private void destroyCaptureBanner(MinecraftServer server, WarTicker.Capture capture) {
      ServerLevel level = levelOf(server, capture.dimension);
      if (level != null && level.isLoaded(capture.pos) && level.getBlockState(capture.pos).getBlock() instanceof AbstractBannerBlock) {
         removeBannerBlock(level, capture.pos);
      }
   }

   private static void removeWarBanners(MinecraftServer server, String warId) {
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         Container inventory = player.getInventory();

         for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (warId.equals(warBannerWarId(inventory.getItem(i)))) {
               inventory.setItem(i, ItemStack.EMPTY);
            }
         }
      }
   }

   public void onPlayerDisconnect(ServerPlayer player) {
      MinecraftServer server = player.level().getServer();
      if (server != null) {
         server.execute(() -> {
            ServerLevel patt0$temp = player.serverLevel();
            if (patt0$temp instanceof ServerLevel) {
               ServerLevel level = patt0$temp;
               Container var9 = player.getInventory();

               for (int i = 0; i < var9.getContainerSize(); i++) {
                  ItemStack stack = var9.getItem(i);
                  String warId = warBannerWarId(stack);
                  if (warId != null) {
                     var9.setItem(i, ItemStack.EMPTY);
                     ItemEntity item = new ItemEntity(level, player.getX(), player.getY() + 0.5, player.getZ(), stack);
                     item.setDefaultPickUpDelay();
                     level.addFreshEntity(item);
                     String key = warId + "|" + (warBannerSide(stack) ? "A" : "D");
                     this.droppedBanners.add(key);
                     this.bannerHolders.remove(key);
                     WarMod.LOGGER.info("War banner of {} dropped at {}'s logout position", warId, player.getGameProfile().getName());
                  }
               }

            }
         });
      }
   }

   private void purgeStaleBanners(ServerPlayer player) {
      Container inventory = player.getInventory();

      for (int i = 0; i < inventory.getContainerSize(); i++) {
         ItemStack stack = inventory.getItem(i);
         String warId = warBannerWarId(stack);
         if (warId != null) {
            String key = warId + "|" + (warBannerSide(stack) ? "A" : "D");
            boolean battleActive = this.state.war(warId).map(w -> w.battle != null && w.battle.started).orElse(false);
            if (!battleActive || this.droppedBanners.contains(key)) {
               inventory.setItem(i, ItemStack.EMPTY);
            }
         }
      }
   }

   public WarTicker(WarState state, DynmapBridge bridge) {
      this.state = state;
      this.bridge = bridge;
      active = this;
   }

   /**
    * Instancia viva, para que los mixins puedan preguntar por el estado de las capturas. Solo se crea
    * una en {@code WarMod.onInitialize}.
    */
   private static volatile WarTicker active;

   /** @return null si warMod no ha arrancado. */
   public static WarTicker get() {
      return active;
   }

   /** ¿Se está librando ahora mismo una batalla en la región de esta nación que contiene ese chunk? */
   public boolean battleRagesAt(Zone zone, long chunk) {
      for (War war : this.state.wars()) {
         if (war.battle == null || !war.battle.started) {
            continue;
         }

         for (String ref : war.battle.regions) {
            Optional<WarTicker.RegionTarget> target = this.resolveRegion(ref);
            if (target.isPresent() && target.get().zone().id.equals(zone.id) && target.get().chunks().contains(chunk)) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * Si esa posición es el estandarte de una captura en curso, o el bloque que lo sostiene. El soporte
    * también se protege porque volar el bloque de debajo haría caer el estandarte igualmente, y la
    * protección no serviría de nada. Se consulta sobre las capturas vivas en vez de sobre una lista
    * aparte para que no pueda quedarse desincronizada.
    */
   /**
    * Levantada mientras warMod retira su propio estandarte. Sin esto, la protección de
    * {@link com.warmod.mixin.WorldMixin} impediría al mod recoger la bandera al acabar la captura y
    * se quedaría clavada en el suelo para siempre.
    */
   private static boolean removingOwnBanner;

   /** Retira el estandarte saltándose la protección. Solo warMod tiene derecho a quitarlo. */
   public static void removeBannerBlock(ServerLevel world, BlockPos pos) {
      removingOwnBanner = true;

      try {
         world.removeBlock(pos, false);
      } finally {
         removingOwnBanner = false;
      }
   }

   public static boolean isProtectedBannerBlock(ServerLevel world, BlockPos pos) {
      if (removingOwnBanner) {
         return false;
      }

      WarTicker ticker = active;
      // Salida rápida: esto lo pregunta un mod de explosiones por cada bloque de un cráter, que pueden
      // ser miles, y sin captura en curso no hay nada que mirar.
      if (ticker == null || ticker.captures.isEmpty() || world == null || pos == null) {
         return false;
      }

      String dimension = world.dimension().location().toString();

      for (WarTicker.Capture capture : ticker.captures.values()) {
         if (capture.dimension.equals(dimension)) {
            // El estandarte, el bloque contra el que se plantó y el que tiene justo debajo. Hacen
            // falta los dos soportes porque cuál de ellos lo sostiene depende de dónde se plantara:
            // sobre hierba alta o nieve el estandarte ocupa el bloque pulsado y se apoya en el de
            // debajo. Volar el soporte lo tira igual que romperlo a mano, así que sin esto la
            // protección funcionaba unas veces sí y otras no.
            if (pos.equals(capture.pos) || pos.equals(capture.altPos) || pos.equals(capture.pos.below())) {
               return true;
            }
         }
      }

      return false;
   }

   /** Si la pila es un estandarte de guerra, sea de la guerra que sea. */
   public static boolean isWarBannerItem(ItemStack stack) {
      return stack != null && !stack.isEmpty() && warBannerWarId(stack) != null;
   }

   private String nationOf(War war, boolean attacker, UUID player) {
      String zoneId = attacker ? war.attackerZoneId : war.defenderZoneId;
      if (zoneId != null && this.state.zone(zoneId).map(z -> this.zoneSideContains(war, z, player)).orElse(false)) {
         return zoneId;
      } else {
         String factionId = attacker ? war.attackerFactionId : war.defenderFactionId;
         Optional<Faction> faction = this.state.faction(factionId);
         if (faction.isPresent()) {
            for (String memberId : faction.get().memberZoneIds) {
               if (this.state.zone(memberId).map(z -> this.zoneSideContains(war, z, player)).orElse(false)) {
                  return memberId;
               }
            }
         }

         for (String allyId : allies(war, attacker)) {
            if (this.state.zone(allyId).map(z -> this.zoneSideContains(war, z, player)).orElse(false)) {
               return allyId;
            }
         }

         return zoneId;
      }
   }

   static int respawnDelaySeconds(int previousTeamDeaths) {
      return Math.min(300, 5 + 10 * previousTeamDeaths);
   }

   public void onPlayerDying(ServerPlayer player, DamageSource source) {
      War war = this.warOfParticipant(player.getUUID());
      if (war != null) {
         boolean holdsTotem = player.getMainHandItem().is(Items.TOTEM_OF_UNDYING) || player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
         if (!holdsTotem || source != null && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            boolean attacker = this.isSideMember(war, true, player.getUUID());
            if (source != null && source.getEntity() instanceof ServerPlayer killer && this.isSideMember(war, !attacker, killer.getUUID())) {
               this.state.addWarPoints(war, this.nationOf(war, !attacker, killer.getUUID()), 30);
            }

            WarTicker.SavedLoadout loadout = new WarTicker.SavedLoadout();
            Container inventory = player.getInventory();

            for (int i = 0; i < inventory.getContainerSize(); i++) {
               ItemStack stack = inventory.getItem(i);
               if (warBannerWarId(stack) != null) {
                  ServerLevel item = player.serverLevel();
                  if (item instanceof ServerLevel) {
                     ItemEntity itemx = new ItemEntity(item, player.getX(), player.getY() + 0.5, player.getZ(), stack.copy());
                     itemx.setDefaultPickUpDelay();
                     item.addFreshEntity(itemx);
                     this.bannerHolders.remove(warBannerWarId(stack) + "|" + (warBannerSide(stack) ? "A" : "D"));
                     loadout.items.add(ItemStack.EMPTY);
                     continue;
                  }
               }

               loadout.items.add(stack.copy());
            }

            loadout.xpLevels = player.experienceLevel;
            loadout.xpProgress = player.experienceProgress;
            inventory.clearContent();
            player.setExperienceLevels(0);
            player.setExperiencePoints(0);
            this.savedLoadouts.put(player.getUUID(), loadout);
            String teamKey = war.id + "|" + (attacker ? "A" : "D");
            int previous = this.teamDeaths.getOrDefault(teamKey, 0);
            this.teamDeaths.put(teamKey, previous + 1);
            WarTicker.PendingRespawn pending = new WarTicker.PendingRespawn();
            pending.warId = war.id;
            pending.attacker = attacker;
            pending.delaySeconds = respawnDelaySeconds(previous);
            this.pendingRespawns.put(player.getUUID(), pending);
         }
      }
   }

   public void onPlayerRespawned(ServerPlayer player) {
      this.restoreLoadout(player);
      WarTicker.PendingRespawn pending = this.pendingRespawns.get(player.getUUID());
      if (pending != null && !pending.waiting) {
         this.beginRespawnWait(player, pending);
      }
   }

   private void restoreLoadout(ServerPlayer player) {
      WarTicker.SavedLoadout loadout = this.savedLoadouts.remove(player.getUUID());
      if (loadout != null) {
         Container inventory = player.getInventory();

         for (int i = 0; i < loadout.items.size() && i < inventory.getContainerSize(); i++) {
            inventory.setItem(i, loadout.items.get(i));
         }

         player.setExperienceLevels(loadout.xpLevels);
         player.setExperiencePoints((int)(loadout.xpProgress * player.getXpNeededForNextLevel()));
      }
   }

   private void beginRespawnWait(ServerPlayer player, WarTicker.PendingRespawn pending) {
      pending.waiting = true;
      pending.releaseAt = System.currentTimeMillis() + pending.delaySeconds * 1000L;
      pending.previousMode = player.gameMode.getGameModeForPlayer();
      pending.dimension = player.level().dimension().location().toString();
      pending.anchor = player.position();
      player.setGameMode(GameType.SPECTATOR);
      pending.hologram = this.spawnHologram(player);
      this.sendSpectateState(player.level().getServer(), player, pending, true);
      player.sendSystemMessage(Msg.t("warmod.war.respawn.wait", String.valueOf(pending.delaySeconds)));
   }

   private void sendSpectateState(MinecraftServer server, ServerPlayer player, WarTicker.PendingRespawn pending, boolean active) {
      int targetId = -1;
      if (active && server != null) {
         List<Entity> targets = this.cameraTargets(server, player, pending);
         if (!targets.isEmpty()) {
            targetId = targets.get(Math.floorMod(pending.cycleIndex, targets.size())).getId();
         }
      }

      pending.lastSentTargetId = targetId;
      PacketDistributor.sendToPlayer(player, new SpectateStatePayload(active, targetId));
   }

   private ArmorStand spawnHologram(ServerPlayer player) {
      ServerLevel stand = player.serverLevel();
      if (stand instanceof ServerLevel) {
         var standx = new ArmorStand(stand, player.getX(), player.getY(), player.getZ()) {
            public boolean shouldSave() {
               return false;
            }
         };
         standx.setYRot(player.getYRot());
         standx.setCustomName(Component.literal(player.getGameProfile().getName()));
         standx.setCustomNameVisible(true);
         standx.setInvulnerable(true);
         standx.addTag("warmod_hologram");
         ItemStack head = new ItemStack(Items.PLAYER_HEAD);
         head.set(DataComponents.PROFILE, new ResolvableProfile(player.getGameProfile()));
         standx.setItemSlot(EquipmentSlot.HEAD, head);

         for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack armor = player.getItemBySlot(slot);
            if (!armor.isEmpty()) {
               standx.setItemSlot(slot, armor.copy());
            }
         }

         stand.addFreshEntity(standx);
         return standx;
      } else {
         return null;
      }
   }

   private void tickRespawnCameras(MinecraftServer server) {
      for (Entry<UUID, WarTicker.PendingRespawn> entry : this.pendingRespawns.entrySet()) {
         WarTicker.PendingRespawn pending = entry.getValue();
         if (pending.waiting) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
               List<Entity> targets = this.cameraTargets(server, player, pending);
               if (!targets.isEmpty()) {
                  Entity target = targets.get(Math.floorMod(pending.cycleIndex, targets.size()));
                  if (pending.povMode) {
                     if (player.getCamera() != target) {
                        player.setCamera(target);
                     }
                  } else {
                     if (player.getCamera() != player) {
                        player.setCamera(player);
                     }

                     if (NetworkRegistry.hasChannel(player.connection, SpectateStatePayload.TYPE.id())) {
                        if (target.getId() != pending.lastSentTargetId) {
                           this.sendSpectateState(server, player, pending, true);
                        }

                        if (player.level() != target.level() || player.position().distanceTo(target.position()) > 16.0) {
                           this.orbitAround(player, target);
                        }
                     } else {
                        this.orbitAround(player, target);
                     }
                  }
               }
            }
         }
      }
   }

   private void orbitAround(ServerPlayer player, Entity target) {
      if (target.level() instanceof ServerLevel level) {
         Vec3 focus = target.position().add(0.0, target.getEyeHeight() * 0.8, 0.0);
         Vec3 pos = focus.subtract(player.getLookAngle().scale(4.0));
         player.teleportTo(level, pos.x, pos.y, pos.z, Set.of(RelativeMovement.X_ROT, RelativeMovement.Y_ROT), 0.0F, 0.0F);
      }
   }

   public void cycleSpectate(ServerPlayer player, int direction) {
      WarTicker.PendingRespawn pending = this.pendingRespawns.get(player.getUUID());
      if (pending != null && pending.waiting) {
         MinecraftServer server = player.level().getServer();
         List<Entity> targets = this.cameraTargets(server, player, pending);
         if (!targets.isEmpty()) {
            if (direction == 0) {
               pending.povMode = !pending.povMode;
               if (!pending.povMode) {
                  player.setCamera(player);
               }
            } else {
               pending.cycleIndex = Math.floorMod(pending.cycleIndex + (direction >= 0 ? 1 : -1), targets.size());
               Entity target = targets.get(pending.cycleIndex);
               if (pending.povMode) {
                  player.setCamera(target);
               }

               this.sendSpectateState(server, player, pending, true);
               String name = target instanceof ServerPlayer p ? p.getGameProfile().getName() : player.getGameProfile().getName();
               player.sendSystemMessage(Msg.t("warmod.war.spectate.ok", name), true);
            }
         }
      }
   }

   private List<Entity> cameraTargets(MinecraftServer server, ServerPlayer player, WarTicker.PendingRespawn pending) {
      List<Entity> targets = new ArrayList<>();
      if (pending.hologram != null && !pending.hologram.isRemoved()) {
         targets.add(pending.hologram);
      }

      Optional<War> war = this.state.war(pending.warId);
      if (war.isPresent()) {
         for (ServerPlayer ally : server.getPlayerList().getPlayers()) {
            if (ally != player && this.isSideMember(war.get(), pending.attacker, ally.getUUID())) {
               targets.add(ally);
            }
         }
      }

      return targets;
   }

   public void onPlayerJoin(ServerPlayer player) {
      this.purgeStaleBanners(player);

      for (WarTicker.LeaderboardView view : this.leaderboards) {
         if (view.visible && view.eligible.contains(player.getUUID())) {
            this.sendLeaderboard(player, view);
         }
      }

      MinecraftServer server = player.level().getServer();
      if (server != null) {
         for (War war : this.state.wars()) {
            this.giveWarBanners(server, war);
         }
      }

      WarTicker.PendingRespawn pending = this.pendingRespawns.get(player.getUUID());
      if (pending != null && !pending.waiting) {
         this.restoreLoadout(player);
         this.beginRespawnWait(player, pending);
      } else if (pending != null) {
         if (System.currentTimeMillis() >= pending.releaseAt) {
            this.releaseRespawn(player.level().getServer(), player, pending);
            this.pendingRespawns.remove(player.getUUID());
         } else {
            player.setGameMode(GameType.SPECTATOR);
            this.sendSpectateState(player.level().getServer(), player, pending, true);
         }
      }
   }

   public boolean spectate(ServerPlayer player, ServerPlayer target) {
      WarTicker.PendingRespawn pending = this.pendingRespawns.get(player.getUUID());
      if (pending != null && pending.waiting) {
         Optional<War> war = this.state.war(pending.warId);
         if (!war.isEmpty() && this.isSideMember(war.get(), pending.attacker, target.getUUID())) {
            List<Entity> targets = this.cameraTargets(player.level().getServer(), player, pending);
            int index = targets.indexOf(target);
            if (index >= 0) {
               pending.cycleIndex = index;
            }

            if (pending.povMode) {
               player.setCamera(target);
            }

            this.sendSpectateState(player.level().getServer(), player, pending, true);
            player.sendSystemMessage(Msg.t("warmod.war.spectate.ok", target.getGameProfile().getName()));
            return true;
         } else {
            player.sendSystemMessage(Msg.err("warmod.war.spectate.not_ally", target.getGameProfile().getName()));
            return false;
         }
      } else {
         player.sendSystemMessage(Msg.err("warmod.war.spectate.not_waiting"));
         return false;
      }
   }

   private War warOfParticipant(UUID player) {
      for (War war : this.state.wars()) {
         if (war.battle != null && war.battle.started && (this.isSideMember(war, true, player) || this.isSideMember(war, false, player))) {
            return war;
         }
      }

      return null;
   }

   private void tickRespawns(MinecraftServer server) {
      long now = System.currentTimeMillis();
      Iterator<Entry<UUID, WarTicker.PendingRespawn>> it = this.pendingRespawns.entrySet().iterator();

      while (it.hasNext()) {
         Entry<UUID, WarTicker.PendingRespawn> entry = it.next();
         WarTicker.PendingRespawn pending = entry.getValue();
         if (pending.waiting) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
               if (now >= pending.releaseAt) {
                  this.releaseRespawn(server, player, pending);
                  it.remove();
               } else {
                  player.sendSystemMessage(Msg.t("warmod.war.respawn.countdown", String.valueOf((pending.releaseAt - now + 999L) / 1000L)), true);
               }
            }
         }
      }
   }

   private void releaseRespawn(MinecraftServer server, ServerPlayer player, WarTicker.PendingRespawn pending) {
      if (pending.hologram != null) {
         pending.hologram.discard();
      }

      player.setCamera(player);
      this.sendSpectateState(server, player, pending, false);
      ServerLevel level = levelOf(server, pending.dimension);
      if (level != null && pending.anchor != null) {
         for (ArmorStand stand : level.getEntitiesOfClass(
            ArmorStand.class,
            new AABB(pending.anchor, pending.anchor).inflate(4.0),
            s -> s.getTags().contains("warmod_hologram") && player.getGameProfile().getName().equals(s.getName().getString())
         )) {
            stand.discard();
         }

         player.teleportTo(level, pending.anchor.x, pending.anchor.y, pending.anchor.z, Set.of(), player.getYRot(), player.getXRot());
      }

      player.setGameMode(pending.previousMode != null ? pending.previousMode : GameType.SURVIVAL);
      player.sendSystemMessage(Msg.t("warmod.war.respawn.go"));
   }

   public void tick(MinecraftServer server) {
      this.tickRespawnCameras(server);
      if (++this.captureParticleTicker >= 5) {
         this.captureParticleTicker = 0;
         this.tickCaptureAreaParticles(server);
      }

      if (++this.tickCounter >= 20) {
         this.tickCounter = 0;
         this.tickRespawns(server);
         this.tickLeaderboards(server);
         long now = System.currentTimeMillis();

         for (War war : new ArrayList<>(this.state.wars())) {
            War.Battle battle = war.battle;
            if (battle != null) {
               if (!battle.started && now >= battle.startAt) {
                  this.state.markBattleStarted(war);
                  broadcast(server, Msg.t("warmod.war.battle.begun", this.sideName(war, true), this.sideName(war, false)));
                  playWarHorn(server);
                  this.giveWarBanners(server, war);
               }

               if (battle.started && !this.overlaysDrawn.contains(war.id)) {
                  this.overlaysDrawn.add(war.id);
                  this.renderOverlays(war);
               }

               if (battle.started && ++this.overlayRefresh % 30 == 0 && this.overlaysDrawn.contains(war.id)) {
                  this.renderOverlays(war);
               }

               if (battle.started && now >= battle.startAt + battle.durationMillis) {
                  this.endBattle(server, war);
               }
            }
         }

         this.tickCaptures(server);
         this.tickBannerHolders(server);
         this.tickLooseBanners(server);
         this.tickCapitalWeakness(server);
      }
   }

   private void tickCaptureAreaParticles(MinecraftServer server) {
      for (WarTicker.Capture capture : this.captures.values()) {
         ServerLevel level = levelOf(server, capture.dimension);
         if (level != null) {
            drawCaptureArea(level, capture.pos);
         }
      }
   }

   private static final double AREA_RING_SPACING = 2.0;
   private static final int AREA_CAP_STRIDE = 2;
   private static final double AREA_WALL_HEIGHT = 3.0;
   private static final double AREA_VIEW_DISTANCE = 96.0;

   /**
    * Dibuja el borde del área de captura como una pared continua de partículas, igual que
    * '/nation border'. Las partículas se envían a cada jugador por separado y con la marca de larga
    * distancia: la variante global solo llega a 32 bloques, así que el anillo (a 50 del banner) se
    * veía a trozos y aparecía y desaparecía al moverse.
    */
   private static void drawCaptureArea(ServerLevel level, BlockPos center) {
      double cx = center.getX() + 0.5;
      double cz = center.getZ() + 0.5;
      double topY = center.getY() + COMBAT_AREA_VERTICAL_RANGE + 0.5;
      double bottomY = center.getY() - COMBAT_AREA_VERTICAL_RANGE + 0.5;
      List<ServerPlayer> viewers = level.getPlayers(player -> {
         double dx = player.getX() - cx;
         double dz = player.getZ() - cz;
         return dx * dx + dz * dz <= AREA_VIEW_DISTANCE * AREA_VIEW_DISTANCE;
      });
      if (viewers.isEmpty()) {
         return;
      }

      int points = Math.max(8, (int)Math.round(2.0 * Math.PI * COMBAT_AREA_RADIUS / AREA_RING_SPACING));

      for (int i = 0; i < points; i++) {
         double angle = 2.0 * Math.PI * i / points;
         double x = cx + COMBAT_AREA_RADIUS * Math.cos(angle);
         double z = cz + COMBAT_AREA_RADIUS * Math.sin(angle);
         boolean cap = i % AREA_CAP_STRIDE == 0;

         for (ServerPlayer viewer : viewers) {
            double base = Math.min(topY, Math.max(bottomY, viewer.getY()));

            for (double dy = 0.5; dy <= AREA_WALL_HEIGHT; dy++) {
               spawnAreaParticle(level, viewer, x, base + dy, z);
            }

            if (cap) {
               spawnAreaParticle(level, viewer, x, topY, z);
               spawnAreaParticle(level, viewer, x, bottomY, z);
            }
         }
      }
   }

   private static void spawnAreaParticle(ServerLevel level, ServerPlayer viewer, double x, double y, double z) {
      level.sendParticles(viewer, ParticleTypes.SOUL_FIRE_FLAME, true, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
   }

   private void tickCapitalWeakness(MinecraftServer server) {
      for (War war : this.state.wars()) {
         if (war.practice) {
            continue;
         }

         for (boolean side : new boolean[]{true, false}) {
            for (Zone zone : this.sideZones(war, side)) {
               if (zone.capitalRegion != null && this.capitalLost(war, zone)) {
                  for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                     if (this.zoneSideContains(war, zone, player.getUUID())) {
                        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0, true, false, true));
                     }
                  }
               }
            }
         }
      }
   }

   /** ¿Se pelea la capital de alguien en esta batalla? Es lo que la hace durar el doble. */
   private boolean battleTouchesCapital(War war) {
      if (war.battle == null) {
         return false;
      }

      for (String ref : war.battle.regions) {
         Optional<WarTicker.RegionTarget> target = this.resolveRegion(ref);
         if (target.isPresent() && target.get().region().equals(target.get().zone().capitalRegion)) {
            return true;
         }
      }

      return false;
   }

   private boolean capitalLost(War war, Zone zone) {
      if (!zone.regions.containsKey(zone.capitalRegion)) {
         return true;
      } else {
         WarTicker.GroundState ground = this.grounds.get(war.id);
         return ground != null && Boolean.TRUE.equals(ground.regions.get(zone.id + ":" + zone.capitalRegion));
      }
   }

   private void giveWarBanners(MinecraftServer server, War war) {
      this.giveSideBannerIfDue(server, war, true);
      this.giveSideBannerIfDue(server, war, false);
   }

   private void giveSideBannerIfDue(MinecraftServer server, War war, boolean side) {
      if (war.battle != null && war.battle.started) {
         if (this.sideAttacksAnyRegion(war, side)) {
            Set<Boolean> given = this.bannersGiven.computeIfAbsent(war.id, k -> new HashSet<>());
            if (!given.contains(side)) {
               List<ServerPlayer> members = new ArrayList<>();

               for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                  if (this.isSideMember(war, side, player.getUUID())) {
                     members.add(player);
                  }
               }

               if (!members.isEmpty()) {
                  ServerPlayer receiver = members.get(members.size() == 1 ? 0 : randomIndex(server, members.size()));
                  given.add(side);
                  deliverBanner(
                     receiver,
                     this.warBannerItem(receiver.registryAccess(), war, side),
                     "warmod.war.banner_given",
                     "warmod.war.banner_given.dropped"
                  );
               }
            }
         }
      }
   }

   private static int randomIndex(MinecraftServer server, int bound) {
      return server.overworld().getRandom().nextInt(bound);
   }

   static final long LOOSE_BANNER_REROLL_MILLIS = 60000L;
   private final Map<String, Long> looseBannerSince = new HashMap<>();

   /**
    * Un estandarte tirado en el suelo vuelve al bando al que pertenece si nadie lo recoge en un
    * minuto, en vez de quedarse ahí hasta desaparecer solo a los cinco. Se cuenta por bando y no por
    * entidad, así que recogerlo reinicia el reloj y volver a soltarlo empieza de cero.
    */
   private void tickLooseBanners(MinecraftServer server) {
      boolean anyBattle = false;

      for (War war : this.state.wars()) {
         if (war.battle != null && war.battle.started) {
            anyBattle = true;
            break;
         }
      }

      // Recorrer las entidades de todos los mundos cada segundo no sale gratis en un servidor con
      // muchos objetos por el suelo, y sin batalla en curso no hay nada que rehacer.
      if (!anyBattle) {
         this.looseBannerSince.clear();
         return;
      }

      long now = System.currentTimeMillis();
      Map<String, List<ItemEntity>> loose = new HashMap<>();

      for (ServerLevel level : server.getAllLevels()) {
         for (ItemEntity item : level.getEntities(EntityTypeTest.forClass(ItemEntity.class), e -> isWarBannerItem(e.getItem()))) {
            String warId = warBannerWarId(item.getItem());
            War war = this.state.war(warId).orElse(null);
            if (war != null && war.battle != null && war.battle.started) {
               loose.computeIfAbsent(warId + "|" + (warBannerSide(item.getItem()) ? "A" : "D"), k -> new ArrayList<>()).add(item);
            }
         }
      }

      // Si alguien lleva el estandarte encima, lo del suelo es una copia suelta y no hay abandono que
      // resolver. Sobre todo con un enemigo: repartirlo le dejaría el suyo y pondría un segundo en
      // juego, que es justo lo contrario de lo que se busca.
      Set<String> held = this.heldBannerKeys(server);
      this.looseBannerSince.keySet().retainAll(loose.keySet());
      this.looseBannerSince.keySet().removeAll(held);

      for (Entry<String, List<ItemEntity>> entry : loose.entrySet()) {
         if (!held.contains(entry.getKey())) {
            long since = this.looseBannerSince.computeIfAbsent(entry.getKey(), k -> now);
            if (now - since >= LOOSE_BANNER_REROLL_MILLIS && this.rerollLooseBanner(server, entry.getKey(), entry.getValue())) {
               this.looseBannerSince.remove(entry.getKey());
            }
         }
      }
   }

   /** Claves "guerra|bando" de los estandartes que ahora mismo lleva alguien encima. */
   private Set<String> heldBannerKeys(MinecraftServer server) {
      Set<String> held = new HashSet<>();

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         Container inventory = player.getInventory();

         for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            String warId = warBannerWarId(stack);
            if (warId != null) {
               held.add(warId + "|" + (warBannerSide(stack) ? "A" : "D"));
            }
         }
      }

      return held;
   }

   /** @return false si no hay nadie del bando conectado, para volver a intentarlo más adelante. */
   private boolean rerollLooseBanner(MinecraftServer server, String key, List<ItemEntity> onTheGround) {
      int split = key.lastIndexOf(124);
      War war = this.state.war(key.substring(0, split)).orElse(null);
      if (war == null) {
         return true;
      }

      boolean side = "A".equals(key.substring(split + 1));
      List<ServerPlayer> members = new ArrayList<>();

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (this.isSideMember(war, side, player.getUUID())) {
            members.add(player);
         }
      }

      if (members.isEmpty()) {
         return false;
      } else {
         ItemStack stack = onTheGround.get(0).getItem().copy();
         stack.setCount(1);

         // Se retiran todas las copias sueltas y se reparte una sola, para que rehacerlo no duplique
         // el estandarte si por lo que fuera hubiera más de una en el suelo.
         for (ItemEntity item : onTheGround) {
            item.discard();
         }

         this.droppedBanners.remove(key);
         ServerPlayer receiver = members.get(members.size() == 1 ? 0 : randomIndex(server, members.size()));
         deliverBanner(receiver, stack, "warmod.war.banner.rerolled", "warmod.war.banner.rerolled.dropped");
         this.notifySide(server, war, side, Msg.info("warmod.war.banner.rerolled.side", receiver.getGameProfile().getName()), false);
         return true;
      }
   }

   private boolean sideAttacksAnyRegion(War war, boolean side) {
      for (Entry<String, Boolean> entry : this.ground(war).regions.entrySet()) {
         Optional<WarTicker.RegionTarget> target = this.resolveRegion(entry.getKey());
         if (!target.isEmpty()) {
            boolean atk = this.atkForZone(war, target.get().zone());
            if ((entry.getValue() ? !atk : atk) == side) {
               return true;
            }
         }
      }

      return false;
   }

   private WarTicker.GroundState ground(War war) {
      return this.grounds.computeIfAbsent(war.id, k -> {
         WarTicker.GroundState ground = new WarTicker.GroundState();
         if (war.battle != null) {
            for (String ref : war.battle.regions) {
               this.canonicalRef(ref).ifPresent(canonical -> ground.regions.put(canonical, false));
            }
         }

         return ground;
      });
   }

   private Optional<String> canonicalRef(String ref) {
      return this.resolveRegion(ref).map(t -> t.zone().id + ":" + t.region());
   }

   private List<Zone> sideZones(War war, boolean attacker) {
      List<Zone> zones = new ArrayList<>();
      String zoneId = attacker ? war.attackerZoneId : war.defenderZoneId;
      if (zoneId != null) {
         this.state.zone(zoneId).ifPresent(z -> this.addWithColonies(war, zones, z));
      }

      String factionId = attacker ? war.attackerFactionId : war.defenderFactionId;
      this.state.faction(factionId).ifPresent(f -> {
         for (String memberId : f.memberZoneIds) {
            this.state.zone(memberId).ifPresent(z -> this.addWithColonies(war, zones, z));
         }
      });

      for (String allyId : allies(war, attacker)) {
         this.state.zone(allyId).ifPresent(z -> this.addWithColonies(war, zones, z));
      }

      return zones;
   }

   /** Añade la zona y sus colonias, saltándose las que se hayan salido de la guerra. */
   private void addWithColonies(War war, List<Zone> zones, Zone zone) {
      if (this.state.hasSeceded(war, zone.id)) {
         return;
      }

      zones.add(zone);
      for (Zone colony : this.state.coloniesOf(zone.id)) {
         if (!this.state.hasSeceded(war, colony.id)) {
            zones.add(colony);
         }
      }
   }

   private List<String> adjacentRegionRefs(War war, Zone zone, String region) {
      Set<Long> frontier = new HashSet<>();

      for (long key : zone.regions.getOrDefault(region, Set.of())) {
         for (long neighbor : ChunkSets.neighbors(key)) {
            frontier.add(neighbor);
         }
      }

      boolean ownerSide = !this.atkForZone(war, zone);
      List<String> refs = new ArrayList<>();

      for (Zone other : this.sideZones(war, ownerSide)) {
         if (other.world.equals(zone.world)) {
            for (Entry<String, Set<Long>> entry : other.regions.entrySet()) {
               if (other != zone || !entry.getKey().equals(region)) {
                  for (long key : entry.getValue()) {
                     if (frontier.contains(key)) {
                        refs.add(other.id + ":" + entry.getKey());
                        break;
                     }
                  }
               }
            }
         }
      }

      return refs;
   }

   private void refreshGround(MinecraftServer server, War war) {
      WarTicker.GroundState ground = this.ground(war);
      Set<String> reachable = new LinkedHashSet<>();

      for (String ref : war.battle.regions) {
         this.canonicalRef(ref).ifPresent(reachable::add);
      }

      for (Entry<String, Boolean> entry : ground.regions.entrySet()) {
         if (entry.getValue()) {
            reachable.add(entry.getKey());
            this.resolveRegion(entry.getKey()).ifPresent(t -> reachable.addAll(this.adjacentRegionRefs(war, t.zone(), t.region())));
         }
      }

      Iterator<Entry<String, Boolean>> it = ground.regions.entrySet().iterator();

      while (it.hasNext()) {
         Entry<String, Boolean> entryx = it.next();
         if (!entryx.getValue() && !reachable.contains(entryx.getKey())) {
            this.closeRegion(server, war, entryx.getKey());
            it.remove();
         }
      }

      for (String ref : reachable) {
         if (!ground.regions.containsKey(ref)) {
            ground.regions.put(ref, false);
            this.resolveRegion(ref).ifPresent(t -> broadcast(server, Msg.t("warmod.war.ground.opened", t.region(), t.zone().displayName)));
         }
      }

      this.renderOverlays(war);
      this.giveWarBanners(server, war);
   }

   private void closeRegion(MinecraftServer server, War war, String ref) {
      this.resolveRegion(ref).ifPresent(t -> {
         WarTicker.Capture capture = this.captures.remove(captureKey(war, t.zone(), t.region()));
         if (capture != null) {
            capture.bar.removeAllPlayers();
            this.destroyCaptureBanner(server, capture);
            this.giveBannerToSide(server, capture, t.chunks());
         }

         this.bridge.clearBattleOverlays(war.id + "_" + slug(ref));
         broadcast(server, Msg.t("warmod.war.ground.closed", t.region(), t.zone().displayName));
      });
   }

   static String warBannerWarId(ItemStack stack) {
      CustomData data = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      if (data == null) {
         return null;
      }

      // En 1.21.1 getString devuelve "" cuando la clave no está, no un Optional vacío.
      String warId = data.copyTag().getString("warmod_war");
      return warId.isEmpty() ? null : warId;
   }

   private static boolean warBannerSide(ItemStack stack) {
      CustomData data = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      // getBoolean en 1.21.1 devuelve false si la clave no está, así que el valor por defecto
      // (true) hay que reponerlo mirando si existe.
      return data == null || !data.copyTag().contains("warmod_atk") || data.copyTag().getBoolean("warmod_atk");
   }

   private ItemStack warBannerItem(Provider registries, War war, boolean side) {
      BannerData data = this.sideBanner(war, side).data();
      DyeColor base = data == null ? DyeColor.RED : DyeColor.byName(data.baseColor(), DyeColor.RED);
      ItemStack banner = new ItemStack(BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(base.getSerializedName() + "_banner")));
      if (data != null && !data.layers().isEmpty()) {
         HolderLookup.RegistryLookup<BannerPattern> lookup = registries.lookupOrThrow(Registries.BANNER_PATTERN);
         List<Layer> layers = new ArrayList<>();

         for (BannerData.Layer layer : data.layers()) {
            lookup.get(ResourceKey.create(Registries.BANNER_PATTERN, ResourceLocation.fromNamespaceAndPath("minecraft", layer.pattern())))
               .ifPresent(pattern -> layers.add(new Layer(pattern, DyeColor.byName(layer.color(), DyeColor.WHITE))));
         }

         if (!layers.isEmpty()) {
            banner.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers(List.copyOf(layers)));
         }
      }

      banner.set(DataComponents.CUSTOM_NAME, Msg.t("warmod.war.banner_item"));
      CustomData.update(DataComponents.CUSTOM_DATA, banner, tag -> {
         tag.putString("warmod_war", war.id);
         tag.putBoolean("warmod_atk", side);
      });
      return banner;
   }

   private void tickBannerHolders(MinecraftServer server) {
      for (War war : this.state.wars()) {
         if (war.battle != null && war.battle.started) {
            this.checkBannerHolder(server, war, true);
            this.checkBannerHolder(server, war, false);
         }
      }
   }

   private void checkBannerHolder(MinecraftServer server, War war, boolean side) {
      ServerPlayer holder = null;

      label90:
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         Container inventory = player.getInventory();

         for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (war.id.equals(warBannerWarId(stack)) && warBannerSide(stack) == side) {
               holder = player;
               break label90;
            }
         }
      }

      String key = war.id + "|" + (side ? "A" : "D");
      if (holder == null) {
         UUID previousId = this.bannerHolders.get(key);
         if (previousId != null && !this.isSideMember(war, side, previousId)) {
            ServerPlayer previous = server.getPlayerList().getPlayer(previousId);
            if (previous != null && previous.isAlive()) {
               ItemStack recovered = this.recoverBannerNear(previous, war.id, side);
               if (recovered != null) {
                  if (!previous.getInventory().add(recovered)) {
                     previous.drop(recovered, true, false);
                  }

                  previous.containerMenu.sendAllDataToRemote();
                  previous.sendSystemMessage(Msg.err("warmod.war.banner.stuck"), true);
               }
            }
         }
      } else {
         UUID previous = this.bannerHolders.get(key);
         if (!holder.getUUID().equals(previous)) {
            this.bannerHolders.put(key, holder.getUUID());
            boolean holderInOwnSide = this.isSideMember(war, side, holder.getUUID());
            boolean holderInEnemySide = this.isSideMember(war, !side, holder.getUUID());
            boolean previousWasEnemy = previous != null && !this.isSideMember(war, side, previous);
            String name = holder.getGameProfile().getName();
            if (!holderInOwnSide) {
               this.notifySide(server, war, side, Msg.err("warmod.war.banner.enemy_holds", name), false);
               if (holderInEnemySide) {
                  this.notifySide(server, war, !side, Msg.ok("warmod.war.banner.we_hold_enemy", name), true);
               }
            } else if (previousWasEnemy) {
               this.notifySide(server, war, side, Msg.ok("warmod.war.banner.recovered", name), true);
               this.notifySide(server, war, !side, Msg.err("warmod.war.banner.lost_enemy", name), false);
            }
         }
      }
   }

   private ItemStack recoverBannerNear(ServerPlayer player, String warId, boolean side) {
      PlayerEnderChestContainer ender = player.getEnderChestInventory();

      for (int i = 0; i < ender.getContainerSize(); i++) {
         ItemStack stack = ender.getItem(i);
         if (warId.equals(warBannerWarId(stack)) && warBannerSide(stack) == side) {
            ender.setItem(i, ItemStack.EMPTY);
            return stack;
         }
      }

      ServerLevel var16 = player.serverLevel();
      if (!(var16 instanceof ServerLevel)) {
         return null;
      } else {
         ServerLevel level = var16;
         Iterator var17 = var16.getEntitiesOfClass(
               ItemEntity.class, player.getBoundingBox().inflate(8.0), e -> warId.equals(warBannerWarId(e.getItem())) && warBannerSide(e.getItem()) == side
            )
            .iterator();
         if (var17.hasNext()) {
            ItemEntity item = (ItemEntity)var17.next();
            ItemStack stack = item.getItem().copy();
            item.discard();
            return stack;
         } else {
            BlockPos base = player.blockPosition();

            for (int cx = base.getX() - 8 >> 4; cx <= base.getX() + 8 >> 4; cx++) {
               for (int cz = base.getZ() - 8 >> 4; cz <= base.getZ() + 8 >> 4; cz++) {
                  LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                  if (chunk != null) {
                     for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                        if (blockEntity instanceof Container container && blockEntity.getBlockPos().closerThan(base, 10.0)) {
                           for (int ix = 0; ix < container.getContainerSize(); ix++) {
                              ItemStack stack = container.getItem(ix);
                              if (warId.equals(warBannerWarId(stack)) && warBannerSide(stack) == side) {
                                 container.setItem(ix, ItemStack.EMPTY);
                                 blockEntity.setChanged();
                                 return stack;
                              }
                           }
                        }
                     }
                  }
               }
            }

            return null;
         }
      }
   }

   private void notifySide(MinecraftServer server, War war, boolean side, Component message, boolean goodNews) {
      Holder<SoundEvent> sound = Holder.direct(goodNews ? SoundEvents.PLAYER_LEVELUP : SoundEvents.BELL_BLOCK);

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (this.isSideMember(war, side, player.getUUID())) {
            player.sendSystemMessage(message);
            player.connection
               .send(
                  new ClientboundSoundPacket(
                     sound,
                     SoundSource.PLAYERS,
                     player.getX(),
                     player.getY(),
                     player.getZ(),
                     1.0F,
                     goodNews ? 1.3F : 0.7F,
                     player.level().getRandom().nextLong()
                  )
               );
         }
      }
   }

   private void renderOverlays(War war) {
      long endsAt = war.battle.startAt + war.battle.durationMillis;

      for (Entry<String, Boolean> entry : this.ground(war).regions.entrySet()) {
         String ref = entry.getKey();
         boolean taken = entry.getValue();
         this.resolveRegion(ref)
            .ifPresent(
               target -> {
                  boolean atk = this.atkForZone(war, target.zone());
                  this.bridge
                     .showBattleOverlay(
                        war.id + "_" + slug(ref),
                        target.zone(),
                        target.chunks(),
                        target.region() + ": " + this.sideName(war, atk) + " vs " + this.sideName(war, !atk),
                        this.bridge.battleDescription(this.sideFlags(war, atk), this.sideFlags(war, !atk), endsAt),
                        taken
                     );
               }
            );
      }
   }

   boolean atkForZone(War war, Zone zone) {
      if (war.defenderZoneId != null && war.defenderZoneId.equals(zone.id)) {
         return true;
      }

      String anchor = zone.isColony() ? zone.parentZoneId : zone.id;
      if (war.defenderZoneId != null && war.defenderZoneId.equals(anchor)) {
         return true;
      } else {
         return this.state.faction(war.defenderFactionId).map(f -> f.memberZoneIds.contains(anchor)).orElse(false) ? true : allies(war, false).contains(anchor);
      }
   }

   /** Las banderas que el Dynmap enseña por bando: solo las de quien pelea la batalla en curso. */
   private List<DynmapBridge.SideFlag> sideFlags(War war, boolean atk) {
      List<DynmapBridge.SideFlag> flags = new ArrayList<>();
      String front = war.battle != null ? war.battle.front : null;
      String factionId = atk ? war.attackerFactionId : war.defenderFactionId;
      if (factionId != null && !this.state.inFront(war, factionId, atk, front)) {
         factionId = null;
      }

      if (factionId != null) {
         this.state.faction(factionId).ifPresent(faction -> {
            BannerData data = faction.banner;
            String key = "faction_" + faction.id;
            if (data == null) {
               Zone founder = this.state.zone(faction.founderZoneId).orElse(null);
               if (founder != null) {
                  data = founder.banner;
                  key = founder.id;
               }
            }

            flags.add(new DynmapBridge.SideFlag(key, data, faction.displayName));
         });
      } else {
         String zoneId = atk ? war.attackerZoneId : war.defenderZoneId;
         if (zoneId != null && this.state.inFront(war, zoneId, atk, front) && !this.state.hasSeceded(war, zoneId)) {
            this.state.zone(zoneId).ifPresent(z -> flags.add(new DynmapBridge.SideFlag(z.id, z.banner, z.displayName)));
         }
      }

      for (String allyId : allies(war, atk)) {
         if (this.state.inFront(war, allyId, atk, front) && !this.state.hasSeceded(war, allyId)) {
            this.state.zone(allyId).ifPresent(z -> flags.add(new DynmapBridge.SideFlag(z.id, z.banner, z.displayName)));
         }
      }

      return flags;
   }

   private WarTicker.SideBanner sideBanner(War war, boolean atk) {
      String factionId = atk ? war.attackerFactionId : war.defenderFactionId;
      if (factionId != null) {
         Faction faction = this.state.faction(factionId).orElse(null);
         if (faction != null && faction.banner != null) {
            return new WarTicker.SideBanner("faction_" + faction.id, faction.banner);
         }
      }

      Zone zone = this.sideBannerZone(war, atk);
      return zone == null ? new WarTicker.SideBanner(null, null) : new WarTicker.SideBanner(zone.id, zone.banner);
   }

   private Zone sideBannerZone(War war, boolean atk) {
      String zoneId = atk ? war.attackerZoneId : war.defenderZoneId;
      if (zoneId != null) {
         return this.state.zone(zoneId).orElse(null);
      } else {
         String factionId = atk ? war.attackerFactionId : war.defenderFactionId;
         return this.state.faction(factionId).flatMap(f -> this.state.zone(f.founderZoneId)).orElse(null);
      }
   }

   /**
    * Anota algo remarcable: va a la crónica de la guerra y, si hay una batalla en marcha, también a
    * ella. Lo que da sentido a una batalla es lo que se ganó o se perdió en ella.
    */
   private void logBattleEvent(War war, String message) {
      this.state.logWarEvent(war, message);
      if (war.battle != null && war.battle.started) {
         this.battleHighlights.computeIfAbsent(war.id, k -> new ArrayList<>()).add(message);
      }
   }

   private void endBattle(MinecraftServer server, War war) {
      if (com.warmod.contract.ContractService.get() != null) {
         com.warmod.contract.ContractService.get().onBattleEnded(server, war);
      }

      if (war.battle != null) {
         WarRecord.BattleRecord record = new WarRecord.BattleRecord();
         record.highlights.addAll(this.battleHighlights.getOrDefault(war.id, List.of()));
         record.forCapital = this.battleTouchesCapital(war);
         record.foughtAt = war.battle.startAt;
         record.foughtAtServerDate = CalendarApi.currentDateString();
         record.durationMillis = Math.max(0L, System.currentTimeMillis() - war.battle.startAt);
         record.deaths = this.teamDeaths.getOrDefault(war.id + "|A", 0) + this.teamDeaths.getOrDefault(war.id + "|D", 0);
         record.participants.add(this.sideName(war, true));
         record.participants.add(this.sideName(war, false));

         for (String allyId : allies(war, true)) {
            this.state.zone(allyId).ifPresent(z -> record.participants.add(z.displayName));
         }

         for (String allyId : allies(war, false)) {
            this.state.zone(allyId).ifPresent(z -> record.participants.add(z.displayName));
         }

         this.state.recordBattle(war, record);
      }

      this.battleHighlights.remove(war.id);

      WarTicker.GroundState ground = this.grounds.get(war.id);
      if (ground != null && !war.practice) {
         for (Entry<String, Boolean> entry : new ArrayList<>(ground.regions.entrySet())) {
            if (entry.getValue()) {
               this.resolveRegion(entry.getKey()).ifPresent(target -> this.transferConquest(server, war, target));
            }
         }

         for (boolean side : new boolean[]{true, false}) {
            for (Zone zone : this.sideZones(war, side)) {
               if (zone.chunks.isEmpty() && !zone.isColony() && zone.factionId != null) {
                  this.logBattleEvent(war, Msg.raw("warmod.war.history.event.territory_lost", zone.displayName));
               }
            }
         }
      }

      this.clearBattleRuntime(server, war);
      this.state.cancelBattle(war);
      broadcast(server, Msg.t("warmod.war.battle.ended", this.sideName(war, true), this.sideName(war, false)));
   }

   private void transferConquest(MinecraftServer server, War war, WarTicker.RegionTarget target) {
      boolean atk = this.atkForZone(war, target.zone());
      String zoneId = atk ? war.attackerZoneId : war.defenderZoneId;
      String factionId = atk ? war.attackerFactionId : war.defenderFactionId;
      Zone attackerZone = zoneId != null ? this.state.zone(zoneId).orElse(null) : null;
      Faction attackerFaction = factionId != null ? this.state.faction(factionId).orElse(null) : null;
      Zone destination = attackerZone;
      if (attackerZone == null && attackerFaction != null && attackerFaction.memberZoneIds.size() == 1) {
         destination = this.state.zone(attackerFaction.memberZoneIds.iterator().next()).orElse(null);
      }

      int taken = this.state.conquerRegion(war, target.zone(), target.region(), destination, destination == null ? factionId : null);
      if (taken != 0) {
         if (destination != null) {
            broadcast(server, Msg.t("warmod.war.capture.done", target.region(), target.zone().displayName, destination.displayName));
         } else {
            broadcast(server, Msg.t("warmod.war.capture.done_pending", target.region(), target.zone().displayName, this.sideName(war, atk)));
            if (attackerFaction != null) {
               Zone founder = this.state.zone(attackerFaction.founderZoneId).orElse(null);
               if (founder != null) {
                  Component notice = Msg.t("warmod.war.capture.assign_hint", target.region(), war.id);

                  for (UUID leader : founder.leaders) {
                     ServerPlayer p = server.getPlayerList().getPlayer(leader);
                     if (p != null) {
                        p.sendSystemMessage(notice);
                     }
                  }
               }
            }
         }
      }
   }

   private void tickCaptures(MinecraftServer server) {
      Iterator<Entry<String, WarTicker.Capture>> it = this.captures.entrySet().iterator();

      while (it.hasNext()) {
         WarTicker.Capture capture = it.next().getValue();
         War.Battle battle = capture.war.battle;
         if (battle != null && battle.started) {
            ServerLevel level = levelOf(server, capture.dimension);
            if (level != null) {
               boolean bannerPresent = level.isLoaded(capture.pos) && level.getBlockState(capture.pos).getBlock() instanceof AbstractBannerBlock;
               if (!bannerPresent
                  && !capture.seen
                  && capture.altPos != null
                  && level.isLoaded(capture.altPos)
                  && level.getBlockState(capture.altPos).getBlock() instanceof AbstractBannerBlock) {
                  capture.pos = capture.altPos;
                  bannerPresent = true;
               }

               if (bannerPresent) {
                  capture.seen = true;
                  Set<Long> regionChunks = capture.zone.regions.get(capture.region);
                  if (regionChunks == null) {
                     capture.bar.removeAllPlayers();
                     it.remove();
                  } else {
                     List<ServerPlayer> holders = this.sideMembersInside(server, capture.war, !capture.atk, capture.dimension, capture.pos);
                     List<ServerPlayer> takers = this.sideMembersInside(server, capture.war, capture.atk, capture.dimension, capture.pos);

                     // Para frenar la captura no basta con presentarse: hay que igualar en número a los
                     // atacantes que están dentro. Estando en inferioridad se sigue perdiendo terreno.
                     if (holders.isEmpty() || holders.size() < takers.size()) {
                        capture.contestedSeconds = 0;
                     } else {
                        capture.contestedSeconds++;

                        for (ServerPlayer holder : holders) {
                           int seconds = this.holdSeconds.merge(holder.getUUID(), 1, Integer::sum);
                           if (seconds >= 60) {
                              this.holdSeconds.put(holder.getUUID(), 0);
                              this.state.addWarPoints(capture.war, this.nationOf(capture.war, !capture.atk, holder.getUUID()), 5);
                           }
                        }
                     }

                     // La disputa tarda un poco en frenar la captura, y el margen es del bando: lo que
                     // cuenta es que se aguante sin interrupción, no quién esté. Así relevarse no regala
                     // tiempo al atacante ni obliga al que entra después a esperar de nuevo.
                     capture.paused = capture.contestedSeconds >= CAPTURE_CONTEST_DELAY_SECONDS;
                     if (!capture.paused) {
                        capture.seconds++;
                     }

                     this.updateBar(server, capture);
                     if (capture.seconds * 1000L >= battle.captureMillis) {
                        it.remove();
                        this.completeCapture(server, capture);
                        if (capture.war.battle == null) {
                           break;
                        }
                     }
                  }
               } else if (!capture.seen) {
                  it.remove();
                  capture.bar.removeAllPlayers();
               } else {
                  this.resetCapture(server, capture, null);
                  it.remove();
               }
            }
         } else {
            capture.bar.removeAllPlayers();
            it.remove();
         }
      }
   }

   private void updateBar(MinecraftServer server, WarTicker.Capture capture) {
      int total = (int)(capture.war.battle.captureMillis / 1000L);
      capture.bar.setProgress(Math.min(1.0F, (float)capture.seconds / Math.max(1, total)));
      capture.bar.setColor(capture.paused ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.RED);
      capture.bar
         .setName(
            Msg.t(
               capture.paused ? "warmod.war.capture.bar_paused" : "warmod.war.capture.bar", capture.region, capture.seconds + "/" + total, coords(capture.pos)
            )
         );
      Set<ServerPlayer> viewers = new HashSet<>();

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (this.isSideMember(capture.war, true, player.getUUID()) || this.isSideMember(capture.war, false, player.getUUID())) {
            viewers.add(player);
         }
      }

      for (ServerPlayer p : new ArrayList<>(capture.bar.getPlayers())) {
         if (!viewers.contains(p)) {
            capture.bar.removePlayer(p);
         }
      }

      for (ServerPlayer px : viewers) {
         capture.bar.addPlayer(px);
      }
   }

   private static String coords(BlockPos pos) {
      return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
   }

   public static void playWarHorn(MinecraftServer server) {
      Reference<SoundEvent> horn = (Reference<SoundEvent>)SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(0);

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         player.connection
            .send(
               new ClientboundSoundPacket(
                  horn, SoundSource.PLAYERS, player.getX(), player.getY(), player.getZ(), 4.0F, 1.0F, player.level().getRandom().nextLong()
               )
            );
      }
   }

   private void completeCapture(MinecraftServer server, WarTicker.Capture capture) {
      capture.bar.removeAllPlayers();
      War war = capture.war;
      WarTicker.GroundState ground = this.ground(war);
      String ref = capture.zone.id + ":" + capture.region;
      boolean originalAtk = this.atkForZone(war, capture.zone);
      Set<Long> regionChunks = new HashSet<>(capture.zone.regions.getOrDefault(capture.region, Set.of()));
      this.destroyCaptureBanner(server, capture);
      boolean capital = capture.region.equals(capture.zone.capitalRegion);
      this.state.addWarPoints(war, this.nationOf(war, capture.atk, capture.placer), capital ? 150 : 50);
      this.giveBannerToSide(server, capture, regionChunks);
      if (capture.atk == originalAtk) {
         ground.regions.put(ref, true);
         broadcast(server, Msg.t("warmod.war.ground.taken", capture.region, capture.zone.displayName, this.sideName(war, capture.atk)));
         if (capital) {
            broadcast(server, Msg.t("warmod.war.capital.lost", capture.zone.displayName));
            this.logBattleEvent(war, Msg.raw("warmod.war.capital.lost", capture.zone.displayName));
         }
      } else {
         ground.regions.put(ref, false);
         broadcast(server, Msg.t("warmod.war.ground.retaken", capture.region, capture.zone.displayName));
         if (capital) {
            broadcast(server, Msg.t("warmod.war.capital.liberated", capture.zone.displayName));
            this.logBattleEvent(war, Msg.raw("warmod.war.capital.liberated", capture.zone.displayName));
         }
      }

      this.cooldownUntil.put(captureKey(war, capture.zone, capture.region), System.currentTimeMillis() + war.battle.cooldownMillis);
      this.refreshGround(server, war);
      if (ground.regions.values().stream().allMatch(Boolean::booleanValue)) {
         this.endBattle(server, war);
      }
   }

   private void resetCapture(MinecraftServer server, WarTicker.Capture capture, ServerPlayer breaker) {
      capture.bar.removeAllPlayers();
      if (breaker != null) {
         this.state.addWarPoints(capture.war, this.nationOf(capture.war, !capture.atk, breaker.getUUID()), 50);
      }

      this.cooldownUntil.put(captureKey(capture.war, capture.zone, capture.region), System.currentTimeMillis() + capture.war.battle.cooldownMillis);
      broadcast(server, Msg.t("warmod.war.capture.broken", capture.region, capture.zone.displayName));
      if (breaker != null) {
         this.giveBannerToSide(server, capture, capture.zone.regions.getOrDefault(capture.region, Set.of()));
      }
   }

   private void giveBannerToSide(MinecraftServer server, WarTicker.Capture capture, Set<Long> regionChunks) {
      List<ServerPlayer> candidates = new ArrayList<>();
      List<ServerPlayer> fallback = new ArrayList<>();

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (this.isSideMember(capture.war, capture.atk, player.getUUID())) {
            fallback.add(player);
            if (dimensionOf(player).equals(capture.dimension) && regionChunks.contains(chunkOf(player))) {
               candidates.add(player);
            }
         }
      }

      List<ServerPlayer> pool = candidates.isEmpty() ? fallback : candidates;
      if (!pool.isEmpty()) {
         ServerLevel level = levelOf(server, capture.dimension);
         ServerPlayer receiver = pool.get(level != null ? level.getRandom().nextInt(pool.size()) : 0);
         deliverBanner(
            receiver,
            capture.banner.copy(),
            "warmod.war.capture.banner_returned",
            "warmod.war.capture.banner_returned.dropped",
            capture.region
         );
      }
   }

   /**
    * Entrega el estandarte y avisa por el chat de dónde ha acabado: si no cabe en el inventario cae a
    * los pies del jugador, y conviene que se entere para no dejárselo tirado sin saberlo.
    */
   private static void deliverBanner(ServerPlayer player, ItemStack stack, String storedKey, String droppedKey, Object... args) {
      if (player.getInventory().add(stack)) {
         player.sendSystemMessage(Msg.ok(storedKey, args));
      } else {
         player.drop(stack, true, false);
         player.sendSystemMessage(Msg.err(droppedKey, args));
      }

      player.containerMenu.sendAllDataToRemote();
   }

   public boolean onBannerPlaced(ServerPlayer player, ServerLevel level, BlockPos pos, BlockPos clickedPos, ItemStack stack) {
      String bannerWarId = warBannerWarId(stack);
      if (bannerWarId == null) {
         return true;
      } else {
         long chunk = ChunkKey.pack(pos.getX() >> 4, pos.getZ() >> 4);
         String dimension = level.dimension().location().toString();

         for (War war : this.state.wars()) {
            War.Battle battle = war.battle;
            if (battle != null && battle.started && war.id.equals(bannerWarId)) {
               for (Entry<String, Boolean> groundEntry : new ArrayList<>(this.ground(war).regions.entrySet())) {
                  Optional<WarTicker.RegionTarget> targetOpt = this.resolveRegion(groundEntry.getKey());
                  if (!targetOpt.isEmpty()) {
                     WarTicker.RegionTarget target = targetOpt.get();
                     if (DynmapBridge.worldMatches(target.zone().world, dimension) && target.chunks().contains(chunk)) {
                        boolean regionAtk = this.atkForZone(war, target.zone());
                        boolean atk = groundEntry.getValue() ? !regionAtk : regionAtk;
                        if (this.isSideMember(war, atk, player.getUUID()) && warBannerSide(stack) == atk) {
                           String key = captureKey(war, target.zone(), target.region());
                           long cooldown = this.cooldownUntil.getOrDefault(key, 0L);
                           if (System.currentTimeMillis() < cooldown) {
                              player.sendSystemMessage(Msg.err("warmod.war.capture.cooldown", String.valueOf((cooldown - System.currentTimeMillis()) / 1000L)));
                              return false;
                           }

                           if (this.captures.containsKey(key)) {
                              player.sendSystemMessage(Msg.err("warmod.war.banner.cant_place"), true);
                              return false;
                           }

                           WarTicker.Capture capture = new WarTicker.Capture();
                           capture.war = war;
                           capture.zone = target.zone();
                           capture.region = target.region();
                           capture.atk = atk;
                           capture.dimension = dimension;
                           capture.pos = pos;
                           capture.altPos = clickedPos;
                           capture.banner = stack.copyWithCount(1);
                           capture.placer = player.getUUID();
                           capture.bar = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
                           this.captures.put(key, capture);
                           MinecraftServer server = player.level().getServer();
                           broadcast(server, Msg.t("warmod.war.capture.started", this.sideName(war, atk), target.region(), target.zone().displayName));
                           Component alert = Msg.err("warmod.war.capture.defend_alert", target.region(), target.zone().displayName, coords(pos));

                           for (ServerPlayer defender : server.getPlayerList().getPlayers()) {
                              if (this.isSideMember(war, !atk, defender.getUUID())) {
                                 defender.sendSystemMessage(alert);
                              }
                           }

                           return true;
                        }
                     }
                  }
               }
            }
         }

         player.sendSystemMessage(Msg.err("warmod.war.banner.cant_place"), true);
         return false;
      }
   }

   public boolean onBannerBreaking(ServerPlayer breaker, ServerLevel level, BlockPos pos) {
      String dimension = level.dimension().location().toString();
      Iterator<Entry<String, WarTicker.Capture>> it = this.captures.entrySet().iterator();

      while (it.hasNext()) {
         WarTicker.Capture capture = it.next().getValue();
         if (capture.pos.equals(pos) && capture.dimension.equals(dimension)) {
            it.remove();
            removeBannerBlock(level, pos);
            if (this.isSideMember(capture.war, !capture.atk, breaker.getUUID())) {
               this.resetCapture(level.getServer(), capture, breaker);
            } else {
               capture.bar.removeAllPlayers();
               deliverBanner(
                  breaker,
                  capture.banner.copy(),
                  "warmod.war.capture.banner_returned",
                  "warmod.war.capture.banner_returned.dropped",
                  capture.region
               );
            }

            return false;
         }
      }

      return true;
   }

   public boolean showLeaderboard(MinecraftServer server, War war, boolean attackerWon) {
      List<String> nationIds = new ArrayList<>();
      String zoneId = attackerWon ? war.attackerZoneId : war.defenderZoneId;
      if (zoneId != null) {
         nationIds.add(zoneId);
      }

      String factionId = attackerWon ? war.attackerFactionId : war.defenderFactionId;
      this.state.faction(factionId).ifPresent(f -> nationIds.addAll(f.memberZoneIds));

      for (String allyId : allies(war, attackerWon)) {
         if (!nationIds.contains(allyId)) {
            nationIds.add(allyId);
         }
      }

      if (nationIds.size() <= 1) {
         return false;
      } else {
         int total = 0;
         Map<String, Integer> sidePoints = new LinkedHashMap<>();

         for (String nationId : nationIds) {
            int pts = war.points.getOrDefault(nationId, 0);
            sidePoints.put(nationId, pts);
            total += pts;
         }

         WarTicker.LeaderboardView view = new WarTicker.LeaderboardView();
         view.warId = war.id;
         view.title = Msg.t("warmod.war.points.title", this.sideName(war, attackerWon));
         view.hideAt = System.currentTimeMillis() + 10000L;
         int totalPoints = Math.max(1, total);
         sidePoints.entrySet()
            .stream()
            .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
            .forEach(
               e -> view.lines
                  .put(this.state.zone(e.getKey()).map(z -> z.displayName).orElse(e.getKey()), Math.round(e.getValue().intValue() * 100.0F / totalPoints))
            );

         for (String nationId : nationIds) {
            this.state.zone(nationId).ifPresent(z -> {
               view.eligible.addAll(z.leaders);
               view.eligible.addAll(z.members);

               for (Zone colony : this.state.coloniesOf(z.id)) {
                  view.eligible.addAll(colony.leaders);
                  view.eligible.addAll(colony.members);
               }
            });
         }

         this.leaderboards.add(view);

         for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (view.eligible.contains(player.getUUID())) {
               this.sendLeaderboard(player, view);
               player.sendSystemMessage(Msg.info("warmod.war.peace.hint"));
            }
         }

         return true;
      }
   }

   private void sendLeaderboard(ServerPlayer player, WarTicker.LeaderboardView view) {
      Scoreboard scoreboard = new Scoreboard();
      Objective objective = scoreboard.addObjective("warmod_contrib", ObjectiveCriteria.DUMMY, view.title, RenderType.INTEGER, true, null);
      player.connection.send(new ClientboundSetObjectivePacket(objective, 0));
      player.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, objective));

      for (Entry<String, Integer> line : view.lines.entrySet()) {
         player.connection
            .send(
               new ClientboundSetScorePacket(
                  line.getKey(), "warmod_contrib", line.getValue(), Optional.empty(), Optional.of(new FixedFormat(Component.literal(line.getValue() + "%")))
               )
            );
      }
   }

   private void hideLeaderboard(ServerPlayer player) {
      Scoreboard scoreboard = new Scoreboard();
      Objective objective = scoreboard.addObjective("warmod_contrib", ObjectiveCriteria.DUMMY, Component.empty(), RenderType.INTEGER, true, null);
      player.connection.send(new ClientboundSetObjectivePacket(objective, 1));
   }

   private void tickLeaderboards(MinecraftServer server) {
      long now = System.currentTimeMillis();

      for (WarTicker.LeaderboardView view : this.leaderboards) {
         if (view.visible && now >= view.hideAt) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
               if (view.eligible.contains(player.getUUID())) {
                  this.hideLeaderboard(player);
               }
            }

            view.visible = false;
         }
      }
   }

   public boolean showContributions(ServerPlayer player) {
      boolean shown = false;

      for (WarTicker.LeaderboardView view : this.leaderboards) {
         if (view.eligible.contains(player.getUUID())) {
            this.sendLeaderboard(player, view);
            view.hideAt = System.currentTimeMillis() + 10000L;
            view.visible = true;
            shown = true;
         }
      }

      return shown;
   }

   public int endNegotiations(MinecraftServer server, String warId) {
      int ended = 0;
      Iterator<WarTicker.LeaderboardView> it = this.leaderboards.iterator();

      while (it.hasNext()) {
         WarTicker.LeaderboardView view = it.next();
         if (warId == null || warId.equals(view.warId)) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
               if (view.eligible.contains(player.getUUID())) {
                  this.hideLeaderboard(player);
                  player.sendSystemMessage(Msg.t("warmod.war.peace.ended"));
               }
            }

            it.remove();
            ended++;
         }
      }

      return ended;
   }

   public List<String> negotiationWarIds() {
      return this.leaderboards.stream().map(v -> v.warId).distinct().toList();
   }

   public Optional<WarTicker.RegionTarget> resolveRegion(String ref) {
      int split = ref.indexOf(58);
      if (split <= 0) {
         return Optional.empty();
      } else {
         Optional<Zone> zone = this.state.zone(ref.substring(0, split));
         if (zone.isEmpty()) {
            return Optional.empty();
         } else {
            Set<Long> chunks = zone.get().regions.get(ref.substring(split + 1));
            return chunks != null && !chunks.isEmpty()
               ? Optional.of(new WarTicker.RegionTarget(zone.get(), ref.substring(split + 1), chunks))
               : Optional.empty();
         }
      }
   }

   /**
    * ¿Está este jugador en ese bando de la guerra? Es el filtro que decide quién recibe estandarte,
    * quién cuenta dentro del área de combate y a quién le llegan los avisos del bando.
    *
    * <p>Cuando hay una batalla en marcha se mira además su frente: en una guerra con varios
    * atacantes que no son aliados entre sí, la batalla de uno no es la del otro. El bando defensor
    * pelea en todas, porque es a quien están atacando.
    */
   public boolean isSideMember(War war, boolean attacker, UUID player) {
      String front = war.battle != null ? war.battle.front : null;
      String zoneId = attacker ? war.attackerZoneId : war.defenderZoneId;
      String factionId = attacker ? war.attackerFactionId : war.defenderFactionId;
      if (zoneId != null
         && this.state.inFront(war, zoneId, attacker, front)
         && this.state.zone(zoneId).map(z -> this.zoneSideContains(war, z, player)).orElse(false)) {
         return true;
      } else {
         if (factionId != null && this.state.inFront(war, factionId, attacker, front)) {
            Optional<Faction> faction = this.state.faction(factionId);
            if (faction.isPresent()) {
               for (String memberId : faction.get().memberZoneIds) {
                  if (this.state.zone(memberId).map(z -> this.zoneSideContains(war, z, player)).orElse(false)) {
                     return true;
                  }
               }
            }
         }

         for (String allyId : allies(war, attacker)) {
            if (this.state.inFront(war, allyId, attacker, front)
               && this.state.zone(allyId).map(z -> this.zoneSideContains(war, z, player)).orElse(false)) {
               return true;
            }
         }

         // Mercenarios con un contrato de batalla: pelean en el bando de la nación que los contrató.
         com.warmod.contract.ContractService contracts = com.warmod.contract.ContractService.get();
         return contracts != null && contracts.fightsFor(war, attacker, player);
      }
   }

   private static Set<String> allies(War war, boolean attacker) {
      Set<String> allies = attacker ? war.attackerAllyZoneIds : war.defenderAllyZoneIds;
      return allies == null ? Set.of() : allies;
   }

   private boolean zoneSideContains(War war, Zone zone, UUID player) {
      if (this.state.hasSeceded(war, zone.id)) {
         return false;
      }

      if (zone.isInhabitant(player)) {
         return true;
      } else {
         for (Zone colony : this.state.coloniesOf(zone.id)) {
            // Una colonia que se ha levantado contra su capital ya no pelea sus guerras.
            if (!this.state.hasSeceded(war, colony.id) && colony.isInhabitant(player)) {
               return true;
            }
         }

         return false;
      }
   }

   private List<ServerPlayer> sideMembersInside(MinecraftServer server, War war, boolean attacker, String dimension, BlockPos center) {
      List<ServerPlayer> inside = new ArrayList<>();

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (player.isAlive()
            && !player.isSpectator()
            && this.isSideMember(war, attacker, player.getUUID())
            && insideBannerArea(player, dimension, center)) {
            inside.add(player);
         }
      }

      return inside;
   }

   private static boolean insideBannerArea(ServerPlayer player, String dimension, BlockPos center) {
      if (!dimensionOf(player).equals(dimension)) {
         return false;
      } else {
         double dx = player.getX() - (center.getX() + 0.5);
         double dz = player.getZ() - (center.getZ() + 0.5);
         return dx * dx + dz * dz <= COMBAT_AREA_RADIUS_SQ && Math.abs(player.getBlockY() - center.getY()) <= COMBAT_AREA_VERTICAL_RANGE;
      }
   }

   public String sideName(War war, boolean attacker) {
      String zoneId = attacker ? war.attackerZoneId : war.defenderZoneId;
      String factionId = attacker ? war.attackerFactionId : war.defenderFactionId;
      return zoneId != null
         ? this.state.zone(zoneId).map(z -> z.displayName).orElse(zoneId)
         : this.state.faction(factionId).map(f -> f.displayName).orElse(factionId);
   }

   private static String captureKey(War war, Zone zone, String region) {
      return war.id + "|" + zone.id + "|" + region;
   }

   private static String slug(String s) {
      return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
   }

   private static String dimensionOf(Player player) {
      return player.level().dimension().location().toString();
   }

   private static long chunkOf(ServerPlayer player) {
      return ChunkKey.pack(player.chunkPosition().x, player.chunkPosition().z);
   }

   private static ServerLevel levelOf(MinecraftServer server, String dimension) {
      for (ServerLevel level : server.getAllLevels()) {
         if (level.dimension().location().toString().equals(dimension)) {
            return level;
         }
      }

      return null;
   }

   private static void broadcast(MinecraftServer server, Component message) {
      if (server != null) {
         server.getPlayerList().broadcastSystemMessage(message, false);
      }

      WarMod.LOGGER.info("[war] {}", message.getString());
   }

   private static final class Capture {
      War war;
      Zone zone;
      String region;
      boolean atk;
      String dimension;
      BlockPos pos;
      BlockPos altPos;
      ItemStack banner;
      UUID placer;
      int seconds;
      // Segundos seguidos con al menos un defensor dentro del área. Se lleva por captura y no por
      // jugador, para que los relevos no reinicien el margen.
      int contestedSeconds;
      boolean paused;
      boolean seen;
      ServerBossEvent bar;
   }

   private static final class GroundState {
      final LinkedHashMap<String, Boolean> regions = new LinkedHashMap<>();
   }

   private static final class LeaderboardView {
      String warId;
      LinkedHashMap<String, Integer> lines = new LinkedHashMap<>();
      Set<UUID> eligible = new HashSet<>();
      long hideAt;
      boolean visible = true;
      Component title;
   }

   private static final class PendingRespawn {
      String warId;
      boolean attacker;
      int delaySeconds;
      long releaseAt;
      GameType previousMode;
      String dimension;
      Vec3 anchor;
      boolean waiting;
      boolean povMode;
      int lastSentTargetId = -1;
      ArmorStand hologram;
      int cycleIndex;
   }

   public record RegionTarget(Zone zone, String region, Set<Long> chunks) {
   }

   private static final class SavedLoadout {
      List<ItemStack> items = new ArrayList<>();
      int xpLevels;
      float xpProgress;
   }

   record SideBanner(String key, BannerData data) {
   }
}
