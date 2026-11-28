package com.warmod.company;

import com.google.gson.Gson;
import com.warmod.WarMod;
import com.warmod.domain.ChunkKey;
import com.warmod.domain.Company;
import com.warmod.domain.CompanyPermission;
import com.warmod.domain.NationPermission;
import com.warmod.domain.NationRole;
import com.warmod.domain.Zone;
import com.warmod.dynmap.DynmapBridge;
import com.warmod.i18n.Msg;
import com.warmod.protection.Protection;
import com.warmod.state.CompanyBook;
import com.warmod.state.WarState;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;

/**
 * Todo lo que el nexo de una compañía hace en el mundo: plantarlo, retirarlo, que lo rompan, su
 * almacén, la reaparición en el campamento y convertir la compañía en nación.
 *
 * <p>Las reglas puras —dónde se puede plantar, cuánto dura cada plazo— viven en {@link CompanyBook}, que
 * se prueba sin Minecraft. Aquí queda lo que toca entidades, objetos y jugadores.
 *
 * <p>El almacén es la parte delicada. Vive en la compañía como texto; mientras alguien lo tiene abierto
 * se trabaja sobre un contenedor en memoria compartido por todos los que miran, y cada cambio se copia
 * de vuelta a la compañía. Antes de soltar el contenido al suelo —porque rompen el nexo o la compañía se
 * disuelve— se cierra a todos los que lo tengan abierto: si no, se duplicaría.
 */
public final class CompanyService {
   private static final long HOUR = 60L * 60L * 1000L;
   /** Lo que tiene que durar un encierro para avisar: menos que eso es alguien cruzando una puerta. */
   private static final long ENCLOSED_WARN_DELAY_MS = 5_000L;
   private static final Gson GSON = new Gson();
   private static volatile CompanyService instance;

   private final WarState state;
   private final DynmapBridge bridge;
   /** Almacenes abiertos ahora mismo, por id de compañía. */
   private final Map<String, SimpleContainer> openStorages = new HashMap<>();
   /** Almacenes cambiados desde el último guardado. */
   private final Set<String> dirtyStorages = new HashSet<>();
   /** Último aviso de ataque por compañía, para no inundar el chat a cada golpe. */
   private final Map<String, Long> lastAlert = new HashMap<>();
   /** El último golpe al nexo de cada compañía: mientras sea reciente, el almacén está cerrado. */
   private final Map<String, Long> lastHurt = new HashMap<>();
   /** Compañías cuya nave está ahora sin protección, para avisar solo al cambiar. */
   private final Set<String> exposedShips = new HashSet<>();
   /** Desde cuándo está encerrado el nexo de cada compañía, si lo está. */
   private final Map<String, Long> enclosedSince = new HashMap<>();
   /** Compañías a las que ya se avisó de que su nexo está encerrado. */
   private final Set<String> enclosedWarned = new HashSet<>();
   /** Compañías que han perdido la protección por tener el nexo encerrado más de la cuenta. */
   private final Set<String> enclosedExposed = new HashSet<>();
   /** Algún nexo a bordo ha cambiado de chunk desde el último guardado. */
   private boolean positionsDirty;

   private CompanyService(WarState state, DynmapBridge bridge) {
      this.state = state;
      this.bridge = bridge;
   }

   public static CompanyService init(WarState state, DynmapBridge bridge) {
      instance = new CompanyService(state, bridge);
      return instance;
   }

   /** @return null si warMod no ha arrancado. */
   public static CompanyService get() {
      return instance;
   }

   private CompanyBook book() {
      return this.state.companies();
   }

   private static long hours(double hours) {
      return (long)(Math.max(0.0, hours) * HOUR);
   }

   /** «12 h 30 min», «5 min»: lo que falta para una hora dada. */
   public static String remaining(long until, long now) {
      long minutes = Math.max(0L, (until - now + 59_999L) / 60_000L);
      long h = minutes / 60L;
      long m = minutes % 60L;
      if (h >= 48) {
         return (h / 24) + " d " + (h % 24) + " h";
      }

      return h > 0 ? h + " h " + m + " min" : m + " min";
   }

   private boolean can(Company company, UUID player, CompanyPermission permission) {
      return Protection.hasPermission(this.state, company, player, permission.id());
   }

   private static void notify(MinecraftServer server, Collection<UUID> ids, Component message) {
      for (UUID id : ids) {
         ServerPlayer online = server.getPlayerList().getPlayer(id);
         if (online != null) {
            online.sendSystemMessage(message);
         }
      }
   }

   // --- colocar y retirar ------------------------------------------------------------------------

   /** Planta el nexo donde está el jugador. Avisa él mismo de por qué no, si no se puede. */
   public boolean place(ServerPlayer player, Company company) {
      if (!this.can(company, player.getUUID(), CompanyPermission.NEXUS)) {
         player.sendSystemMessage(Msg.err("warmod.company.err.no_permission"));
         return false;
      }

      return this.placeAt(player.serverLevel(), player.position(), player.getYRot(), player.getGameProfile().getName(), company, player::sendSystemMessage);
   }

