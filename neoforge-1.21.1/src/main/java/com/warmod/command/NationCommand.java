package com.warmod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.warmod.domain.BannerData;
import com.warmod.domain.ChunkKey;
import com.warmod.domain.MarkerRef;
import com.warmod.domain.War;
import com.warmod.domain.Zone;
import com.warmod.dynmap.ColorUtil;
import com.warmod.dynmap.DynmapBridge;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import com.warmod.war.BorderRenderer;
import com.warmod.war.RegionPainter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatternLayers.Layer;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.world.phys.Vec3;
import org.dynmap.markers.AreaMarker;

public final class NationCommand {
   private final WarState state;
   private final DynmapBridge bridge;
   private final RegionPainter painter;
   private final BorderRenderer borders;
   private static final int MAP_RADIUS = 4;
   private static final int UNDO_HISTORY = 10;
   private final Map<UUID, ArrayDeque<Map<String, Set<Long>>>> undoHistory = new HashMap<>();

   public NationCommand(WarState state, DynmapBridge bridge, RegionPainter painter, BorderRenderer borders) {
      this.state = state;
      this.bridge = bridge;
      this.painter = painter;
      this.borders = borders;
   }

   public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         Commands.literal("nation")
            // --- abierto a cualquiera ---------------------------------------------------
            .then(Commands.literal("menu").executes(this::menu))
            .then(Commands.literal("list").executes(this::list))
            .then(Commands.literal("info")
               .executes(this::info)
               .then(zoneArg().executes(this::info)))
            .then(Commands.literal("create")
               .then(Commands.argument("nombre", StringArgumentType.string()).executes(this::create)))
            .then(Commands.literal("accept")
               .then(zoneArg().executes(this::acceptInvite)))
            .then(Commands.literal("decline")
               .then(zoneArg().executes(this::declineInvite)))
            .then(Commands.literal("leave")
               .executes(this::leave)
               .then(zoneArg().executes(this::leave)))
            .then(Commands.literal("border")
               .executes(ctx -> this.borderShow(ctx, false))
               .then(Commands.literal("off").executes(this::borderOff))
               .then(zoneArg()
                  .executes(ctx -> this.borderShow(ctx, false))
                  .then(regionArg().executes(ctx -> this.borderShow(ctx, true)))))

            // --- gobierno de la zona: lo filtra governedZone() ---------------------------
            .then(Commands.literal("protection")
               .then(Commands.literal("drop")
                  .executes(ctx -> this.dropStarterProtection(ctx, false))
                  .then(Commands.literal("confirm").executes(ctx -> this.dropStarterProtection(ctx, true)))))
            .then(Commands.literal("disband")
               .executes(ctx -> this.disband(ctx, false))
               .then(Commands.literal("confirm").executes(ctx -> this.disband(ctx, true))))
            .then(Commands.literal("invite")
               .then(Commands.argument("player", GameProfileArgument.gameProfile())
                  .executes(this::invite)
                  .then(zoneArg().executes(this::invite))))
            .then(Commands.literal("kick")
               .then(Commands.argument("player", GameProfileArgument.gameProfile())
                  .executes(this::kick)
                  .then(zoneArg().executes(this::kick))))
            .then(Commands.literal("rename")
               .then(Commands.argument("name", StringArgumentType.string())
                  .executes(this::rename)
                  .then(zoneArg().executes(this::rename))))
            .then(Commands.literal("banner")
               .executes(this::setBanner)
               .then(Commands.literal("clear")
                  .executes(this::clearBanner)
                  .then(zoneArg().executes(this::clearBanner)))
               .then(zoneArg().executes(this::setBanner)))
            .then(Commands.literal("setcolor")
               .then(Commands.literal("fill")
                  .then(colorArg()
                     .executes(ctx -> this.setColor(ctx, false, true))
                     .then(zoneArg().executes(ctx -> this.setColor(ctx, false, true)))))
               .then(Commands.literal("border")
                  .then(colorArg()
                     .executes(ctx -> this.setColor(ctx, true, false))
                     .then(zoneArg().executes(ctx -> this.setColor(ctx, true, false)))))
               .then(colorArg()
                  .executes(ctx -> this.setColor(ctx, true, true))
                  .then(zoneArg().executes(ctx -> this.setColor(ctx, true, true)))))
            .then(Commands.literal("capital")
               .then(Commands.literal("clear")
                  .executes(ctx -> this.setCapital(ctx, true))
                  .then(zoneArg().executes(ctx -> this.setCapital(ctx, true))))
               .then(regionArg()
                  .executes(ctx -> this.setCapital(ctx, false))
                  .then(zoneArg().executes(ctx -> this.setCapital(ctx, false)))))
            .then(Commands.literal("guarantee")
               .then(Commands.literal("add")
                  .then(targetArg()
                     .executes(this::addGuarantee)
                     .then(zoneArg().executes(this::addGuarantee))))
               .then(Commands.literal("remove")
                  .then(targetArg()
                     .executes(this::removeGuarantee)
                     .then(zoneArg().executes(this::removeGuarantee))))
               .then(Commands.literal("list")
                  .executes(this::listGuarantees)
                  .then(zoneArg().executes(this::listGuarantees))))
            .then(Commands.literal("colony")
               .then(Commands.literal("attach")
                  .then(targetArg()
                     .executes(this::offerColony)
                     .then(capitalArg().executes(this::offerColony))))
               .then(Commands.literal("accept").then(capitalArg().executes(this::acceptColony)))
               .then(Commands.literal("decline").then(capitalArg().executes(this::declineColony)))
               .then(Commands.literal("detach").then(colonyArg().executes(this::detachColony)))
               .then(Commands.literal("list")
                  .executes(this::listColonies)
                  .then(zoneArg().executes(this::listColonies))))

            // --- territorio: también del líder, sobre su propia zona ---------------------
            .then(Commands.literal("chunk")
               .then(Commands.literal("claim")
                  .executes(ctx -> this.chunkClaim(ctx, 0))
                  .then(radiusArgument().executes(ctx -> this.chunkClaim(ctx, radiusArg(ctx))))
                  .then(zoneArg()
                     .executes(ctx -> this.chunkClaim(ctx, 0))
                     .then(radiusArgument().executes(ctx -> this.chunkClaim(ctx, radiusArg(ctx))))
                     // forma con coordenadas: es lo que ejecutan los cuadros de /nation chunk map
                     .then(Commands.argument("cx", IntegerArgumentType.integer())
                        .then(Commands.argument("cz", IntegerArgumentType.integer()).executes(this::chunkClaimAtCoords)))))
               .then(Commands.literal("unclaim")
                  .executes(ctx -> this.chunkUnclaim(ctx, 0))
                  .then(radiusArgument().executes(ctx -> this.chunkUnclaim(ctx, radiusArg(ctx)))))
               .then(Commands.literal("map")
                  .executes(this::chunkMap)
                  .then(zoneArg().executes(this::chunkMap)))
               .then(Commands.literal("undo").executes(this::chunkUndo)))
            .then(Commands.literal("region")
               .then(Commands.literal("paint")
                  .then(Commands.literal("off").executes(this::regionPaintOff))
                  .then(regionArg()
                     .executes(ctx -> this.regionPaint(ctx, false))
                     .then(Commands.literal("erase").executes(ctx -> this.regionPaint(ctx, true)))))
               .then(Commands.literal("map").then(regionArg().executes(this::regionMap)))
               .then(Commands.literal("toggleat")
                  .then(zoneArg()
                     .then(regionArg()
                        .then(Commands.argument("cx", IntegerArgumentType.integer())
                           .then(Commands.argument("cz", IntegerArgumentType.integer()).executes(this::regionToggleAt))))))
               .then(Commands.literal("create")
                  .then(regionArg()
                     .executes(this::regionCreate)
                     .then(zoneArg().executes(this::regionCreate))))
               .then(Commands.literal("list").executes(this::regionList))
               .then(Commands.literal("delete").then(regionArg().executes(this::regionDelete)))
               .then(Commands.literal("rename")
                  .then(regionArg()
                     .then(Commands.argument("newname", StringArgumentType.string()).executes(this::regionRename))))
               .then(Commands.literal("owner").then(regionArg().executes(this::regionOwner)))
               .then(Commands.literal("transfer")
                  .then(regionArg()
                     .then(Commands.argument("newowner", StringArgumentType.string())
                        .suggests(WarSuggestions.zones(this.state))
                        .executes(this::regionTransfer)))))

