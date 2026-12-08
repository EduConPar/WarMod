package com.warmod;

import com.warmod.book.BookSignatureRegistry;
import com.warmod.book.BookSignatureTooltip;
import com.warmod.calendar.CalendarAnnouncer;
import com.warmod.classes.ClassCommand;
import com.warmod.classes.ClassManager;
import com.warmod.calendar.CalendarCommand;
import com.warmod.calendar.CalendarDays;
import com.warmod.command.FactionCommand;
import com.warmod.command.NationCommand;
import com.warmod.command.WarCommand;
import com.warmod.config.WarModConfig;
import com.warmod.domain.NationPermission;
import com.warmod.domain.PlayerInvite;
import com.warmod.dynmap.DynmapBridge;
import com.warmod.dynmap.SeasonWeb;
import com.warmod.i18n.Msg;
import com.warmod.state.StateListener;
import com.warmod.state.WarState;
import com.warmod.state.WarStateStorage;
import com.warmod.war.BorderRenderer;
import com.warmod.war.EnemyBorders;
import com.warmod.war.RegionPainter;
import com.warmod.war.SpectateClientState;
import com.warmod.war.SpectateCyclePayload;
import com.warmod.war.SpectateStatePayload;
import com.warmod.war.TerritoryTitles;
import com.warmod.war.WarTicker;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Punto de entrada.
 *
 * <p>En NeoForge no hay {@code ModInitializer}: la clase lleva {@link Mod} y el constructor recibe el
 * bus del mod, que es donde van los registros (componentes, serializadores, paquetes). Todo lo que
 * antes era un callback de Fabric API se registra aquí como oyente del bus de juego
 * ({@link NeoForge#EVENT_BUS}), en el mismo orden que tenía la versión de Fabric para que se siga
 * leyendo igual.
 */
@Mod(WarMod.MOD_ID)
public class WarMod {
   public static final String MOD_ID = "warmod";
   public static final Logger LOGGER = LoggerFactory.getLogger("warmod");
   /** Config viva del mod. Se rellena en el constructor antes de tocar nada más. */
   public static WarModConfig config;
   /** Mods opcionales detectados al arrancar (ver "optional" en neoforge.mods.toml). */
   public static boolean sereneSeasonsLoaded;
   public static boolean dynmapLoaded;
   public static boolean ironsSpellbooksLoaded;
   public static boolean epicFightLoaded;
   /** Sable, las físicas de Create Aeronautics: con él los nexos pueden ir en naves. */
   public static boolean sableLoaded;
   /** Simple Voice Chat: con él, cada party estrena un grupo de voz privado. */
   public static boolean voiceChatLoaded;
   /** Servidor actual, para que {@link com.warmod.calendar.CalendarApi} pueda leer la fecha sin contexto. */
   public static volatile MinecraftServer currentServer;
   private final WarState state = new WarState();
   /**
    * Estado político vivo, para que otros mods (como bounty) puedan leer naciones y facciones. Solo
    * se crea una instancia, en el constructor.
    */
   private static volatile WarState activeState;

   /** @return null si warMod todavía no ha arrancado. */
   public static WarState state() {
      return activeState;
   }
   private DynmapBridge bridge;
   private RegionPainter painter;
   private WarTicker warTicker;
   private BorderRenderer borders;
   private TerritoryTitles titles;
   private EnemyBorders enemyBorders;
   private WarStateStorage storage;
   private boolean storageHealthy = true;

   public WarMod(IEventBus modBus) {
      activeState = this.state;
      try {
         config = WarModConfig.load(FMLPaths.CONFIGDIR.get());
      } catch (IOException var3) {
         LOGGER.error("Failed to load config, using defaults", var3);
         config = new WarModConfig(WarModConfig.DEFAULT_LANGUAGE);
      }
      com.warmod.protection.NationGrace.configure(config.nationWarGraceDays, config.nationStarterProtectionDays);
      com.warmod.protection.Protection.configure(config.territoryProtection);

      sereneSeasonsLoaded = ModList.get().isLoaded("sereneseasons");
      dynmapLoaded = ModList.get().isLoaded("dynmap");
      ironsSpellbooksLoaded = ModList.get().isLoaded("irons_spellbooks");
      epicFightLoaded = ModList.get().isLoaded("epicfight");
      sableLoaded = ModList.get().isLoaded("sable");
      voiceChatLoaded = ModList.get().isLoaded("voicechat");
      BookSignatureRegistry.register(modBus);
      com.warmod.skills.SkillBookLoot.register(modBus);
      com.warmod.company.CompanyEntities.register(modBus);
      com.warmod.skills.JewelryDamage.register(modBus);
      modBus.addListener(WarMod::registerPayloads);

      Msg.init(config.language());
      this.bridge = new DynmapBridge(this.state, config.dynmapWebPath());
      this.state.addListener(this.bridge);
      com.warmod.company.CompanyService.init(this.state, this.bridge);
      com.warmod.mail.MailService.init(this.state);
      com.warmod.contract.ContractService.init(this.state);
      // Solo si Dynmap está: en un cliente no lo está, y su API ni siquiera se puede cargar.
      if (dynmapLoaded) {
         com.warmod.dynmap.DynmapApiListener.register(this.bridge);
      }
      this.painter = new RegionPainter(this.state);
      this.warTicker = new WarTicker(this.state, this.bridge);
      this.borders = new BorderRenderer(this.state);
      this.titles = new TerritoryTitles(this.state);
      this.enemyBorders = new EnemyBorders(this.state, this.warTicker, this.borders);
      activeTicker = this.warTicker;
      com.warmod.war.WarMapVisibility mapVisibility = new com.warmod.war.WarMapVisibility(this.state, this.bridge);

      IEventBus gameBus = NeoForge.EVENT_BUS;
      gameBus.addListener(net.neoforged.neoforge.event.entity.living.LivingDropsEvent.class, com.warmod.skills.SkillBookLoot::onDrops);
      // Parties: los de la misma no se hacen daño. Va antes que cualquier otro cálculo de daño.
      gameBus.addListener(net.neoforged.bus.api.EventPriority.HIGH, net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent.class,
         com.warmod.party.PartyService.get()::onIncomingDamage);

      // Cualquier menú de servidor, de este mod o de otro, puede sustituirse por una pantalla de FancyMenu.
      com.warmod.fancymenu.MenuMirror.init(gameBus);

      // El sistema de clases se registra entero aquí o no se registra: sus oyentes viven en su propio
      // paquete para no engordar más este constructor, que ya es largo de sobra.
      if (config.enableClasses) {
         ClassManager.init(gameBus);
         // Los árboles cuelgan de la clase: sin clases no hay de quién ser el árbol.
         if (config.enableSkillTrees) {
            com.warmod.skills.SkillManager.init(gameBus);
         }
      }

      // Epic Fight: el coste de stamina por golpe y el descanso de hoguera, que es lo que se quedó
      // warMod al retirar Stamina Interactions Reworked. Se toca detrás de la bandera porque
      // EpicFightCompat se compila contra sus clases y cargarla sin el mod revienta.
      if (epicFightLoaded) {
         try {
            com.warmod.compat.EpicFightCompat.init();
            gameBus.addListener(ServerTickEvent.Post.class, event -> com.warmod.compat.EpicFightCompat.tick(event.getServer()));

            gameBus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
               if (event.getEntity() instanceof ServerPlayer player) {
                  if (config.epicFightPersistStamina) {
                     com.warmod.compat.EpicFightCompat.onLogout(player);
                  } else {
                     com.warmod.compat.EpicFightCompat.forget(player.getUUID());
                  }
               }
            });

            // Quién manda en la regeneración se decide al entrar y al reaparecer, que es cuando los
            // atributos vuelven a los de fábrica.
            gameBus.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
               if (event.getEntity() instanceof ServerPlayer player) {
                  com.warmod.compat.EpicFightCompat.applyRegenOwnership(player, config.epicFightCustomStaminaRegen);
                  if (config.epicFightPersistStamina) {
                     com.warmod.compat.EpicFightCompat.onLogin(player);
                  }
               }
            });
            gameBus.addListener(PlayerEvent.PlayerRespawnEvent.class, event -> {
               if (event.getEntity() instanceof ServerPlayer player) {
                  com.warmod.compat.EpicFightCompat.applyRegenOwnership(player, config.epicFightCustomStaminaRegen);
               }
            });
         } catch (Throwable t) {
            LOGGER.error("No se pudo enganchar la compatibilidad con Epic Fight; su stamina queda como viene de fábrica", t);
         }
      }

      gameBus.addListener(ServerTickEvent.Post.class, event -> {
         MinecraftServer server = event.getServer();
         this.painter.tick(server);
         this.warTicker.tick(server);
         this.borders.tick(server);
         this.titles.tick(server);
         this.enemyBorders.tick(server);
         // En guerra no se puede estar oculto en el Dynmap.
         if (dynmapLoaded) {
            mapVisibility.tick(server);
         }
         // Una vez por minuto: almacenes de nexo a disco, y compañías abandonadas o sin nexo a tiempo, fuera.
         if (server.getTickCount() % 1200 == 0) {
            com.warmod.company.CompanyService.get().sweep(server);
            com.warmod.mail.MailService.get().sweep();
            com.warmod.contract.ContractService.get().sweep(server);
         }

         if (server.getTickCount() % 100 == 0) {
            com.warmod.contract.ContractService.get().tickFast();
         }

         com.warmod.party.PartyService.get().tick(server);
      });
      gameBus.addListener(LevelTickEvent.Post.class, event -> {
         if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
         }

         if (config.enableCalendar) {
            if (sereneSeasonsLoaded && config.alignSeasonToCalendar && level.dimension() == Level.OVERWORLD) {
               alignSeason(level);
            }

            CalendarAnnouncer.tick(level);
         }

         if (dynmapLoaded && config.enableDynmapSeasonWidget) {
            SeasonWeb.tick(level);
         }
      });
      gameBus.addListener(PlayerInteractEvent.RightClickBlock.class, event -> {
         if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof ServerPlayer serverPlayer) {
            BlockPos clicked = event.getPos();
            // El bloque que se va a tocar y el hueco donde iría lo que se coloque: los dos tienen que
            // estar permitidos, porque colocar en el borde afecta al chunk de al lado.
            BlockPos placed = clicked.relative(event.getFace() == null ? net.minecraft.core.Direction.UP : event.getFace());
            // Abrir un cofre no es construir: lo que se pide sobre el bloque tocado depende de si
            // tiene inventario detrás. Donde iría lo que se coloque siempre se pide construir.
            NationPermission needed = level.getBlockEntity(clicked) instanceof net.minecraft.world.Container
               ? NationPermission.CONTAINERS
               : NationPermission.BUILD;
            if (!com.warmod.protection.BlockGuard.allows(this.state, level, clicked, serverPlayer, needed)
               || !com.warmod.protection.BlockGuard.allows(this.state, level, placed, serverPlayer)) {
               serverPlayer.containerMenu.sendAllDataToRemote();
               serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, placed));
               serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, clicked));
               event.setCanceled(true);
               event.setCancellationResult(InteractionResult.FAIL);
               return;
            }

            ItemStack stack = event.getItemStack();
            if (stack.getItem() instanceof BannerItem
               && !this.warTicker.onBannerPlaced(serverPlayer, level, placed, clicked, stack)) {
               serverPlayer.containerMenu.sendAllDataToRemote();
               serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, placed));
               serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, clicked));
               event.setCanceled(true);
               event.setCancellationResult(InteractionResult.FAIL);
            }
         }
      });
      gameBus.addListener(BlockEvent.BreakEvent.class, event -> {
         if (event.getLevel() instanceof ServerLevel level && event.getPlayer() instanceof ServerPlayer serverPlayer) {
            if (!com.warmod.protection.BlockGuard.allows(this.state, level, event.getPos(), serverPlayer)
               || !this.warTicker.onBannerBreaking(serverPlayer, level, event.getPos())) {
               event.setCanceled(true);
            }
         }
      });
      // Nadie puede tapiar el nexo de una compañía a mano: el bloque que lo dejaría sin salida no se pone.
      gameBus.addListener(BlockEvent.EntityPlaceEvent.class, event -> {
         if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof ServerPlayer serverPlayer
            && !serverPlayer.hasPermissions(net.minecraft.commands.Commands.LEVEL_GAMEMASTERS)) {
            java.util.Set<BlockPos> placed = new java.util.HashSet<>();
            if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
               multi.getReplacedBlockSnapshots().forEach(snapshot -> placed.add(snapshot.getPos().immutable()));
            } else {
               placed.add(event.getPos().immutable());
            }

            com.warmod.company.CompanyService companies = com.warmod.company.CompanyService.get();
            if (companies != null && !companies.allowPlacement(level, placed)) {
               serverPlayer.sendSystemMessage(com.warmod.i18n.Msg.err("warmod.company.nexus.err.would_enclose"));
               serverPlayer.containerMenu.sendAllDataToRemote();
               event.setCanceled(true);
            }
         }
      });
      gameBus.addListener(LivingDeathEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            this.warTicker.onPlayerDying(player, event.getSource());
         }
      });
      // Sin cama ni ancla, un mercenario reaparece en el nexo de su compañía.
      gameBus.addListener(net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent.class,
         event -> com.warmod.company.CompanyService.get().onRespawnPosition(event));
      gameBus.addListener(PlayerEvent.PlayerRespawnEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            this.warTicker.onPlayerRespawned(player);
         }
      });
      // Marca de combate entre jugadores, en guerra o fuera de ella: desconectarse marcado es morir.
      if (config.combatTagSeconds > 0) {
         com.warmod.combat.CombatTag combatTag = com.warmod.combat.CombatTag.get();
         gameBus.addListener(LivingDamageEvent.Post.class, event -> combatTag.onDamaged(event.getEntity(), event.getSource()));
         gameBus.addListener(LivingDeathEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
               combatTag.onDeath(player);
            }
         });
         // HIGH: tiene que morir antes de que personajes guarde su cuerpo al desconectarse.
         gameBus.addListener(net.neoforged.bus.api.EventPriority.HIGH, PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
               combatTag.onLogout(player);
            }
         });
         gameBus.addListener(ServerTickEvent.Post.class, event -> combatTag.tick(event.getServer()));
      }
      // Saca de la lista de bajas de una explosión el estandarte de una captura en curso y los
      // bloques que lo sostienen. En Fabric esto era un mixin a la explosión; NeoForge da el evento
      // con la lista ya montada y mutable, que es exactamente el mismo punto de corte.
      gameBus.addListener(ExplosionEvent.Detonate.class, event -> {
         if (event.getLevel() instanceof ServerLevel level) {
            event.getAffectedBlocks().removeIf(pos -> WarTicker.isProtectedBannerBlock(level, pos));
         }
      });
      gameBus.addListener(net.neoforged.neoforge.event.CommandEvent.class, event -> {
         if (dynmapLoaded) {
            mapVisibility.onCommand(event);
         }
      });
      gameBus.addListener(ItemTooltipEvent.class, BookSignatureTooltip::onItemTooltip);
      // El aviso de «esto no protege» va en el tooltip, que es lo único que el jugador mira antes de
      // equiparse una pieza.
      gameBus.addListener(ItemTooltipEvent.class, com.warmod.classes.CosmeticTooltip::onItemTooltip);
      // La armadura cosmética solo se viste en los huecos cosméticos.
      gameBus.addListener(PlayerInteractEvent.RightClickItem.class, com.warmod.classes.CosmeticArmourGuard::onRightClickItem);
      gameBus.addListener(ServerTickEvent.Post.class, event -> com.warmod.classes.CosmeticArmourGuard.tick(event.getServer()));
      gameBus.addListener(ServerStartedEvent.class, event -> {
         MinecraftServer server = event.getServer();
         this.storage = new WarStateStorage(server.getWorldPath(LevelResource.ROOT).resolve("data/warmod/state.json"));
         java.nio.file.Path calendar = server.getWorldPath(LevelResource.ROOT).resolve("data/warmod/calendar.json");
         migrateSkipNightCalendar(server.getWorldPath(LevelResource.ROOT).resolve("data/skipnight/calendar.json"), calendar);
         CalendarDays.load(calendar);
         if (epicFightLoaded) {
            try {
               com.warmod.compat.EpicFightCompat.onServerStarted(config.epicFightWeaponStaminaCosts);
               com.warmod.compat.EpicFightCompat.applyGameRules(server, config.epicFightGameRules);
            } catch (Throwable t) {
               LOGGER.error("No se pudieron resolver las categorías de arma de Epic Fight", t);
            }
         }

         if (config.enableClasses) {
            ClassManager.onServerStarted(
               server.getWorldPath(LevelResource.ROOT).resolve("data/warmod/classes.json"), config.engineerCraftNamespaces
            );
            if (config.enableSkillTrees) {
               com.warmod.skills.SkillManager.onServerStarted(server.getWorldPath(LevelResource.ROOT).resolve("data/warmod/skills.json"));
            }
         }

         try {
            this.storage.load(this.state);
            LOGGER.info("Loaded {} zones and {} factions", this.state.zones().size(), this.state.factions().size());
         } catch (WarStateStorage.CorruptStateException var6) {
            this.storageHealthy = false;
            LOGGER.error(
               "warMod state file is CORRUPT. Political data was NOT loaded and will NOT be saved this session to protect the backup at {}. Fix or delete the state file and restart.",
               var6.backup,
               var6
            );
         } catch (IOException var7) {
            this.storageHealthy = false;
            LOGGER.error("Failed to read warMod state; saving disabled for this session", var7);
         }

         com.warmod.mail.MailService.get().onServerStarted(server, server.getWorldPath(LevelResource.ROOT).resolve("data/warmod/mail.json"));
         com.warmod.party.PartyService.get().onServerStarted(server, server.getWorldPath(LevelResource.ROOT).resolve("data/warmod/parties.json"));
         this.state.addListener(new StateListener() {
            @Override
            public void stateChanged() {
               WarMod.this.saveState();
            }
         });

         for (ServerLevel level : server.getAllLevels()) {
            for (ArmorStand stand : level.getEntities(
               EntityTypeTest.forClass(ArmorStand.class), s -> s.getTags().contains("warmod_hologram")
            )) {
               stand.discard();
            }
         }

         this.bridge.onServerStarted(server);
         currentServer = server;
         if (config.enableCalendar) {
            LOGGER.info("Calendario activo. Fecha actual: {}", com.warmod.calendar.CalendarApi.currentDateString());
         }

         if (dynmapLoaded && config.enableDynmapSeasonWidget) {
            SeasonWeb.onServerStarted();
         }
      });
      gameBus.addListener(ServerStoppingEvent.class, event -> {
         this.saveState();
         if (dynmapLoaded) {
            mapVisibility.releaseAll();
         }
         com.warmod.mail.MailService.get().onServerStopping();
         com.warmod.party.PartyService.get().onServerStopping();
         this.bridge.onServerStopping();
         currentServer = null;
      });
      gameBus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            this.warTicker.onPlayerDisconnect(player);
            this.titles.forget(player);
            this.state.companies().touch(player.getUUID(), System.currentTimeMillis());
            com.warmod.party.PartyService.get().onLogout(player);
         }
      });
      gameBus.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
         if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
         }

         this.warTicker.onPlayerJoin(player);
         CompletableFuture.delayedExecutor(15L, TimeUnit.SECONDS).execute(() -> this.bridge.refreshDescriptions());
         // Estar conectado cuenta como actividad de su compañía: es lo que la salva de disolverse por abandono.
         this.state.companies().touch(player.getUUID(), System.currentTimeMillis());
         List<PlayerInvite> companyInvites = this.state.companies().invitesFor(player.getUUID());
         if (!companyInvites.isEmpty()) {
            String companyNames = companyInvites.stream()
               .map(i -> this.state.companies().byId(i.zoneId()).map(c -> c.displayName).orElse(i.zoneId()))
               .collect(Collectors.joining(", "));
            player.sendSystemMessage(Msg.info("warmod.login.company_invites", companyNames));
         }

         com.warmod.mail.MailService.get().loginSummary(player);
         com.warmod.party.PartyService.get().onLogin(player);
         List<PlayerInvite> invites = this.state.invitesFor(player.getUUID());
         if (!invites.isEmpty()) {
            String zoneNames = invites.stream()
               .map(i -> this.state.zone(i.zoneId()).map(z -> z.displayName).orElse(i.zoneId()))
               .collect(Collectors.joining(", "));
            player.sendSystemMessage(Msg.info("warmod.login.invites", zoneNames));
         }
      });
      gameBus.addListener(RegisterCommandsEvent.class, event -> {
         new NationCommand(this.state, this.bridge, this.painter, this.borders).register(event.getDispatcher());
         new FactionCommand(this.state).register(event.getDispatcher());
         new com.warmod.command.LeaderCommands(this.state).register(event.getDispatcher());
         new com.warmod.command.CompanyCommand(this.state, this.painter).register(event.getDispatcher());
         new com.warmod.mail.MailCommand(this.state).register(event.getDispatcher());
         new com.warmod.contract.ContractCommand(this.state).register(event.getDispatcher());
         new WarCommand(this.state, this.warTicker).register(event.getDispatcher());
         com.warmod.party.PartyCommand.register(event.getDispatcher());
         com.warmod.fancymenu.MenuMirror.register(event.getDispatcher());
         com.warmod.command.WarModCommand.register(event.getDispatcher());
         if (config.enableCalendar) {
            CalendarCommand.register(event.getDispatcher());
         }

         if (config.enableClasses) {
            ClassCommand.register(event.getDispatcher());
            if (config.enableSkillTrees) {
               com.warmod.skills.SkillCommand.register(event.getDispatcher());
               com.warmod.skills.SkillTreeCommand.register(event.getDispatcher());
            }
         }
      });
      LOGGER.info("warMod initialized (Serene Seasons: {}, Dynmap: {}, Iron's Spellbooks: {}, Epic Fight: {}, Simple Voice Chat: {})", sereneSeasonsLoaded, dynmapLoaded, ironsSpellbooksLoaded, epicFightLoaded, voiceChatLoaded);
   }

   /**
    * Los paquetes se declaran en el bus del mod, no al vuelo. Van como {@code optional()} porque el
    * mod tiene que seguir funcionando contra un cliente que no lo lleve: el servidor comprueba antes
    * de enviar (ver {@code WarTicker}) y el cliente, si no puede enviar, simplemente no manda nada.
    */
   private static void registerPayloads(RegisterPayloadHandlersEvent event) {
      PayloadRegistrar registrar = event.registrar("1").optional();
      registrar.playToServer(
         SpectateCyclePayload.TYPE,
         SpectateCyclePayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> {
            WarTicker ticker = activeTicker;
            if (ticker != null && context.player() instanceof ServerPlayer player) {
               ticker.cycleSpectate(player, payload.direction());
            }
         })
      );
      registrar.playToClient(
         com.warmod.classes.ClassSyncPayload.TYPE,
         com.warmod.classes.ClassSyncPayload.CODEC,
         (payload, context) -> context.enqueueWork(
            () -> com.warmod.classes.ClassClientState.set(com.warmod.classes.PlayerClass.byId(payload.classId()).orElse(null))
         )
      );
      registrar.playToClient(
         com.warmod.fancymenu.CharacterSlotsPayload.TYPE,
         com.warmod.fancymenu.CharacterSlotsPayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> com.warmod.client.CharacterSlotsClient.apply(payload.slots()))
      );
      registrar.playToClient(
         com.warmod.fancymenu.MenuMirrorPayload.TYPE,
         com.warmod.fancymenu.MenuMirrorPayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> com.warmod.client.MenuMirrorClient.apply(payload))
      );
      registrar.playToClient(
         com.warmod.classes.NativeClassScreenPayload.TYPE,
         com.warmod.classes.NativeClassScreenPayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> com.warmod.client.ClassScreen.open(payload.weapons(), payload.spells(), payload.picks()))
      );
      registrar.playToClient(
         com.warmod.classes.OpenClassScreenPayload.TYPE,
         com.warmod.classes.OpenClassScreenPayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> com.warmod.client.FancyMenuScreens.open(payload.gui()))
      );
      registrar.playToClient(
         com.warmod.classes.ClassOfferPayload.TYPE,
         com.warmod.classes.ClassOfferPayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> com.warmod.client.ClassOfferVariables.apply(payload.spells()))
      );
      registrar.playToClient(
         com.warmod.skills.SkillTreesPayload.TYPE,
         com.warmod.skills.SkillTreesPayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> com.warmod.skills.SkillClientState.setTrees(payload.trees(), payload.scaling()))
      );
      registrar.playToClient(
         com.warmod.skills.SkillStatePayload.TYPE,
         com.warmod.skills.SkillStatePayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> {
            com.warmod.skills.SkillClientState.setState(
               payload.classId(), payload.points(), payload.treeCost(), payload.extraTrees(), payload.unlocked()
            );
            if (payload.open()) {
               com.warmod.client.ClientHooks.openSkillTree();
            }
         })
      );
      registrar.playToServer(
         com.warmod.skills.SkillEditPayload.TYPE,
         com.warmod.skills.SkillEditPayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> {
            if (config.enableClasses && config.enableSkillTrees && context.player() instanceof ServerPlayer player) {
               com.warmod.skills.SkillManager.edit(player, payload.operation());
            }
         })
      );
      registrar.playToServer(
         com.warmod.skills.SkillUnlockTreePayload.TYPE,
         com.warmod.skills.SkillUnlockTreePayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> {
            if (config.enableClasses && config.enableSkillTrees && context.player() instanceof ServerPlayer player) {
               com.warmod.skills.SkillManager.unlockTree(player, payload.treeId());
            }
         })
      );
      registrar.playToServer(
         com.warmod.skills.SkillUnlockPayload.TYPE,
         com.warmod.skills.SkillUnlockPayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> {
            if (config.enableClasses && config.enableSkillTrees && context.player() instanceof ServerPlayer player) {
               com.warmod.skills.SkillManager.unlock(player, payload.treeId(), payload.nodeId());
            }
         })
      );
      // No trae nada: que el cliente tenga este canal le dice al servidor que pinta el libro de la compañía.
      registrar.playToClient(
         com.warmod.fancymenu.NativeBookPayload.TYPE,
         com.warmod.fancymenu.NativeBookPayload.CODEC,
         (payload, context) -> {
         }
      );
      registrar.playToClient(
         com.warmod.mail.OpenChatPayload.TYPE,
         com.warmod.mail.OpenChatPayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> com.warmod.client.ClientHooks.openChat(payload.text()))
      );
      registrar.playToClient(
         com.warmod.party.PartyLocatorPayload.TYPE,
         com.warmod.party.PartyLocatorPayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> com.warmod.client.ClientHooks.setPartyLocator(payload.points()))
      );
      registrar.playToClient(
         SpectateStatePayload.TYPE,
         SpectateStatePayload.CODEC,
         (payload, context) -> context.enqueueWork(() -> SpectateClientState.set(payload.active(), payload.targetId()))
      );
   }

   /** El ticker vivo, para que el manejador estático del paquete pueda llegar a él. */
   private static volatile WarTicker activeTicker;

   /**
    * Fija el ciclo de estaciones al punto que le corresponde a la fecha de hoy. Se hace cada tick
    * porque es solo asignar un entero: Serene Seasons ya guarda y sincroniza con los clientes cada
    * 20 ticks por su cuenta, así que no hace falta hacerlo aquí.
    */
   private static void alignSeason(ServerLevel level) {
      if (seasonAlignBroken) {
         return;
      }

      try {
         long time = level.getDayTime();
         com.warmod.compat.SereneSeasonsCompat.alignCycle(
            level, com.warmod.calendar.CalendarDays.dateFor(time / 24000L), Math.floorMod(time, 24000L) / 24000.0F
         );
      } catch (Throwable t) {
         seasonAlignBroken = true;
         LOGGER.error("No se pudo alinear el ciclo de Serene Seasons con la fecha; los colores se desfasarán.", t);
      }
   }

   private static boolean seasonAlignBroken;

   /**
    * Un mundo que venga de Fabric puede traer el calendario de SkipNight en {@code data/skipnight/}.
    * El formato es el mismo, así que la primera vez se copia tal cual y la fecha sigue donde estaba en
    * vez de volver al 1 de marzo del año 1. El fichero de SkipNight no se toca.
    */
   private static void migrateSkipNightCalendar(java.nio.file.Path skipNight, java.nio.file.Path warMod) {
      if (java.nio.file.Files.exists(warMod) || !java.nio.file.Files.exists(skipNight)) {
         return;
      }

      try {
         java.nio.file.Files.createDirectories(warMod.getParent());
         java.nio.file.Files.copy(skipNight, warMod);
         LOGGER.info("Calendario de SkipNight copiado a {}", warMod);
      } catch (IOException e) {
         LOGGER.error("No se pudo copiar el calendario de SkipNight; la fecha empezará de cero", e);
      }
   }

   private void saveState() {
      if (this.storage != null) {
         if (!this.storageHealthy) {
            LOGGER.warn("Skipping warMod state save: state file was corrupt at startup");
         } else {
            try {
               this.storage.save(this.state);
            } catch (IOException var2) {
               LOGGER.error("Failed to save warMod state", var2);
            }
         }
      }
   }
}