   /** Planta el nexo en un sitio concreto, sin mirar permisos. {@code feedback} recibe solo los motivos de rechazo. */
   public boolean placeAt(ServerLevel level, BlockPos pos, float yaw, String by, Company company, java.util.function.Consumer<Component> feedback) {
      return this.placeAt(level, Vec3.atBottomCenterOf(pos), yaw, by, company, feedback);
   }

   /**
    * Planta el nexo a esos pies. Si pisan la cubierta de una nave, el nexo sube a bordo: vive dentro de
    * la nave, viaja con ella y protege todos sus bloques en vez de un campamento en tierra.
    */
   public boolean placeAt(ServerLevel level, Vec3 feet, float yaw, String by, Company company, java.util.function.Consumer<Component> feedback) {
      String dimension = level.dimension().location().toString();
      BlockPos pos = BlockPos.containing(feet);
      UUID ship = Ships.shipBelow(level, feet);
      Vec3 aboard = ship == null ? null : Ships.toShip(level, ship, feet);
      if (aboard == null) {
         ship = null;
      }

      int chunkX = pos.getX() >> 4;
      int chunkZ = pos.getZ() >> 4;
      CompanyBook.PlaceResult check = this.book().canPlace(company, dimension, chunkX, chunkZ, ship != null, z -> DynmapBridge.worldMatches(z.world, dimension));
      switch (check) {
         case ALREADY_PLACED -> {
            feedback.accept(Msg.err("warmod.company.nexus.err.already_placed"));
            return false;
         }
         case OVERLAPS_NATION -> {
            feedback.accept(Msg.err("warmod.company.nexus.err.overlaps_nation"));
            return false;
         }
         case OVERLAPS_CAMP -> {
            feedback.accept(Msg.err("warmod.company.nexus.err.overlaps_camp"));
            return false;
         }
         default -> {
         }
      }

      NexusEntity entity = CompanyEntities.NEXUS.get().create(level);
      if (entity == null) {
         return false;
      }

      long now = System.currentTimeMillis();
      Company.Nexus nexus;
      if (ship != null) {
         // La entidad va en coordenadas de la parcela de la nave; en la compañía se apunta dónde se ve.
         nexus = new Company.Nexus(dimension, feet.x, feet.y, feet.z, now);
         nexus.ship = ship.toString();
         entity.moveTo(Math.floor(aboard.x) + 0.5, aboard.y, Math.floor(aboard.z) + 0.5, yaw, 0.0F);
      } else {
         nexus = new Company.Nexus(dimension, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, now);
         entity.moveTo(nexus.x, nexus.y, nexus.z, yaw, 0.0F);
      }

      entity.setCompany(company.id, bannerJson(company));
      entity.setHealth(entity.getMaxHealth());
      entity.setCustomName(nameOf(company, entity));
      level.addFreshEntity(entity);
      nexus.entityUuid = entity.getUUID().toString();
      this.exposedShips.remove(company.id);
      this.forgetEnclosure(company.id);
      this.book().place(company, nexus, now, hours(WarMod.config.nexusMoveCooldownHours));
      Component placed = Msg.ok(
         nexus.mobile() ? "warmod.company.nexus.placed_ship" : "warmod.company.nexus.placed", by, coords(nexus), remaining(company.moveCooldownUntil, now)
      );
      notify(level.getServer(), company.everyone(), placed);
      return true;
   }

   /** Retira el nexo para llevárselo. El almacén se conserva; empieza el plazo para volver a plantarlo. */
   public boolean pickUp(ServerPlayer player, Company company) {
      if (!this.can(company, player.getUUID(), CompanyPermission.NEXUS)) {
         player.sendSystemMessage(Msg.err("warmod.company.err.no_permission"));
         return false;
      }

      if (company.nexus == null) {
         player.sendSystemMessage(Msg.err("warmod.company.nexus.err.none"));
         return false;
      }

      long now = System.currentTimeMillis();
      if (!this.book().canMove(company, now)) {
         player.sendSystemMessage(Msg.err("warmod.company.nexus.err.cooldown", remaining(company.moveCooldownUntil, now)));
         return false;
      }

      this.forcePickUp(player.server, company, player.getGameProfile().getName());
      return true;
   }

   /** Retira el nexo sin mirar permisos ni enfriamiento. */
   public void forcePickUp(MinecraftServer server, Company company, String by) {
      if (company.nexus == null) {
         return;
      }

      long now = System.currentTimeMillis();
      this.closeStorage(server, company);
      // Si su chunk no está cargado, la entidad se retira sola en cuanto cargue: ya no será el nexo de nadie.
      this.findEntity(server, company).ifPresent(Entity::discard);
      this.forgetEnclosure(company.id);
      this.book().pickUp(company, now, hours(WarMod.config.nexusRelocateHours));
      notify(server, company.everyone(), Msg.info("warmod.company.nexus.picked_up", by, remaining(company.relocateDeadline, now)));
   }