            // --- staff -------------------------------------------------------------------
            .then(Commands.literal("admin")
               .requires(Perms::isAdmin)
               .then(Commands.literal("abandon")
                  .then(zoneArg()
                     .executes(ctx -> this.setAbandoned(ctx, true))
                     .then(Commands.argument("abandoned", BoolArgumentType.bool())
                        .executes(ctx -> this.setAbandoned(ctx, BoolArgumentType.getBool(ctx, "abandoned"))))))
               .then(Commands.literal("forceattach")
                  .then(capitalArg().then(targetArg().executes(this::forceAttach))))
               .then(Commands.literal("chunk")
                  .then(Commands.literal("transfer")
                     .then(zoneArg()
                        .executes(ctx -> this.chunkTransfer(ctx, 0))
                        .then(radiusArgument().executes(ctx -> this.chunkTransfer(ctx, radiusArg(ctx))))))))
      );
   }

   private static RequiredArgumentBuilder<CommandSourceStack, String> named(String name) {
      return Commands.argument(name, StringArgumentType.string());
   }

   private RequiredArgumentBuilder<CommandSourceStack, String> zoneArg() {
      return named("zone").suggests(WarSuggestions.zones(this.state));
   }

   private RequiredArgumentBuilder<CommandSourceStack, String> targetArg() {
      return named("target").suggests(WarSuggestions.zones(this.state));
   }

   private RequiredArgumentBuilder<CommandSourceStack, String> capitalArg() {
      return named("capital").suggests(WarSuggestions.zones(this.state));
   }

   private RequiredArgumentBuilder<CommandSourceStack, String> colonyArg() {
      return named("colony").suggests(WarSuggestions.zones(this.state));
   }

   private static RequiredArgumentBuilder<CommandSourceStack, String> regionArg() {
      return named("region");
   }

   private static RequiredArgumentBuilder<CommandSourceStack, String> colorArg() {
      return named("color");
   }

   private static RequiredArgumentBuilder<CommandSourceStack, Integer> radiusArgument() {
      return Commands.argument("radius", IntegerArgumentType.integer(0, 32));
   }




   /**
    * Marca una zona como abandonada, o la devuelve a la vida.
    *
    * <p>Una abandonada se pinta en el mapa como una colonia pero con {@code [ABANDONADO]} en lugar
    * del nombre de su capital, y deja de admitir cualquier gestión: ni guerras, ni facciones, ni
    * altas y bajas de gente. Solo un administrador puede ponerla o quitarla.
    */
   /**
    * Abre el menú de la nación. Lo puede abrir cualquier miembro: casi todo lo que enseña es
    * consulta, y lo que no, lo filtra cada pantalla por permiso.
    */
   private int menu(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      if (playerOpt.isEmpty()) {
         return 0;
      }

      ServerPlayer player = playerOpt.get();
      Optional<Zone> zone = this.state.zonesLedBy(player.getUUID()).stream().findFirst();
      if (zone.isEmpty()) {
         zone = this.state.zones().stream().filter(z -> z.isInhabitant(player.getUUID())).findFirst();
      }

      if (zone.isEmpty()) {
         source.sendFailure(Msg.err("warmod.err.lead_none"));
         return 0;
      }

      com.warmod.menu.NationMenu.open(this.state, this.painter, player, zone.get());
      return 1;
   }

   /**
    * Funda una nación. Es de cualquiera: ya no hace falta que un admin dibuje antes un área en
    * Dynmap, porque el marcador se crea solo y el polígono lo dibuja el propio territorio.
    *
    * <p>La nación nace con el chunk donde estás, por dos razones: sin territorio no habría nada que
    * pintar en el mapa, y así el primer chunk queda anclado a un sitio concreto en vez de flotando.
    */
   private int create(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      if (playerOpt.isEmpty()) {
         return 0;
      }

      ServerPlayer player = playerOpt.get();
      String name = StringArgumentType.getString(ctx, "nombre").trim();
      if (name.isEmpty()) {
         source.sendFailure(Msg.err("warmod.nation.create.err.name"));
         return 0;
      }

      if (!this.state.zonesLedBy(player.getUUID()).isEmpty()) {
         source.sendFailure(Msg.err("warmod.nation.create.err.already_leads"));
         return 0;
      }

      // Se guarda el nombre con el que Dynmap conoce este mundo, no el id de dimensión: es el que
      // hay que darle al crear el área, y si no coincide el territorio no se dibuja en el mapa.
      ServerLevel level = (ServerLevel)player.level();
      String world = this.bridge.worldNameFor(level);
      String dimension = level.dimension().location().toString();
      long here = ChunkKey.pack(player.chunkPosition().x, player.chunkPosition().z);
      Optional<Zone> owner = this.state.zoneOwningChunk(here, z -> DynmapBridge.worldMatches(z.world, dimension));
      if (owner.isPresent()) {
         source.sendFailure(Msg.err("warmod.nation.create.err.occupied", owner.get().displayName));
         return 0;
      }

      Optional<com.warmod.domain.Company> camp = this.state.companies().campAt(dimension, player.chunkPosition().x, player.chunkPosition().z);
      if (camp.isPresent()) {
         source.sendFailure(Msg.err("warmod.nation.create.err.occupied", camp.get().displayName));
         return 0;
      }

      WarState.Registration registration = this.state.createZone(name, world, player.getUUID());
      if (registration.result() != WarState.RegisterResult.OK) {
         source.sendFailure(Msg.err("warmod.nation.create.err.name_taken", name));
         return 0;
      }

      Zone zone = registration.zone();
      this.state.claimChunks(zone, List.of(here), z -> DynmapBridge.worldMatches(z.world, dimension));
      CommandUtil.success(source, Msg.ok("warmod.nation.create.ok", zone.displayName, zone.id));
      source.sendSystemMessage(foundingNotice(zone));
      return 1;
   }

   /** Lo que trae una nación recién fundada: gracia contra la guerra y protección gratis. */
   public static Component foundingNotice(Zone zone) {
      return Msg.info(
         "warmod.nation.grace.founded",
         com.warmod.protection.ProtectionCosts.formatDays(com.warmod.protection.NationGrace.graceDaysLeft(zone)),
         com.warmod.protection.ProtectionCosts.formatDays(com.warmod.protection.Protection.starterDaysLeft(zone))
      );
   }

   /** Renuncia a la protección gratis de nación nueva. No se puede recuperar, así que pide confirmación. */
   private int dropStarterProtection(CommandContext<CommandSourceStack> ctx, boolean confirmed) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      }

      Zone zone = zoneOpt.get();
      double left = com.warmod.protection.Protection.starterDaysLeft(zone);
      if (left <= 0.0) {
         source.sendFailure(Msg.err("warmod.nation.protection.drop.none", zone.displayName));
         return 0;
      }

      if (!confirmed) {
         source.sendFailure(Msg.err("warmod.nation.protection.drop.confirm", zone.displayName,
            com.warmod.protection.ProtectionCosts.formatDays(left)));
         return 0;
      }

      com.warmod.protection.Protection.dropStarter(this.state, zone);
      CommandUtil.success(source, Msg.ok("warmod.nation.protection.drop.ok", zone.displayName));
      return 1;
   }

   /**
    * Disuelve tu nación. El territorio queda libre —los chunks se van con la zona— y las colonias
    * pasan a ser independientes en vez de heredarse. Pide confirmación si arrastra a alguien más.
    */
   private int disband(CommandContext<CommandSourceStack> ctx, boolean confirmed) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      }

      Zone zone = zoneOpt.get();
      boolean foundedFaction = zone.factionId != null
         && this.state.faction(zone.factionId).map(f -> f.founderZoneId.equals(zone.id)).orElse(false);
      int colonies = this.state.coloniesOf(zone.id).size();
      int chunks = zone.chunks.size();
      if (!confirmed) {
         source.sendFailure(
            Msg.err("warmod.nation.disband.confirm", zone.displayName, String.valueOf(chunks), String.valueOf(colonies))
         );
         return 0;
      }

      MarkerRef marker = zone.marker;
      String disbandedId = zone.id;
      List<String> freed = this.state.unregisterZone(zone);
      // La zona ya no existe, así que nadie va a volver a pintar su geometría: hay que quitarla del
      // mapa a mano o los chunks reclamados se quedan dibujados para siempre.
      this.bridge.clearZone(disbandedId, marker);
      CommandUtil.success(source, Msg.ok("warmod.nation.disband.ok", zone.displayName, String.valueOf(chunks)));
      if (!freed.isEmpty() || foundedFaction) {
         CommandUtil.success(source, Msg.info("warmod.nation.disband.freed", String.valueOf(freed.size())));
      }

      return 1;
   }

   private int setAbandoned(CommandContext<CommandSourceStack> ctx, boolean abandoned) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zone = CommandUtil.targetZone(ctx, this.state, "zone");
      if (zone.isEmpty()) {
         return 0;
      }

      Zone target = zone.get();
      if (target.isAbandoned() == abandoned) {
         source.sendFailure(Msg.err(abandoned ? "warmod.abandon.already" : "warmod.abandon.already_not", target.displayName));
         return 0;
      }

      this.state.setAbandoned(target, abandoned);
      this.bridge.refreshDescriptions();
      source.sendSuccess(() -> Msg.ok(abandoned ? "warmod.abandon.set" : "warmod.abandon.unset", target.displayName), true);
      return 1;
   }


   private int forceAttach(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> capital = this.resolveNamed(source, "capital", ctx);
      Optional<Zone> target = this.resolveNamed(source, "target", ctx);
      if (!capital.isEmpty() && !target.isEmpty()) {
         WarState.ColonyResult result = this.state.forceAttach(capital.get(), target.get());
         if (result != WarState.ColonyResult.OK) {
            source.sendFailure(Msg.err(colonyErrKey(result), target.get().displayName));
            return 0;
         } else {
            CommandUtil.success(source, Msg.ok("warmod.nation.colony.accept.ok", target.get().displayName, capital.get().displayName));
            return 1;
         }
      } else {
         return 0;
      }
   }

   private int list(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Collection<Zone> zones = this.state.zones();
      CommandUtil.success(source, Msg.info("warmod.nation.list.header", String.valueOf(zones.size())));

      for (Zone zone : zones) {
         StringBuilder line = new StringBuilder("- ").append(zone.displayName).append(" (").append(zone.id).append(")");
         if (zone.isColony()) {
            line.append(Msg.raw("warmod.nation.list.colony_suffix", this.state.zone(zone.parentZoneId).map(z -> z.displayName).orElse(zone.parentZoneId)));
         }

         this.state.effectiveFaction(zone).ifPresent(f -> line.append(Msg.raw("warmod.nation.list.faction_suffix", f.displayName)));
         CommandUtil.success(source, Component.literal(line.toString()));
      }

      return zones.size();
   }

   private int info(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.targetZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         Zone zone = zoneOpt.get();
         MinecraftServer server = source.getServer();
         CommandUtil.success(source, Msg.info("warmod.nation.info.header", zone.displayName, zone.id));
         if (zone.isColony()) {
            CommandUtil.success(
               source, Msg.info("warmod.nation.info.capital", this.state.zone(zone.parentZoneId).map(z -> z.displayName).orElse(zone.parentZoneId))
            );
         }

         CommandUtil.success(source, Msg.info("warmod.nation.info.leaders", this.names(server, zone.leaders)));
         CommandUtil.success(source, Msg.info("warmod.nation.info.members", zone.members.isEmpty() ? Msg.raw("warmod.none") : this.names(server, zone.members)));
         CommandUtil.success(
            source, Msg.info("warmod.nation.info.faction", this.state.effectiveFaction(zone).map(f -> f.displayName).orElse(Msg.raw("warmod.none")))
         );
         List<Zone> colonies = this.state.coloniesOf(zone.id);
         if (!colonies.isEmpty()) {
            CommandUtil.success(source, Msg.info("warmod.nation.info.colonies", colonies.stream().map(c -> c.displayName).collect(Collectors.joining(", "))));
         }

         if (!zone.chunks.isEmpty()) {
            CommandUtil.success(source, Msg.info("warmod.nation.info.chunks", String.valueOf(zone.chunks.size())));
         }

         String guarantorNames = this.allGuarantorNames(zone);
         if (!guarantorNames.isEmpty()) {
            CommandUtil.success(source, Msg.info("warmod.nation.info.guaranteed_by", guarantorNames));
         }

         List<Zone> guaranteed = this.state.guaranteedBy(zone.id);
         if (!guaranteed.isEmpty()) {
            CommandUtil.success(source, Msg.info("warmod.nation.info.guarantees", names(guaranteed)));
         }

         if (zone.color != null) {
            CommandUtil.success(source, Msg.info("warmod.nation.info.color", ColorUtil.toHex(zone.color)));
         }

         if (zone.fillColor != null && !zone.fillColor.equals(zone.color)) {
            CommandUtil.success(source, Msg.info("warmod.nation.info.fill_color", ColorUtil.toHex(zone.fillColor)));
         }

         CommandUtil.success(source, Msg.info("warmod.nation.info.marker", zone.marker.markerSetId(), zone.marker.markerId()));
         if (this.bridge.isOrphan(zone)) {
            source.sendFailure(Msg.err("warmod.nation.info.orphan"));
         }

         return 1;
      }
   }


   private int invite(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         Optional<GameProfile> target = CommandUtil.singleProfile(source, GameProfileArgument.getGameProfiles(ctx, "player"));
         if (target.isEmpty()) {
            return 0;
         } else {
            Zone zone = zoneOpt.get();
            WarState.InviteResult result = this.state.invitePlayer(zone, target.get().getId(), System.currentTimeMillis());
            switch (result) {
               case ALREADY_MEMBER:
                  source.sendFailure(Msg.err("warmod.nation.invite.already_member", target.get().getName(), zone.displayName));
                  break;
               case ALREADY_INVITED:
                  source.sendFailure(Msg.err("warmod.nation.invite.already_invited", target.get().getName(), zone.displayName));
                  break;
               case IN_COMPANY:
                  source.sendFailure(Msg.err("warmod.nation.invite.in_company", target.get().getName()));
                  break;
               case OK:
                  CommandUtil.success(source, Msg.ok("warmod.nation.invite.sent", target.get().getName(), zone.displayName));
                  CommandUtil.notifyPlayer(
                     source.getServer(),
                     target.get().getId(),
                     Msg.t("warmod.nation.invite.received", zone.displayName)
                        .append(CommandUtil.acceptDeclineButtons("/nation accept " + zone.id, "/nation decline " + zone.id))
                  );
            }

            return result == WarState.InviteResult.OK ? 1 : 0;
         }
      }
   }

   private int acceptInvite(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      // Responde el invitado, que aún no gobierna nada: basta con que la zona exista.
      Optional<Zone> zone = CommandUtil.targetZone(ctx, this.state, "zone");
      if (!player.isEmpty() && !zone.isEmpty()) {
         WarState.AcceptInviteResult result = this.state.acceptInvite(player.get().getUUID(), zone.get());
         if (result == WarState.AcceptInviteResult.NO_INVITE) {
            source.sendFailure(Msg.err("warmod.nation.accept.none", zone.get().displayName));
            return 0;
         } else if (result == WarState.AcceptInviteResult.IN_COMPANY) {
            source.sendFailure(Msg.err("warmod.nation.accept.in_company", zone.get().displayName));
            return 0;
         } else {
            CommandUtil.success(source, Msg.ok("warmod.nation.accept.ok", zone.get().displayName));
            CommandUtil.notifyPlayers(
               source.getServer(),
               zone.get().leaders,
               Msg.info("warmod.nation.accept.leader_notice", player.get().getGameProfile().getName(), zone.get().displayName)
            );
            return 1;
         }
      } else {
         return 0;
      }
   }

   private int declineInvite(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      Optional<Zone> zone = CommandUtil.targetZone(ctx, this.state, "zone");
      if (!player.isEmpty() && !zone.isEmpty()) {
         WarState.AcceptInviteResult result = this.state.declineInvite(player.get().getUUID(), zone.get());
         if (result == WarState.AcceptInviteResult.NO_INVITE) {
            source.sendFailure(Msg.err("warmod.nation.accept.none", zone.get().displayName));
            return 0;
         } else {
            CommandUtil.success(source, Msg.ok("warmod.nation.decline.ok", zone.get().displayName));
            return 1;
         }
      } else {
         return 0;
      }
   }

   private int kick(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         Optional<GameProfile> target = CommandUtil.singleProfile(source, GameProfileArgument.getGameProfiles(ctx, "player"));
         if (target.isEmpty()) {
            return 0;
         } else {
            Zone zone = zoneOpt.get();
            WarState.KickResult result = this.state.kick(zone, target.get().getId());
            switch (result) {
               case NOT_MEMBER:
                  source.sendFailure(Msg.err("warmod.nation.kick.not_member", target.get().getName(), zone.displayName));
                  break;
               case IS_LEADER:
                  source.sendFailure(Msg.err("warmod.nation.kick.is_leader", target.get().getName()));
                  break;
               case MERCENARY:
                  source.sendFailure(Msg.err("warmod.contract.err.mercenary_kick", target.get().getName()));
                  break;
               case OK:
                  CommandUtil.success(source, Msg.ok("warmod.nation.kick.ok", target.get().getName(), zone.displayName));
                  CommandUtil.notifyPlayer(source.getServer(), target.get().getId(), Msg.info("warmod.nation.kick.notice", zone.displayName));
            }

            return result == WarState.KickResult.OK ? 1 : 0;
         }
      }
   }

   private int leave(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      if (playerOpt.isEmpty()) {
         return 0;
      } else {
         ServerPlayer player = playerOpt.get();
         Optional<String> arg = CommandUtil.optionalString(ctx, "zone");
         Optional<Zone> zoneOpt;
         if (arg.isPresent()) {
            zoneOpt = this.state.resolveZone(arg.get());
            if (zoneOpt.isEmpty()) {
               source.sendFailure(Msg.err("warmod.err.no_zone", arg.get()));
               return 0;
            }
         } else {
            List<Zone> mine = this.state.zonesOf(player.getUUID());
            if (mine.size() != 1) {
               source.sendFailure(Msg.err(mine.isEmpty() ? "warmod.err.member_none" : "warmod.err.specify_zone"));
               return 0;
            }

            zoneOpt = Optional.of(mine.get(0));
         }

         Zone zone = zoneOpt.get();
         WarState.LeaveResult result = this.state.leave(zone, player.getUUID());
         switch (result) {
            case NOT_MEMBER:
               source.sendFailure(Msg.err("warmod.nation.leave.not_member", zone.displayName));
               break;
            case LAST_LEADER:
               source.sendFailure(Msg.err("warmod.nation.leave.last_leader", zone.displayName));
               break;
            case MERCENARY:
               source.sendFailure(Msg.err("warmod.contract.err.mercenary_leave", zone.displayName));
               break;
            case OK:
               CommandUtil.success(source, Msg.ok("warmod.nation.leave.ok", zone.displayName));
         }

         return result == WarState.LeaveResult.OK ? 1 : 0;
      }
   }



   private int rename(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         String name = StringArgumentType.getString(ctx, "name");
         this.state.rename(zoneOpt.get(), name);
         CommandUtil.success(source, Msg.ok("warmod.nation.renamed", name));
         return 1;
      }
   }

   private int setColor(CommandContext<CommandSourceStack> ctx, boolean border, boolean fill) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         String colorArg = StringArgumentType.getString(ctx, "color");
         OptionalInt color = ColorUtil.parse(colorArg);
         if (color.isEmpty()) {
            source.sendFailure(Msg.err("warmod.err.bad_color", colorArg));
            return 0;
         } else {
            int rgb = color.getAsInt();
            this.state.setColor(zoneOpt.get(), border ? rgb : null, fill ? rgb : null);
            String key = border && fill ? "warmod.nation.color.ok" : (border ? "warmod.nation.color.border.ok" : "warmod.nation.color.fill.ok");
            CommandUtil.success(source, Msg.ok(key, zoneOpt.get().displayName, ColorUtil.toHex(rgb)));
            return 1;
         }
      }
   }

   private int setBanner(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      if (playerOpt.isEmpty()) {
         return 0;
      } else {
         Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
         if (zoneOpt.isEmpty()) {
            return 0;
         } else {
            ItemStack held = playerOpt.get().getMainHandItem();
            if (!(held.getItem() instanceof BannerItem bannerItem)) {
               source.sendFailure(Msg.err("warmod.nation.banner.not_holding"));
               return 0;
            } else {
               ArrayList var11 = new ArrayList();
               BannerPatternLayers patterns = (BannerPatternLayers)held.get(DataComponents.BANNER_PATTERNS);
               if (patterns != null) {
                  for (Layer layer : patterns.layers()) {
                     layer.pattern().unwrapKey().ifPresent(key -> var11.add(new BannerData.Layer(key.location().getPath(), layer.color().getSerializedName())));
                  }
               }

               this.state.setBanner(zoneOpt.get(), new BannerData(bannerItem.getColor().getSerializedName(), var11));
               CommandUtil.success(source, Msg.ok("warmod.nation.banner.ok", zoneOpt.get().displayName));
               return 1;
            }
         }
      }
   }

   private int clearBanner(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         this.state.setBanner(zoneOpt.get(), null);
         CommandUtil.success(source, Msg.ok("warmod.nation.banner.cleared", zoneOpt.get().displayName));
         return 1;
      }
   }

   private static int radiusArg(CommandContext<CommandSourceStack> ctx) {
      return IntegerArgumentType.getInteger(ctx, "radius");
   }

   private static List<Long> chunksAround(ServerPlayer player, int radius) {
      int cx = player.chunkPosition().x;
      int cz = player.chunkPosition().z;
      List<Long> keys = new ArrayList<>();

      for (int dx = -radius; dx <= radius; dx++) {
         for (int dz = -radius; dz <= radius; dz++) {
            keys.add(ChunkKey.pack(cx + dx, cz + dz));
         }
      }

      return keys;
   }

   private static String dimensionOf(ServerPlayer player) {
      return player.level().dimension().location().toString();
   }

   private static Predicate<Zone> sameWorld(ServerPlayer player) {
      String dimension = dimensionOf(player);
      return zone -> DynmapBridge.worldMatches(zone.world, dimension);
   }

   /**
    * Reclama un chunk por coordenadas. Ya no es un subcomando aparte —era ruido— pero sigue
    * existiendo porque es lo que ejecutan los cuadros clicables de {@code /nation chunk map}.
    */
   /**
    * Estando en guerra no se mueve el mapa. Ni reclamar, ni soltar, ni repartir regiones, ni cambiar
    * de capital: las fronteras y las capitales son justo lo que se está jugando, y dejarlas cambiar
    * mientras dura la guerra convertiría cualquier batalla en una carrera por rehacer el tablero.
    * Un administrador sí puede, que para eso arbitra.
    *
    * @return true si hay que parar, dejando ya explicado el motivo
    */
   private boolean warLocked(CommandSourceStack source, Zone zone) {
      if (zone == null || Perms.isAdmin(source)) {
         return false;
      }

      Optional<War> war = this.state.activeWarOf(zone.id);
      if (war.isEmpty()) {
         return false;
      }

      source.sendFailure(Msg.err("warmod.nation.err.at_war", zone.displayName));
      return true;
   }

   private int chunkClaimAtCoords(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      Optional<Zone> zoneOpt = playerOpt.isEmpty() ? Optional.empty() : CommandUtil.governedZone(ctx, this.state, "zone");
      if (!playerOpt.isEmpty() && !zoneOpt.isEmpty()) {
         ServerPlayer player = playerOpt.get();
         Zone zone = zoneOpt.get();
         if (this.warLocked(source, zone)) {
            return 0;
         } else if (!DynmapBridge.worldMatches(zone.world, dimensionOf(player))) {
            source.sendFailure(Msg.err("warmod.nation.chunk.err.world", zone.displayName));
            return 0;
         } else {
            int cx = IntegerArgumentType.getInteger(ctx, "cx");
            int cz = IntegerArgumentType.getInteger(ctx, "cz");
            long key = ChunkKey.pack(cx, cz);
            Optional<com.warmod.domain.Company> camp = this.state.companies().campAt(dimensionOf(player), cx, cz);
            if (camp.isPresent()) {
               source.sendFailure(Msg.err("warmod.nation.chunk.err.camp", cx + ", " + cz, camp.get().displayName));
               return 0;
            }

            this.recordUndo(player);
            WarState.ChunkClaimReport report = this.state.claimChunks(zone, List.of(key), sameWorld(player));
            if (report.applied() == 0) {
               this.discardUndo(player);
               Optional<Zone> owner = this.state.zoneOwningChunk(key, sameWorld(player));
               if (owner.isPresent() && owner.get() != zone) {
                  source.sendFailure(Msg.err("warmod.nation.chunk.err.taken", cx + ", " + cz, owner.get().displayName));
               }
            }

            this.sendChunkMap(source, player, zone);
            return report.applied();
         }
      } else {
         return 0;
      }
   }

   private int chunkClaim(CommandContext<CommandSourceStack> ctx, int radius) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      Optional<Zone> zoneOpt = playerOpt.isEmpty() ? Optional.empty() : CommandUtil.governedZone(ctx, this.state, "zone");
      if (!playerOpt.isEmpty() && !zoneOpt.isEmpty()) {
         ServerPlayer player = playerOpt.get();
         Zone zone = zoneOpt.get();
         if (this.warLocked(source, zone)) {
            return 0;
         } else if (!DynmapBridge.worldMatches(zone.world, dimensionOf(player))) {
            source.sendFailure(Msg.err("warmod.nation.chunk.err.world", zone.displayName));
            return 0;
         } else {
            // Los campamentos de las compañías no se reclaman: se cuentan como ocupados.
            String dimension = dimensionOf(player);
            List<Long> wanted = new ArrayList<>(chunksAround(player, radius));
            int inCamps = wanted.size();
            wanted.removeIf(k -> this.state.companies().campAt(dimension, ChunkKey.x(k), ChunkKey.z(k)).isPresent());
            inCamps -= wanted.size();
            this.recordUndo(player);
            WarState.ChunkClaimReport claimed = this.state.claimChunks(zone, wanted, sameWorld(player));
            WarState.ChunkClaimReport report = new WarState.ChunkClaimReport(claimed.applied(), claimed.taken() + inCamps, claimed.detached());
            if (report.applied() == 0) {
               this.discardUndo(player);
            }

            CommandUtil.success(
               source,
               Msg.ok(
                  "warmod.nation.chunk.claim.ok",
                  String.valueOf(report.applied()),
                  zone.displayName,
                  String.valueOf(report.taken()),
                  String.valueOf(report.detached())
               )
            );
            return report.applied();
         }
      } else {
         return 0;
      }
   }

   private int chunkUnclaim(CommandContext<CommandSourceStack> ctx, int radius) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      if (playerOpt.isEmpty()) {
         return 0;
      } else {
         ServerPlayer player = playerOpt.get();
         // Un líder solo puede soltar territorio de su propia zona; el admin no lleva esa atadura.
         Zone own = null;
         if (!Perms.isAdmin(source)) {
            Optional<Zone> governed = CommandUtil.governedZone(ctx, this.state, "zone");
            if (governed.isEmpty()) {
               return 0;
            }

            own = governed.get();
            if (this.warLocked(source, own)) {
               return 0;
            }
         }

         this.recordUndo(player);
         int removed = this.state.unclaimChunks(chunksAround(player, radius), sameWorld(player), own);
         if (removed == 0) {
            this.discardUndo(player);
         }

         CommandUtil.success(source, Msg.ok("warmod.nation.chunk.unclaim.ok", String.valueOf(removed)));
         return removed;
      }
   }

   private int chunkTransfer(CommandContext<CommandSourceStack> ctx, int radius) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      Optional<Zone> zoneOpt = playerOpt.isEmpty() ? Optional.empty() : CommandUtil.governedZone(ctx, this.state, "zone");
      if (!playerOpt.isEmpty() && !zoneOpt.isEmpty()) {
         ServerPlayer player = playerOpt.get();
         Zone zone = zoneOpt.get();
         if (this.warLocked(source, zone)) {
            return 0;
         } else if (!DynmapBridge.worldMatches(zone.world, dimensionOf(player))) {
            source.sendFailure(Msg.err("warmod.nation.chunk.err.world", zone.displayName));
            return 0;
         } else {
            this.recordUndo(player);
            int moved = this.state.transferChunks(zone, chunksAround(player, radius), sameWorld(player));
            if (moved == 0) {
               this.discardUndo(player);
            }

            CommandUtil.success(source, Msg.ok("warmod.nation.chunk.transfer.ok", String.valueOf(moved), zone.displayName));
            return moved;
         }
      } else {
         return 0;
      }
   }


   private int regionPaint(CommandContext<CommandSourceStack> ctx, boolean erase) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      Optional<Zone> zoneOpt = playerOpt.isEmpty() ? Optional.empty() : CommandUtil.governedZone(ctx, this.state, "zone");
      if (!playerOpt.isEmpty() && !zoneOpt.isEmpty()) {
         if (this.warLocked(source, zoneOpt.get())) {
            return 0;
         }

         String region = StringArgumentType.getString(ctx, "region");
         this.painter.start(playerOpt.get(), zoneOpt.get().id, region, erase);
         CommandUtil.success(source, Msg.ok(erase ? "warmod.nation.region.paint.on_erase" : "warmod.nation.region.paint.on", region, zoneOpt.get().displayName));
         return 1;
      } else {
         return 0;
      }
   }

   private int regionPaintOff(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      if (playerOpt.isEmpty()) {
         return 0;
      } else {
         boolean wasActive = this.painter.stop(playerOpt.get().getUUID());
         CommandUtil.success(source, Msg.ok(wasActive ? "warmod.nation.region.paint.off" : "warmod.nation.region.paint.not_active"));
         return wasActive ? 1 : 0;
      }
   }

   private int setCapital(CommandContext<CommandSourceStack> ctx, boolean clear) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         Zone zone = zoneOpt.get();
         if (this.warLocked(source, zone)) {
            return 0;
         }

         if (clear) {
            this.state.setCapitalRegion(zone, null);
            CommandUtil.success(source, Msg.ok("warmod.nation.capital.cleared", zone.displayName));
            return 1;
         } else {
            String region = StringArgumentType.getString(ctx, "region");
            if (!zone.regions.containsKey(region)) {
               source.sendFailure(Msg.err("warmod.nation.region.err.no_region", region));
               return 0;
            } else {
               this.state.setCapitalRegion(zone, region);
               CommandUtil.success(source, Msg.ok("warmod.nation.capital.ok", region, zone.displayName));
               return 1;
            }
         }
      }
   }

   private int borderShow(CommandContext<CommandSourceStack> ctx, boolean withRegion) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      Optional<Zone> zoneOpt = playerOpt.isEmpty() ? Optional.empty() : CommandUtil.governedZone(ctx, this.state, "zone");
      if (!playerOpt.isEmpty() && !zoneOpt.isEmpty()) {
         Zone zone = zoneOpt.get();
         String region = null;
         if (withRegion) {
            region = StringArgumentType.getString(ctx, "region");
            if (!zone.regions.containsKey(region)) {
               source.sendFailure(Msg.err("warmod.nation.region.err.no_region", region));
               return 0;
            }
         }

         this.borders.show(playerOpt.get(), zone, region);
         CommandUtil.success(
            source, region == null ? Msg.ok("warmod.nation.border.zone", zone.displayName) : Msg.ok("warmod.nation.border.region", region, zone.displayName)
         );
         return 1;
      } else {
         return 0;
      }
   }

   private int borderOff(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      if (playerOpt.isEmpty()) {
         return 0;
      } else if (!this.borders.cancel(playerOpt.get())) {
         source.sendFailure(Msg.err("warmod.nation.border.not_active"));
         return 0;
      } else {
         CommandUtil.success(source, Msg.ok("warmod.nation.border.off"));
         return 1;
      }
   }

   private int regionMap(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      Optional<Zone> zoneOpt = playerOpt.isEmpty() ? Optional.empty() : CommandUtil.governedZone(ctx, this.state, "zone");
      if (!playerOpt.isEmpty() && !zoneOpt.isEmpty()) {
         ServerPlayer player = playerOpt.get();
         Zone zone = zoneOpt.get();
         if (!DynmapBridge.worldMatches(zone.world, dimensionOf(player))) {
            source.sendFailure(Msg.err("warmod.nation.chunk.err.world", zone.displayName));
            return 0;
         } else {
            this.sendRegionMap(source, player, zone, StringArgumentType.getString(ctx, "region"));
            return 1;
         }
      } else {
         return 0;
      }
   }

   private int regionToggleAt(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      Optional<Zone> zoneOpt = playerOpt.isEmpty() ? Optional.empty() : CommandUtil.governedZone(ctx, this.state, "zone");
      if (!playerOpt.isEmpty() && !zoneOpt.isEmpty()) {
         Zone zone = zoneOpt.get();
         if (this.warLocked(source, zone)) {
            return 0;
         }

         String region = StringArgumentType.getString(ctx, "region");
         int cx = IntegerArgumentType.getInteger(ctx, "cx");
         int cz = IntegerArgumentType.getInteger(ctx, "cz");
         long key = ChunkKey.pack(cx, cz);
         Set<Long> chunks = zone.regions.get(region);
         if (chunks != null && chunks.contains(key)) {
            this.state.removeRegionChunk(zone, region, key);
         } else if (this.state.addRegionChunk(zone, region, key) == WarState.RegionResult.NOT_ZONE_CHUNK) {
            source.sendFailure(Msg.err("warmod.nation.region.err.not_zone_chunk", zone.displayName));
         }

         this.sendRegionMap(source, playerOpt.get(), zone, region);
         return 1;
      } else {
         return 0;
      }
   }

   /** Da de alta una región vacía; el pincel y el mapa se encargan luego de llenarla. */
   private int regionCreate(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         Zone zone = zoneOpt.get();
         if (this.warLocked(source, zone)) {
            return 0;
         }

         String region = StringArgumentType.getString(ctx, "region");
         if (!this.state.createRegion(zone, region)) {
            source.sendFailure(Msg.err("warmod.nation.region.create.err", region));
            return 0;
         }

         CommandUtil.success(source, Msg.ok("warmod.nation.region.create.ok", region.trim(), zone.displayName));
         if (region.trim().equals(zone.capitalRegion)) {
            CommandUtil.success(source, Msg.info("warmod.nation.region.create.capital", region.trim()));
         }

         return 1;
      }
   }

   private int regionList(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         Zone zone = zoneOpt.get();
         CommandUtil.success(source, Msg.info("warmod.nation.region.list.header", zone.displayName, String.valueOf(zone.regions.size())));
         zone.regions.forEach((name, chunks) -> CommandUtil.success(source, Component.literal("- " + name + " (" + chunks.size() + ")")));
         return zone.regions.size();
      }
   }

   private int regionTransfer(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> fromOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      Optional<Zone> toOpt = this.resolveNamed(source, "newowner", ctx);
      if (!fromOpt.isEmpty() && !toOpt.isEmpty()) {
         Zone from = fromOpt.get();
         Zone to = toOpt.get();
         String region = StringArgumentType.getString(ctx, "region");
         if (!from.regions.containsKey(region)) {
            source.sendFailure(Msg.err("warmod.nation.region.err.no_region", region));
            return 0;
         } else if (from == to) {
            source.sendFailure(Msg.err("warmod.nation.region.transfer.err.same", to.displayName));
            return 0;
         } else if (!from.world.equals(to.world)) {
            source.sendFailure(Msg.err("warmod.nation.chunk.err.world", to.displayName));
            return 0;
         } else {
            int moved = this.state.transferRegion(from, region, to);
            CommandUtil.success(source, Msg.ok("warmod.nation.region.transfer.ok", region, from.displayName, to.displayName, String.valueOf(moved)));
            return moved;
         }
      } else {
         return 0;
      }
   }

   private int regionOwner(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      String region = StringArgumentType.getString(ctx, "region");
      List<Zone> owners = this.state.regionOwners(region);
      if (owners.isEmpty()) {
         source.sendFailure(Msg.err("warmod.nation.region.err.no_region", region));
         return 0;
      } else {
         for (Zone owner : owners) {
            CommandUtil.success(source, Msg.info("warmod.nation.region.owner", region, owner.displayName, String.valueOf(owner.regions.get(region).size())));
         }

         return owners.size();
      }
   }

   private int regionDelete(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         String region = StringArgumentType.getString(ctx, "region");
         if (this.warLocked(source, zoneOpt.get())) {
            return 0;
         }

         if (!this.state.deleteRegion(zoneOpt.get(), region)) {
            source.sendFailure(Msg.err("warmod.nation.region.err.no_region", region));
            return 0;
         } else {
            CommandUtil.success(source, Msg.ok("warmod.nation.region.deleted", region, zoneOpt.get().displayName));
            return 1;
         }
      }
   }

   private int regionRename(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         Zone zone = zoneOpt.get();
         if (this.warLocked(source, zone)) {
            return 0;
         }

         String region = StringArgumentType.getString(ctx, "region");
         String newName = StringArgumentType.getString(ctx, "newname").trim();

         switch (this.state.renameRegion(zone, region, newName)) {
            case NOT_FOUND:
               source.sendFailure(Msg.err("warmod.nation.region.err.no_region", region));
               return 0;
            case NAME_TAKEN:
               source.sendFailure(Msg.err("warmod.nation.region.rename.err.taken", newName, zone.displayName));
               return 0;
            case INVALID_NAME:
               source.sendFailure(Msg.err("warmod.nation.region.rename.err.invalid"));
               return 0;
            case IN_BATTLE:
               source.sendFailure(Msg.err("warmod.nation.region.rename.err.in_battle", region));
               return 0;
            default:
               CommandUtil.success(source, Msg.ok("warmod.nation.region.renamed", region, newName, zone.displayName));
               return 1;
         }
      }
   }

   private void sendRegionMap(CommandSourceStack source, ServerPlayer player, Zone zone, String region) {
      com.warmod.war.RegionMap.send(this.state, player, zone, region);
   }

   private void recordUndo(ServerPlayer player) {
      Predicate<Zone> sameWorld = sameWorld(player);
      Map<String, Set<Long>> snapshot = new HashMap<>();

      for (Zone z : this.state.zones()) {
         if (sameWorld.test(z)) {
            snapshot.put(z.id, new HashSet<>(z.chunks));
         }
      }

      ArrayDeque<Map<String, Set<Long>>> history = this.undoHistory.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>());
      history.push(snapshot);

      while (history.size() > 10) {
         history.removeLast();
      }
   }

   private void discardUndo(ServerPlayer player) {
      ArrayDeque<Map<String, Set<Long>>> history = this.undoHistory.get(player.getUUID());
      if (history != null && !history.isEmpty()) {
         history.pop();
      }
   }

   private int chunkUndo(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      if (playerOpt.isEmpty()) {
         return 0;
      } else {
         ServerPlayer player = playerOpt.get();
         ArrayDeque<Map<String, Set<Long>>> history = this.undoHistory.get(player.getUUID());
         if (history != null && !history.isEmpty()) {
            Map<String, Set<Long>> snapshot = history.pop();
            int restored = 0;

            for (Entry<String, Set<Long>> entry : snapshot.entrySet()) {
               Optional<Zone> zone = this.state.zone(entry.getKey());
               if (zone.isPresent() && !zone.get().chunks.equals(entry.getValue())) {
                  this.state.setChunks(zone.get(), entry.getValue());
                  restored++;
               }
            }

            CommandUtil.success(source, Msg.ok("warmod.nation.chunk.undo.ok", String.valueOf(restored)));
            return restored;
         } else {
            source.sendFailure(Msg.err("warmod.nation.chunk.undo.none"));
            return 0;
         }
      }
   }

   private int chunkMap(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      Optional<Zone> zoneOpt = playerOpt.isEmpty() ? Optional.empty() : CommandUtil.governedZone(ctx, this.state, "zone");
      if (!playerOpt.isEmpty() && !zoneOpt.isEmpty()) {
         ServerPlayer player = playerOpt.get();
         Zone zone = zoneOpt.get();
         if (!DynmapBridge.worldMatches(zone.world, dimensionOf(player))) {
            source.sendFailure(Msg.err("warmod.nation.chunk.err.world", zone.displayName));
            return 0;
         } else {
            this.sendChunkMap(source, player, zone);
            return 1;
         }
      } else {
         return 0;
      }
   }


   private void sendChunkMap(CommandSourceStack source, ServerPlayer player, Zone zone) {
      int pcx = player.chunkPosition().x;
      int pcz = player.chunkPosition().z;
      Predicate<Zone> sameWorld = sameWorld(player);
      CommandUtil.success(source, Msg.info("warmod.nation.chunk.map.header", zone.displayName));

      for (int dz = -4; dz <= 4; dz++) {
         MutableComponent row = Component.empty();

         for (int dx = -4; dx <= 4; dx++) {
            int cx = pcx + dx;
            int cz = pcz + dz;
            long key = ChunkKey.pack(cx, cz);
            Optional<Zone> owner = this.state.zoneOwningChunk(key, sameWorld);
            boolean here = dx == 0 && dz == 0;
            String coords = cx + ", " + cz;
            MutableComponent square;
            if (owner.isPresent()) {
               Zone o = owner.get();
               square = Component.literal(here ? "▣" : "■")
                  .withStyle(
                     style -> style.withColor(o == zone ? ChatFormatting.GREEN : ChatFormatting.RED)
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Msg.t("warmod.nation.chunk.info.owner", coords, o.displayName)))
                  );
            } else {
               square = Component.literal(here ? "▣" : "□")
                  .withStyle(
                     style -> style.withColor(ChatFormatting.GRAY)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/nation chunk claim " + zone.id + " " + cx + " " + cz))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Msg.t("warmod.nation.chunk.map.claim_hover", coords)))
                  );
            }

            row.append(square);
         }

         CommandUtil.success(source, row);
      }

      MutableComponent legend = Component.empty()
         .append(Component.literal("■ ").withStyle(ChatFormatting.GREEN))
         .append(Component.literal(zone.displayName + "   ").withStyle(ChatFormatting.GRAY))
         .append(Component.literal("■ ").withStyle(ChatFormatting.RED))
         .append(Msg.t("warmod.nation.chunk.map.other").withStyle(ChatFormatting.GRAY))
         .append(Component.literal("   □ ").withStyle(ChatFormatting.GRAY))
         .append(Msg.t("warmod.nation.chunk.map.free").withStyle(ChatFormatting.GRAY))
         .append(Component.literal("   ▣ ").withStyle(ChatFormatting.GOLD))
         .append(Msg.t("warmod.nation.chunk.map.you").withStyle(ChatFormatting.GRAY));
      CommandUtil.success(source, legend);
   }

   private int addGuarantee(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> guarantorOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      Optional<Zone> targetOpt = this.resolveNamed(source, "target", ctx);
      if (!guarantorOpt.isEmpty() && !targetOpt.isEmpty()) {
         Zone guarantor = guarantorOpt.get();
         Zone target = targetOpt.get();
         WarState.GuaranteeResult result = this.state.guarantee(guarantor, target, System.currentTimeMillis());
         if (result != WarState.GuaranteeResult.OK) {
            source.sendFailure(Msg.err(guaranteeErrKey(result), target.displayName));
            return 0;
         } else {
            CommandUtil.success(source, Msg.ok("warmod.nation.guarantee.ok", guarantor.displayName, target.displayName));
            CommandUtil.notifyPlayers(source.getServer(), target.leaders, Msg.info("warmod.nation.guarantee.notice", guarantor.displayName, target.displayName));
            return 1;
         }
      } else {
         return 0;
      }
   }

   private int removeGuarantee(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> guarantorOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      Optional<Zone> targetOpt = this.resolveNamed(source, "target", ctx);
      if (!guarantorOpt.isEmpty() && !targetOpt.isEmpty()) {
         Zone guarantor = guarantorOpt.get();
         Zone target = targetOpt.get();
         WarState.GuaranteeResult result = this.state.removeGuarantee(guarantor, target);
         if (result != WarState.GuaranteeResult.OK) {
            source.sendFailure(Msg.err(guaranteeErrKey(result), target.displayName));
            return 0;
         } else {
            CommandUtil.success(source, Msg.ok("warmod.nation.guarantee.removed", guarantor.displayName, target.displayName));
            CommandUtil.notifyPlayers(
               source.getServer(), target.leaders, Msg.info("warmod.nation.guarantee.removed_notice", guarantor.displayName, target.displayName)
            );
            return 1;
         }
      } else {
         return 0;
      }
   }

   private int listGuarantees(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.targetZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         Zone zone = zoneOpt.get();
         String guarantorNames = this.allGuarantorNames(zone);
         List<Zone> guaranteed = this.state.guaranteedBy(zone.id);
         if (guarantorNames.isEmpty() && guaranteed.isEmpty()) {
            CommandUtil.success(source, Msg.info("warmod.nation.guarantee.list.none", zone.displayName));
            return 0;
         } else {
            if (!guarantorNames.isEmpty()) {
               CommandUtil.success(source, Msg.info("warmod.nation.guarantee.list.by", zone.displayName, guarantorNames));
            }

            if (!guaranteed.isEmpty()) {
               CommandUtil.success(source, Msg.info("warmod.nation.guarantee.list.of", zone.displayName, names(guaranteed)));
            }

            return 1;
         }
      }
   }

   private static String names(List<Zone> zones) {
      return zones.stream().map(z -> z.displayName).collect(Collectors.joining(", "));
   }

   private String allGuarantorNames(Zone zone) {
      return Stream.concat(
            this.state.guarantorsOf(zone.id).stream().map(z -> z.displayName), this.state.factionGuarantorsOf(zone.id).stream().map(f -> f.displayName)
         )
         .collect(Collectors.joining(", "));
   }

   static String guaranteeErrKey(WarState.GuaranteeResult result) {
      return switch (result) {
         case SELF -> "warmod.nation.guarantee.err.self";
         case GUARANTOR_IS_COLONY -> "warmod.nation.guarantee.err.guarantor_colony";
         case TARGET_IS_COLONY -> "warmod.nation.guarantee.err.target_colony";
         case ALREADY_GUARANTEED -> "warmod.nation.guarantee.err.already";
         case NOT_GUARANTEED -> "warmod.nation.guarantee.err.not_guaranteed";
         case TARGET_IN_SAME_FACTION -> "warmod.faction.guarantee.err.same_faction";
         case OK -> "warmod.ok";
      };
   }

   private int offerColony(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> capitalOpt = CommandUtil.governedZone(ctx, this.state, "capital");
      Optional<Zone> targetOpt = this.resolveNamed(source, "target", ctx);
      if (!capitalOpt.isEmpty() && !targetOpt.isEmpty()) {
         Zone capital = capitalOpt.get();
         Zone target = targetOpt.get();
         WarState.ColonyResult result = this.state.offerColony(capital, target, System.currentTimeMillis());
         if (result != WarState.ColonyResult.OK) {
            source.sendFailure(Msg.err(colonyErrKey(result), target.displayName));
            return 0;
         } else {
            CommandUtil.success(source, Msg.ok("warmod.nation.colony.offer.sent", target.displayName));
            CommandUtil.notifyPlayers(
               source.getServer(),
               target.leaders,
               Msg.t("warmod.nation.colony.offer.received", capital.displayName, target.displayName)
                  .append(CommandUtil.acceptDeclineButtons("/nation colony accept " + capital.id, "/nation colony decline " + capital.id))
            );
            return 1;
         }
      } else {
         return 0;
      }
   }

   private int acceptColony(CommandContext<CommandSourceStack> ctx) {
      return this.answerColony(ctx, true);
   }

   private int declineColony(CommandContext<CommandSourceStack> ctx) {
      return this.answerColony(ctx, false);
   }

   private int answerColony(CommandContext<CommandSourceStack> ctx, boolean accept) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      Optional<Zone> capitalOpt = this.resolveNamed(source, "capital", ctx);
      if (!playerOpt.isEmpty() && !capitalOpt.isEmpty()) {
         Zone capital = capitalOpt.get();
         UUID player = playerOpt.get().getUUID();
         Optional<Zone> targetOpt = this.state
            .colonyOffers()
            .stream()
            .filter(o -> o.capitalZoneId().equals(capital.id))
            .flatMap(o -> this.state.zone(o.targetZoneId()).stream())
            .filter(z -> z.leaders.contains(player))
            .findFirst();
         if (targetOpt.isEmpty()) {
            source.sendFailure(Msg.err("warmod.nation.colony.err.no_offer", capital.displayName));
            return 0;
         } else {
            Zone target = targetOpt.get();
            WarState.ColonyResult result = accept ? this.state.acceptColonyOffer(target, capital) : this.state.declineColonyOffer(target, capital);
            if (result != WarState.ColonyResult.OK) {
               source.sendFailure(Msg.err(colonyErrKey(result), target.displayName));
               return 0;
            } else {
               if (accept) {
                  CommandUtil.success(source, Msg.ok("warmod.nation.colony.accept.ok", target.displayName, capital.displayName));
                  CommandUtil.notifyPlayers(
                     source.getServer(), capital.leaders, Msg.info("warmod.nation.colony.accept.ok", target.displayName, capital.displayName)
                  );
               } else {
                  CommandUtil.success(source, Msg.ok("warmod.nation.colony.decline.ok", capital.displayName));
                  CommandUtil.notifyPlayers(source.getServer(), capital.leaders, Msg.info("warmod.nation.colony.decline.notice", target.displayName));
               }

               return 1;
            }
         }
      } else {
         return 0;
      }
   }

   private int detachColony(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> colonyOpt = this.resolveNamed(source, "colony", ctx);
      if (colonyOpt.isEmpty()) {
         return 0;
      } else {
         Zone colony = colonyOpt.get();
         if (!colony.isColony()) {
            source.sendFailure(Msg.err("warmod.nation.colony.err.not_colony", colony.displayName));
            return 0;
         } else {
            Optional<Zone> capitalOpt = this.state.zone(colony.parentZoneId);
            if (capitalOpt.isEmpty()) {
               source.sendFailure(Msg.err("warmod.err.no_zone", colony.parentZoneId));
               return 0;
            } else {
               Zone capital = capitalOpt.get();
               ServerPlayer player = source.getPlayer();
               if (Perms.isAdmin(source) || player != null && capital.leaders.contains(player.getUUID())) {
                  this.state.detachColony(capital, colony);
                  CommandUtil.success(source, Msg.ok("warmod.nation.colony.detach.ok", colony.displayName, capital.displayName));
                  CommandUtil.notifyPlayers(
                     source.getServer(), colony.leaders, Msg.info("warmod.nation.colony.detach.ok", colony.displayName, capital.displayName)
                  );
                  return 1;
               } else {
                  source.sendFailure(Msg.err("warmod.err.not_leader", capital.displayName));
                  return 0;
               }
            }
         }
      }
   }

   private int listColonies(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.targetZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         Zone zone = zoneOpt.get();
         List<Zone> colonies = this.state.coloniesOf(zone.id);
         if (colonies.isEmpty()) {
            CommandUtil.success(source, Msg.info("warmod.nation.colony.list.none", zone.displayName));
            return 0;
         } else {
            CommandUtil.success(source, Msg.info("warmod.nation.colony.list.header", zone.displayName));

            for (Zone colony : colonies) {
               CommandUtil.success(source, Component.literal("- " + colony.displayName + " (" + colony.id + ")"));
            }

            return colonies.size();
         }
      }
   }

   private Optional<Zone> resolveNamed(CommandSourceStack source, String argName, CommandContext<CommandSourceStack> ctx) {
      String arg = StringArgumentType.getString(ctx, argName);
      Optional<Zone> zone = this.state.resolveZone(arg);
      if (zone.isEmpty()) {
         source.sendFailure(Msg.err("warmod.err.no_zone", arg));
      }

      return zone;
   }

   private String names(MinecraftServer server, Collection<UUID> ids) {
      return ids.stream().map(id -> CommandUtil.nameOf(server, id)).collect(Collectors.joining(", "));
   }

   static String colonyErrKey(WarState.ColonyResult result) {
      return switch (result) {
         case SELF -> "warmod.nation.colony.err.self";
         case CAPITAL_IS_COLONY -> "warmod.nation.colony.err.capital_is_colony";
         case TARGET_IS_COLONY -> "warmod.nation.colony.err.target_is_colony";
         case TARGET_HAS_COLONIES -> "warmod.nation.colony.err.target_has_colonies";
         case TARGET_IN_FACTION -> "warmod.nation.colony.err.target_in_faction";
         case ALREADY_OFFERED -> "warmod.nation.colony.err.already_offered";
         case NO_OFFER -> "warmod.nation.colony.err.no_offer";
         case OK -> "warmod.ok";
      };
   }
}