   /**
    * Disuelve la compañía. Si tiene el nexo plantado, el almacén cae al suelo donde esté; si lo tenía
    * retirado, lo que guardaba se pierde con ella.
    */
   public void dissolve(MinecraftServer server, Company company, String noticeKey) {
      Set<UUID> everyone = company.everyone();
      this.closeStorage(server, company);
      if (company.nexus != null) {
         Optional<NexusEntity> entity = this.findEntity(server, company);
         if (entity.isPresent()) {
            dropAll(entity.get().level(), entity.get().position(), this.decodeStorage(server, company));
            entity.get().discard();
         } else {
            // Soltar objetos en un chunk descargado no es de fiar: los soltará el nexo al cargarse.
            this.book().addOrphanDrop(company.nexus.entityUuid, company.storage);
         }
      }

      this.dirtyStorages.remove(company.id);
      this.lastAlert.remove(company.id);
      this.lastHurt.remove(company.id);
      this.exposedShips.remove(company.id);
      this.forgetEnclosure(company.id);
      this.book().disband(company);
      notify(server, everyone, Msg.info(noticeKey, company.displayName));
   }

   // --- la entidad -------------------------------------------------------------------------------

   /** Cada dos segundos: los nexos que ya no son de nadie se retiran, y el resto se mantiene al día. */
   void onNexusTick(NexusEntity entity) {
      Optional<Company> company = this.book().byId(entity.companyId());
      String uuid = entity.getUUID().toString();
      if (company.isEmpty() || company.get().nexus == null || !uuid.equals(company.get().nexus.entityUuid)) {
         List<String> orphan = this.book().takeOrphanDrop(uuid);
         if (!orphan.isEmpty() && entity.getServer() != null) {
            dropAll(entity.level(), entity.position(), StackCodec.decodeAll(orphan, entity.getServer().registryAccess()));
         }

         entity.discard();
         return;
      }

      Company c = company.get();
      String banner = bannerJson(c);
      if (!banner.equals(entity.bannerJson())) {
         entity.setCompany(c.id, banner);
      }

      Component name = nameOf(c, entity);
      if (!name.equals(entity.getCustomName())) {
         entity.setCustomName(name);
      }

      this.track(c, entity);
      this.checkEnclosure(c, entity);
   }

   // --- nexo encerrado ---------------------------------------------------------------------------

   /**
    * Un nexo al que no se puede llegar no se puede romper, y con el campamento protegido nadie podría
    * abrirle paso. Así que el nexo tiene que tener siempre salida al exterior: si se queda encerrado, se
    * avisa a la compañía y, pasado el margen, su campamento o su nave pierden la protección hasta que
    * le abran camino. El margen evita que salte por entrar y cerrar la puerta detrás.
    */
   private void checkEnclosure(Company company, NexusEntity entity) {
      MinecraftServer server = entity.getServer();
      if (server == null) {
         return;
      }

      long now = System.currentTimeMillis();
      if (!NexusEnclosure.enclosed(entity, Set.of())) {
         this.enclosedSince.remove(company.id);
         boolean warned = this.enclosedWarned.remove(company.id);
         if (this.enclosedExposed.remove(company.id)) {
            notify(server, company.everyone(), Msg.ok("warmod.company.nexus.enclosed.protected"));
            WarMod.LOGGER.info("Compañías: el nexo de {} vuelve a tener salida y recupera la protección", company.displayName);
         } else if (warned) {
            notify(server, company.everyone(), Msg.ok("warmod.company.nexus.enclosed.open"));
         }

         return;
      }

      long since = this.enclosedSince.computeIfAbsent(company.id, id -> now);
      long grace = Math.max(0, WarMod.config.nexusEnclosedGraceSeconds) * 1000L;
      if (now - since >= grace) {
         if (this.enclosedExposed.add(company.id)) {
            notify(server, company.everyone(), Msg.err("warmod.company.nexus.enclosed.exposed", coords(company.nexus)));
            WarMod.LOGGER.info("Compañías: el nexo de {} está encerrado en {}; pierde la protección", company.displayName, coords(company.nexus));
         }
      } else if (now - since >= Math.min(ENCLOSED_WARN_DELAY_MS, grace / 2) && this.enclosedWarned.add(company.id)) {
         // No se avisa en la primera comprobación: pasar por una puerta la cierra un momento.
         notify(server, company.everyone(), Msg.err("warmod.company.nexus.enclosed.warning", String.valueOf((grace - (now - since) + 999L) / 1000L)));
      }
   }

   /** Si el campamento o la nave de la compañía están sin protección porque su nexo está encerrado. */
   public boolean enclosedExposed(Company company) {
      return this.enclosedExposed.contains(company.id);
   }

   private void forgetEnclosure(String companyId) {
      this.enclosedSince.remove(companyId);
      this.enclosedWarned.remove(companyId);
      this.enclosedExposed.remove(companyId);
   }

   /**
    * Un jugador acaba de poner esos bloques. @return false si son justo los que dejan encerrado el nexo
    * de una compañía que hasta ahora tenía salida; entonces hay que deshacerlo.
    */
   public boolean allowPlacement(ServerLevel level, Set<BlockPos> placed) {
      for (Company company : this.companiesAround(level, placed)) {
         Optional<NexusEntity> entity = this.findEntity(level.getServer(), company);
         // Si ya estaba encerrado, un bloque más no cambia nada: de eso se ocupa la comprobación periódica.
         if (entity.isEmpty() || entity.get().level() != level || this.enclosedSince.containsKey(company.id)) {
            continue;
         }

         if (NexusEnclosure.enclosed(entity.get(), Set.of()) && !NexusEnclosure.enclosed(entity.get(), placed)) {
            return false;
         }
      }

      return true;
   }

   /** Las compañías cuyo campamento o nave contiene alguno de esos bloques. */
   private Set<Company> companiesAround(ServerLevel level, Set<BlockPos> blocks) {
      String dimension = level.dimension().location().toString();
      Set<Company> found = new HashSet<>();
      for (BlockPos pos : blocks) {
         UUID ship = Ships.shipAt(level, pos);
         if (ship != null) {
            this.book().onShip(dimension, ship.toString()).ifPresent(found::add);
         } else {
            this.book().campAt(dimension, pos.getX() >> 4, pos.getZ() >> 4).ifPresent(found::add);
         }
      }

      return found;
   }

   // --- naves ------------------------------------------------------------------------------------

   /**
    * Pone al día dónde está el nexo y si va en una nave. Sable se encarga de moverlo: si la nave
    * navega, va con ella; si se parte, sigue en su trozo (ver {@link #onShipAssembly}); y si la nave
    * deja de existir, lo suelta en el mundo donde estaba. Aquí solo se entera la compañía.
    */
   private void track(Company company, NexusEntity entity) {
      Company.Nexus nexus = company.nexus;
      MinecraftServer server = entity.getServer();
      UUID ship = Ships.shipOf(entity);
      String shipId = ship == null ? null : ship.toString();
      Vec3 world = Ships.worldPosition(entity);
      boolean wasMobile = nexus.mobile();
      boolean movedChunk = nexus.moveTo(world.x, world.y, world.z);
      if (!java.util.Objects.equals(shipId, nexus.ship)) {
         nexus.ship = shipId;
         if (server != null && wasMobile != nexus.mobile()) {
            // Al perder la nave empieza a proteger su campamento en tierra; al subir a una, la deja.
            notify(server, company.everyone(), wasMobile
               ? Msg.info("warmod.company.nexus.now_fixed", coords(nexus))
               : Msg.info("warmod.company.nexus.now_mobile", coords(nexus)));
            WarMod.LOGGER.info("Compañías: el nexo de {} {} en {}", company.displayName, wasMobile ? "se queda en tierra" : "sube a una nave", coords(nexus));
         }

         this.state.markChanged();
      } else if (movedChunk) {
         this.positionsDirty = true;
      }

      if (server != null) {
         this.updateExposure(server, company);
      }
   }

   /** Avisa a la compañía cuando su nave pierde o recupera la protección. */
   private void updateExposure(MinecraftServer server, Company company) {
      Optional<Zone> exposing = this.exposingZone(company);
      if (exposing.isPresent() && this.exposedShips.add(company.id)) {
         notify(server, company.everyone(), Msg.err("warmod.company.ship.exposed", exposing.get().displayName));
      } else if (exposing.isEmpty() && this.exposedShips.remove(company.id) && company.nexus != null && company.nexus.mobile()) {
         notify(server, company.everyone(), Msg.ok("warmod.company.ship.protected"));
      }
   }

   /**
    * Si la nave del nexo está sin protección, el territorio que se la quita. Una nave pasa por donde
    * quiera, pero dentro de una nación con la que la compañía está en guerra —por un contrato de
    * batalla o de permanencia con su enemigo— o en una región donde se está librando una batalla,
    * se la puede atacar como a cualquier otra cosa.
    */
   public Optional<Zone> exposingZone(Company company) {
      Company.Nexus nexus = company.nexus;
      if (nexus == null || !nexus.mobile()) {
         return Optional.empty();
      }

      long chunk = ChunkKey.pack(nexus.chunkX, nexus.chunkZ);
      Optional<Zone> owner = this.state.zoneOwningChunk(chunk, z -> DynmapBridge.worldMatches(z.world, nexus.dimension));
      if (owner.isEmpty()) {
         return Optional.empty();
      }

      com.warmod.war.WarTicker ticker = com.warmod.war.WarTicker.get();
      if (ticker != null && ticker.battleRagesAt(owner.get(), chunk)) {
         return owner;
      }

      com.warmod.contract.ContractService contracts = com.warmod.contract.ContractService.get();
      return contracts != null && contracts.atWarWith(company.id, owner.get()) ? owner : Optional.empty();
   }

   /**
    * Sable está pasando bloques a una nave nueva, al montarla o al partirse otra. Un nexo que pisa uno
    * de esos bloques se va con él; si no, se quedaría flotando donde estaban.
    */
   public void onShipAssembly(ServerLevel level, java.util.function.UnaryOperator<Vec3> transform, Iterable<BlockPos> blocks, net.minecraft.world.phys.AABB bounds) {
      List<NexusEntity> nearby = level.getEntitiesOfClass(NexusEntity.class, bounds.inflate(2.0));
      if (nearby.isEmpty()) {
         return;
      }

      Set<BlockPos> moving = new HashSet<>();
      for (BlockPos block : blocks) {
         moving.add(block.immutable());
      }

      for (NexusEntity entity : nearby) {
         Vec3 pos = entity.position();
         boolean standsOnMoving = moving.contains(BlockPos.containing(pos.x, pos.y - 0.2, pos.z))
            || moving.contains(BlockPos.containing(pos.x, pos.y - 0.7, pos.z));
         if (standsOnMoving) {
            entity.setPos(transform.apply(pos));
         }
      }
   }

   /**
    * Qué daño encaja el nexo. Lo puede romper cualquiera de fuera, cuando quiera; pero no se ahoga, no
    * se asfixia ni se lo comen los cactus, y a los suyos no les deja darle sin querer.
    */
   boolean allowNexusDamage(NexusEntity entity, DamageSource source) {
      if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
         return true;
      }

      Optional<Company> company = this.book().byId(entity.companyId());
      Entity attacker = source.getEntity();
      if (attacker instanceof Player player && company.isPresent() && company.get().isInhabitant(player.getUUID())) {
         return false;
      }

      return attacker != null || source.is(DamageTypeTags.IS_EXPLOSION);
   }

   void onNexusHurt(NexusEntity entity, DamageSource source) {
      Optional<Company> company = this.book().byId(entity.companyId());
      MinecraftServer server = entity.getServer();
      if (company.isEmpty() || server == null) {
         return;
      }

      Company c = company.get();
      entity.setCustomName(nameOf(c, entity));
      long now = System.currentTimeMillis();
      // Mientras atacan el nexo, el almacén se cierra: si no, se vaciaría desde el menú en pleno asalto.
      this.lastHurt.put(c.id, now);
      if (this.openStorages.containsKey(c.id)) {
         for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer.containerMenu instanceof NexusStorageMenu menu && menu.companyId().equals(c.id)) {
               viewer.sendSystemMessage(Msg.err("warmod.company.storage.closed_attacked"));
            }
         }

         this.closeStorage(server, c);
      }

      Long last = this.lastAlert.get(c.id);
      if (last != null && now - last < Math.max(1, WarMod.config.nexusAlertSeconds) * 1000L) {
         return;
      }

      this.lastAlert.put(c.id, now);
      Entity attacker = source.getEntity();
      String who = attacker == null ? Msg.raw("warmod.company.nexus.unknown_attacker") : attacker.getName().getString();
      notify(server, c.everyone(), Msg.err(
         "warmod.company.nexus.attacked", who, String.valueOf((int)Math.ceil(entity.getHealth())), String.valueOf((int)entity.getMaxHealth()),
         c.nexus == null ? "?" : coords(c.nexus)
      ));
   }

   void onNexusDestroyed(NexusEntity entity) {
      Optional<Company> company = this.book().byId(entity.companyId());
      MinecraftServer server = entity.getServer();
      if (company.isEmpty() || server == null || company.get().nexus == null
         || !entity.getUUID().toString().equals(company.get().nexus.entityUuid)) {
         return;
      }

      Company c = company.get();
      this.closeStorage(server, c);
      dropAll(entity.level(), entity.position(), this.decodeStorage(server, c));
      long now = System.currentTimeMillis();
      this.book().markDestroyed(c, now, hours(WarMod.config.nexusDestroyedHours));
      this.dirtyStorages.remove(c.id);
      this.forgetEnclosure(c.id);
      Entity killer = entity.getLastAttacker();
      String who = killer == null ? Msg.raw("warmod.company.nexus.unknown_attacker") : killer.getName().getString();
      notify(server, c.everyone(), Msg.err("warmod.company.nexus.destroyed", who, remaining(c.relocateDeadline, now)));
      WarMod.LOGGER.info("Compañías: el nexo de {} ha sido destruido por {}", c.displayName, who);
   }

   // --- almacén ----------------------------------------------------------------------------------

   /**
    * Clic derecho en el nexo: su vida y de quién es. El almacén ya no se abre así, sino desde el menú
    * de la compañía.
    */
   void onNexusInteract(ServerPlayer player, NexusEntity entity) {
      Optional<Company> company = this.book().byId(entity.companyId());
      if (company.isEmpty()) {
         return;
      }

      Company c = company.get();
      String health = String.valueOf((int)Math.ceil(entity.getHealth()));
      String max = String.valueOf((int)entity.getMaxHealth());
      boolean ours = c.isInhabitant(player.getUUID()) || this.state.canGovern(player.getUUID(), c);
      player.sendSystemMessage(Msg.info(ours ? "warmod.company.nexus.own" : "warmod.company.nexus.foreign", c.displayName, health, max));
   }

   /**
    * Por qué ese jugador no puede abrir ahora el almacén de la compañía, como clave de idioma; null si
    * puede. Se abre desde el menú, desde donde sea, pero solo con el nexo plantado y sin que lo estén
    * atacando.
    */
   public String storageProblem(ServerPlayer player, Company c) {
      if (!c.isInhabitant(player.getUUID()) && !this.state.canGovern(player.getUUID(), c)) {
         return "warmod.company.storage.err.not_member";
      }

      if (!this.can(c, player.getUUID(), CompanyPermission.STORAGE)) {
         return "warmod.company.storage.err.no_permission";
      }

      if (c.nexus == null) {
         return "warmod.company.storage.err.no_nexus";
      }

      return this.underAttack(c) ? "warmod.company.storage.err.attacked" : null;
   }

   /** Si han golpeado el nexo hace menos de {@code nexusStorageAttackLockSeconds}. */
   private boolean underAttack(Company c) {
      Long last = this.lastHurt.get(c.id);
      return last != null && System.currentTimeMillis() - last < Math.max(0, WarMod.config.nexusStorageAttackLockSeconds) * 1000L;
   }

   /** Abre el almacén de la compañía, si se puede; si no, dice por qué. */
   public boolean openStorage(ServerPlayer player, Company c) {
      String problem = this.storageProblem(player, c);
      if (problem != null) {
         player.sendSystemMessage(Msg.err(problem));
         return false;
      }

      SimpleContainer container = this.openStorages.computeIfAbsent(c.id, id -> this.loadContainer(player.server, c));
      player.openMenu(new SimpleMenuProvider(
         (menuId, inventory, p) -> new NexusStorageMenu(menuId, inventory, container, c.id),
         Msg.t("warmod.company.nexus.storage_title", c.displayName)
      ));
      return true;
   }

   /** Para el almacén abierto: sigue valiendo mientras la compañía exista, con el nexo plantado y sin ataque. */
   boolean storageStillValid(String companyId) {
      Optional<Company> company = this.book().byId(companyId);
      return company.isPresent() && company.get().nexus != null && !this.underAttack(company.get());
   }

   private SimpleContainer loadContainer(MinecraftServer server, Company company) {
      SimpleContainer container = new SimpleContainer(54);
      List<ItemStack> stacks = this.decodeStorage(server, company);
      for (int i = 0; i < stacks.size() && i < 54; i++) {
         container.setItem(i, stacks.get(i));
      }

      container.addListener(changed -> this.copyBack(server, company.id, container));
      return container;
   }

   /** Copia el contenedor abierto a la compañía. No guarda a disco: eso va al cerrar o en el barrido. */
   private void copyBack(MinecraftServer server, String companyId, SimpleContainer container) {
      Optional<Company> company = this.book().byId(companyId);
      if (company.isEmpty() || this.openStorages.get(companyId) != container) {
         return;
      }

      List<ItemStack> stacks = new ArrayList<>(54);
      for (int i = 0; i < 54; i++) {
         stacks.add(container.getItem(i));
      }

      company.get().storage = StackCodec.encodeAll(stacks, server.registryAccess());
      this.dirtyStorages.add(companyId);
   }

   void onStorageClosed(Player closing, String companyId) {
      MinecraftServer server = closing.getServer();
      SimpleContainer container = this.openStorages.get(companyId);
      if (server == null || container == null) {
         return;
      }

      this.copyBack(server, companyId, container);
      boolean othersWatching = server.getPlayerList().getPlayers().stream()
         .anyMatch(p -> p != closing && p.containerMenu instanceof NexusStorageMenu menu && menu.companyId().equals(companyId));
      if (!othersWatching) {
         this.openStorages.remove(companyId);
      }

      this.flushStorages();
   }

   /** Cierra el almacén a todo el que lo tenga abierto y deja la compañía con el contenido al día. */
   private void closeStorage(MinecraftServer server, Company company) {
      for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
         if (player.containerMenu instanceof NexusStorageMenu menu && menu.companyId().equals(company.id)) {
            player.closeContainer();
         }
      }

      SimpleContainer container = this.openStorages.get(company.id);
      if (container != null) {
         this.copyBack(server, company.id, container);
         this.openStorages.remove(company.id);
      }
   }

   private List<ItemStack> decodeStorage(MinecraftServer server, Company company) {
      return StackCodec.decodeAll(company.storage, server.registryAccess());
   }

   private void flushStorages() {
      if (!this.dirtyStorages.isEmpty()) {
         this.dirtyStorages.clear();
         this.state.markChanged();
      }
   }

   private static void dropAll(Level level, Vec3 at, List<ItemStack> stacks) {
      for (ItemStack stack : stacks) {
         if (!stack.isEmpty()) {
            Containers.dropItemStack(level, at.x, at.y + 0.5, at.z, stack);
         }
      }
   }

   // --- reaparición ------------------------------------------------------------------------------

   /** Quien no tiene cama ni ancla, o la ha perdido, reaparece en el nexo de su compañía. */
   public void onRespawnPosition(PlayerRespawnPositionEvent event) {
      if (event.isFromEndFight() || !(event.getEntity() instanceof ServerPlayer player)) {
         return;
      }

      DimensionTransition original = event.getDimensionTransition();
      if (player.getRespawnPosition() != null && !original.missingRespawnBlock()) {
         return;
      }

      Optional<Company> company = this.book().of(player.getUUID());
      if (company.isEmpty() || company.get().nexus == null) {
         return;
      }

      Company.Nexus nexus = company.get().nexus;
      ServerLevel level = levelOf(player.server, nexus.dimension);
      if (level == null) {
         return;
      }

      // Si va en una nave, donde esté ahora mismo y no donde se le vio hace un par de segundos.
      Vec3 at = this.findEntity(player.server, company.get()).map(Ships::worldPosition).orElse(new Vec3(nexus.x, nexus.y, nexus.z));
      event.setDimensionTransition(new DimensionTransition(
         level, at, Vec3.ZERO, original.yRot(), 0.0F, original.missingRespawnBlock(), original.postDimensionTransition()
      ));
   }

   // --- evolucionar a nación ---------------------------------------------------------------------

   /**
    * Convierte la compañía en una nación asentada donde está el campamento. Se quedan la gente, los
    * roles y el estandarte; la nación reclama los nueve chunks, y el almacén se deja en un cofre doble
    * donde estaba el nexo.
    */
   public boolean evolve(ServerPlayer player, Company company) {
      if (!this.can(company, player.getUUID(), CompanyPermission.COMPANY)) {
         player.sendSystemMessage(Msg.err("warmod.company.err.no_permission"));
         return false;
      }

      if (company.nexus == null) {
         player.sendSystemMessage(Msg.err("warmod.company.evolve.err.no_nexus"));
         return false;
      }

      if (company.nexus.mobile()) {
         player.sendSystemMessage(Msg.err("warmod.company.evolve.err.mobile"));
         return false;
      }

      MinecraftServer server = player.server;
      Company.Nexus nexus = company.nexus;
      ServerLevel level = levelOf(server, nexus.dimension);
      if (level == null) {
         return false;
      }

      String dimension = nexus.dimension;
      for (long key : nexus.area()) {
         Optional<Zone> owner = this.state.zoneOwningChunk(key, z -> DynmapBridge.worldMatches(z.world, dimension));
         if (owner.isPresent()) {
            player.sendSystemMessage(Msg.err("warmod.company.evolve.err.occupied", ChunkKey.x(key) + ", " + ChunkKey.z(key), owner.get().displayName));
            return false;
         }
      }

      UUID founder = company.leaders.isEmpty() ? player.getUUID() : company.leaders.iterator().next();
      WarState.Registration registration = this.state.createZone(company.displayName, this.bridge.worldNameForDimension(dimension), founder);
      if (registration.result() != WarState.RegisterResult.OK) {
         player.sendSystemMessage(Msg.err("warmod.company.evolve.err.name_taken", company.displayName));
         return false;
      }

      Zone zone = registration.zone();
      copyPeople(company, zone);
      this.state.claimChunks(zone, nexus.area(), z -> DynmapBridge.worldMatches(z.world, dimension));

      this.closeStorage(server, company);
      List<ItemStack> stored = this.decodeStorage(server, company);
      this.findEntity(server, company).ifPresent(Entity::discard);
      stashInChests(level, BlockPos.containing(nexus.x, nexus.y, nexus.z), stored);

      Set<UUID> everyone = company.everyone();
      this.dirtyStorages.remove(company.id);
      this.book().disband(company);
      this.state.markChanged();
      this.bridge.refreshDescriptions();
      notify(server, everyone, Msg.ok("warmod.company.evolve.ok", company.displayName));
      notify(server, everyone, com.warmod.command.NationCommand.foundingNotice(zone));
      WarMod.LOGGER.info("Compañías: {} se ha convertido en nación ({})", company.displayName, zone.id);
      return true;
   }

   /** Pasa a la nación la gente, los roles y el estandarte, quedándose solo con los permisos que existen en una nación. */
   private static void copyPeople(Company company, Zone zone) {
      Set<String> nationIds = NationPermission.catalog().stream().map(NationPermission::id).collect(Collectors.toSet());
      zone.leaders.addAll(company.leaders);
      zone.members.addAll(company.members);
      zone.banner = company.banner;
      zone.roles.clear();
      for (NationRole role : company.roles.values()) {
         NationRole copy = new NationRole(role.id, role.displayName, role.color, role.rank, role.permissions);
         copy.description = role.description;
         copy.icon = role.icon;
         copy.rgb = role.rgb;
         copy.permissions.retainAll(nationIds);
         zone.roles.put(copy.id, copy);
      }

      zone.memberRoles.putAll(company.memberRoles);
      Set<String> known = new HashSet<>(company.knownPermissions);
      known.retainAll(nationIds);
      zone.knownPermissions = known;
      zone.normalize();
   }

   /** Deja el almacén en un cofre doble; si no hay sitio, o sobra algo, al suelo. */
   private static void stashInChests(ServerLevel level, BlockPos pos, List<ItemStack> stacks) {
      List<ItemStack> left = new ArrayList<>(stacks.stream().filter(s -> !s.isEmpty()).toList());
      if (left.isEmpty()) {
         return;
      }

      BlockPos east = pos.east();
      if (level.getBlockState(pos).canBeReplaced() && level.getBlockState(east).canBeReplaced()) {
         // Mirando al norte, la mitad izquierda se une con la de su este.
         level.setBlock(pos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH).setValue(ChestBlock.TYPE, ChestType.LEFT), 3);
         level.setBlock(east, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH).setValue(ChestBlock.TYPE, ChestType.RIGHT), 3);
         for (BlockPos half : List.of(pos, east)) {
            if (level.getBlockEntity(half) instanceof ChestBlockEntity chest) {
               for (int slot = 0; slot < chest.getContainerSize() && !left.isEmpty(); slot++) {
                  chest.setItem(slot, left.remove(0));
               }

               chest.setChanged();
            }
         }
      }

      dropAll(level, Vec3.atBottomCenterOf(pos), left);
   }

   // --- barrido ----------------------------------------------------------------------------------

   /**
    * Una vez por minuto: guarda los almacenes tocados, disuelve las compañías cuyo plazo para volver a
    * plantar el nexo ha vencido y las que llevan demasiado sin que entre nadie.
    */
   public void sweep(MinecraftServer server) {
      long now = System.currentTimeMillis();
      for (ServerPlayer online : server.getPlayerList().getPlayers()) {
         this.book().touch(online.getUUID(), now);
      }

      this.flushStorages();
      if (this.positionsDirty) {
         // Las naves con nexo se guardan como mucho una vez por minuto, no a cada chunk que cruzan.
         this.positionsDirty = false;
         this.state.markChanged();
      }

      for (Company company : List.copyOf(this.book().expiredRelocations(now))) {
         WarMod.LOGGER.info("Compañías: {} se disuelve por no volver a plantar el nexo a tiempo", company.displayName);
         this.dissolve(server, company, "warmod.company.nexus.expired");
      }

      long maxIdle = Math.max(1L, WarMod.config.companyInactivityDays) * 24L * HOUR;
      for (Company company : List.copyOf(this.book().inactive(now, maxIdle))) {
         WarMod.LOGGER.info("Compañías: {} se disuelve por inactividad", company.displayName);
         this.dissolve(server, company, "warmod.company.disband.notice");
      }
   }

   // --- utilidades -------------------------------------------------------------------------------

   /** La entidad del nexo, si su chunk está cargado. */
   public Optional<NexusEntity> findEntity(MinecraftServer server, Company company) {
      if (company.nexus == null || company.nexus.entityUuid == null) {
         return Optional.empty();
      }

      ServerLevel level = levelOf(server, company.nexus.dimension);
      if (level == null) {
         return Optional.empty();
      }

      try {
         Entity entity = level.getEntity(UUID.fromString(company.nexus.entityUuid));
         return entity instanceof NexusEntity nexus ? Optional.of(nexus) : Optional.empty();
      } catch (IllegalArgumentException e) {
         return Optional.empty();
      }
   }

   private static ServerLevel levelOf(MinecraftServer server, String dimension) {
      ResourceLocation id = ResourceLocation.tryParse(dimension);
      return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
   }

   public static String coords(Company.Nexus nexus) {
      String at = (int)Math.floor(nexus.x) + ", " + (int)Math.floor(nexus.y) + ", " + (int)Math.floor(nexus.z);
      return nexus.mobile() ? at + " " + Msg.raw("warmod.company.nexus.aboard") : at;
   }

   /** El estandarte de la compañía en JSON, como lo lleva el nexo; vacío si no tiene. */
   public static String bannerJson(Company company) {
      return company.banner == null ? "" : GSON.toJson(company.banner);
   }

   private static Component nameOf(Company company, NexusEntity entity) {
      return Component.literal("§6⚑ §f" + company.displayName + " §7(" + (int)Math.ceil(entity.getHealth()) + "/" + (int)entity.getMaxHealth() + ")");
   }
}
