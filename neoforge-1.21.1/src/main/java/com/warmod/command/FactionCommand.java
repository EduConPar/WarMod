package com.warmod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.warmod.domain.BannerData;
import com.warmod.domain.Faction;
import com.warmod.domain.Zone;
import com.warmod.dynmap.ColorUtil;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatternLayers.Layer;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;

public final class FactionCommand {
   private final WarState state;

   public FactionCommand(WarState state) {
      this.state = state;
   }

   public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal(
                                                   "faction"
                                                )
                                                .then(
                                                   Commands.literal("create")
                                                      .then(
                                                         ((RequiredArgumentBuilder)Commands.argument("name", StringArgumentType.string())
                                                               .executes(this::create))
                                                            .then(
                                                               Commands.argument("zone", StringArgumentType.string())
                                                                  .suggests(WarSuggestions.capitals(this.state))
                                                                  .executes(this::create)
                                                            )
                                                      )
                                                ))
                                             .then(
                                                Commands.literal("invite")
                                                   .then(
                                                      Commands.argument("zone", StringArgumentType.string())
                                                         .suggests(WarSuggestions.capitals(this.state))
                                                         .executes(this::invite)
                                                   )
                                             ))
                                          .then(
                                             Commands.literal("accept")
                                                .then(
                                                   Commands.argument("faction", StringArgumentType.string())
                                                      .suggests(WarSuggestions.factions(this.state))
                                                      .executes(ctx -> this.answerInvite(ctx, true))
                                                )
                                          ))
                                       .then(
                                          Commands.literal("decline")
                                             .then(
                                                Commands.argument("faction", StringArgumentType.string())
                                                   .suggests(WarSuggestions.factions(this.state))
                                                   .executes(ctx -> this.answerInvite(ctx, false))
                                             )
                                       ))
                                    .then(
                                       ((LiteralArgumentBuilder)Commands.literal("leave").executes(this::leave))
                                          .then(
                                             Commands.argument("zone", StringArgumentType.string())
                                                .suggests(WarSuggestions.capitals(this.state))
                                                .executes(this::leave)
                                          )
                                    ))
                                 .then(
                                    Commands.literal("kick")
                                       .then(
                                          Commands.argument("zone", StringArgumentType.string())
                                             .suggests(WarSuggestions.capitals(this.state))
                                             .executes(this::kick)
                                       )
                                 ))
                              .then(
                                 Commands.literal("transfer")
                                    .then(
                                       Commands.argument("zone", StringArgumentType.string())
                                          .suggests(WarSuggestions.capitals(this.state))
                                          .executes(this::transfer)
                                    )
                              ))
                           .then(
                              ((LiteralArgumentBuilder)Commands.literal("guarantee")
                                    .then(
                                       Commands.literal("add")
                                          .then(
                                             Commands.argument("target", StringArgumentType.string())
                                                .suggests(WarSuggestions.capitals(this.state))
                                                .executes(this::addGuarantee)
                                          )
                                    ))
                                 .then(
                                    Commands.literal("remove")
                                       .then(
                                          Commands.argument("target", StringArgumentType.string())
                                             .suggests(WarSuggestions.capitals(this.state))
                                             .executes(this::removeGuarantee)
                                       )
                                 )
                           ))
                        .then(
                           ((LiteralArgumentBuilder)Commands.literal("info").executes(this::info))
                              .then(
                                 Commands.argument("faction", StringArgumentType.string())
                                    .suggests(WarSuggestions.factions(this.state))
                                    .executes(this::info)
                              )
                        ))
                     .then(
                        ((LiteralArgumentBuilder)Commands.literal("banner").executes(this::setBanner))
                           .then(Commands.literal("clear").executes(this::clearBanner))
                     ))
                  .then(
                     Commands.literal("setcolor")
                        .then(Commands.argument("color", StringArgumentType.string()).suggests(WarSuggestions.colors()).executes(this::setColor))
                  ))
               .then(Commands.literal("list").executes(this::list)))
            .then(
               ((LiteralArgumentBuilder)Commands.literal("disband").executes(ctx -> this.disband(ctx, false)))
                  .then(Commands.literal("confirm").executes(ctx -> this.disband(ctx, true)))
            )
      );
   }

   private int create(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         String name = StringArgumentType.getString(ctx, "name");
         WarState.FactionCreation creation = this.state.createFaction(name, zoneOpt.get());
         switch (creation.result()) {
            case ZONE_IS_ABANDONED:
               source.sendFailure(Msg.err("warmod.err.abandoned", zoneOpt.get().displayName));
               break;
            case ZONE_IS_COLONY:
               source.sendFailure(Msg.err("warmod.faction.create.colony"));
               break;
            case ZONE_IN_FACTION:
               source.sendFailure(Msg.err("warmod.faction.create.in_faction", zoneOpt.get().displayName));
               break;
            case NAME_TAKEN:
               source.sendFailure(Msg.err("warmod.faction.create.name_taken", name));
               break;
            case OK:
               CommandUtil.success(source, Msg.ok("warmod.faction.created", creation.faction().displayName));
         }

         return creation.result() == WarState.FactionCreateResult.OK ? 1 : 0;
      }
   }

   private int invite(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Faction> factionOpt = this.managedFaction(source);
      if (factionOpt.isEmpty()) {
         return 0;
      } else {
         Optional<Zone> targetOpt = this.resolveZone(source, StringArgumentType.getString(ctx, "zone"));
         if (targetOpt.isEmpty()) {
            return 0;
         } else {
            Faction faction = factionOpt.get();
            Zone target = targetOpt.get();
            WarState.FactionInviteResult result = this.state.inviteToFaction(faction, target, System.currentTimeMillis());
            switch (result) {
               case TARGET_IS_ABANDONED:
                  source.sendFailure(Msg.err("warmod.err.abandoned", target.displayName));
                  break;
               case TARGET_IS_COLONY:
                  source.sendFailure(Msg.err("warmod.faction.invite.target_colony", target.displayName));
                  break;
               case TARGET_IN_FACTION:
                  source.sendFailure(Msg.err("warmod.faction.invite.target_in_faction", target.displayName));
                  break;
               case ALREADY_INVITED:
                  source.sendFailure(Msg.err("warmod.faction.invite.already_invited", target.displayName));
                  break;
               case OK:
                  CommandUtil.success(source, Msg.ok("warmod.faction.invite.sent", target.displayName, faction.displayName));
                  CommandUtil.notifyPlayers(
                     source.getServer(),
                     target.leaders,
                     Msg.t("warmod.faction.invite.received", faction.displayName, target.displayName)
                        .append(CommandUtil.acceptDeclineButtons("/faction accept " + faction.id, "/faction decline " + faction.id))
                  );
            }

            return result == WarState.FactionInviteResult.OK ? 1 : 0;
         }
      }
   }

   private int answerInvite(CommandContext<CommandSourceStack> ctx, boolean join) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      if (playerOpt.isEmpty()) {
         return 0;
      } else {
         UUID player = playerOpt.get().getUUID();
         Optional<Faction> factionOpt = this.resolveFaction(source, StringArgumentType.getString(ctx, "faction"));
         if (factionOpt.isEmpty()) {
            return 0;
         } else {
            Faction faction = factionOpt.get();
            Optional<Zone> zoneOpt = this.state
               .factionInvites()
               .stream()
               .filter(i -> i.factionId().equals(faction.id))
               .flatMap(i -> this.state.zone(i.zoneId()).stream())
               .filter(z -> z.leaders.contains(player))
               .findFirst();
            if (zoneOpt.isEmpty()) {
               source.sendFailure(Msg.err("warmod.faction.join.no_invite", faction.displayName));
               return 0;
            } else {
               Zone zone = zoneOpt.get();
               WarState.FactionJoinResult result = join ? this.state.joinFaction(zone, faction) : this.state.declineFactionInvite(zone, faction);
               switch (result) {
                  case NO_INVITE:
                     source.sendFailure(Msg.err("warmod.faction.join.no_invite", faction.displayName));
                     break;
                  case ZONE_IS_ABANDONED:
                     source.sendFailure(Msg.err("warmod.err.abandoned", zone.displayName));
                     break;
                  case ZONE_IS_COLONY:
                     source.sendFailure(Msg.err("warmod.faction.create.colony"));
                     break;
                  case ZONE_IN_FACTION:
                     source.sendFailure(Msg.err("warmod.faction.create.in_faction", zone.displayName));
                     break;
                  case OK:
                     if (join) {
                        CommandUtil.success(source, Msg.ok("warmod.faction.join.ok", zone.displayName, faction.displayName));
                        this.notifyFactionLeaders(source, faction, Msg.info("warmod.faction.join.ok", zone.displayName, faction.displayName));
                     } else {
                        CommandUtil.success(source, Msg.ok("warmod.faction.decline.ok", faction.displayName));
                     }
               }

               return result == WarState.FactionJoinResult.OK ? 1 : 0;
            }
         }
      }
   }

   private int leave(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      if (zoneOpt.isEmpty()) {
         return 0;
      } else {
         Zone zone = zoneOpt.get();
         Optional<Faction> faction = zone.factionId == null ? Optional.empty() : this.state.faction(zone.factionId);
         WarState.FactionLeaveResult result = this.state.leaveFaction(zone);
         switch (result) {
            case NOT_IN_FACTION:
               source.sendFailure(Msg.err("warmod.faction.leave.not_in_faction", zone.displayName));
               break;
            case IS_FOUNDER:
               source.sendFailure(Msg.err("warmod.faction.leave.founder"));
               break;
            case OK:
               String factionName = faction.<String>map(f -> f.displayName).orElse("?");
               CommandUtil.success(source, Msg.ok("warmod.faction.leave.ok", zone.displayName, factionName));
               faction.ifPresent(f -> this.notifyFactionLeaders(source, f, Msg.info("warmod.faction.leave.ok", zone.displayName, factionName)));
         }

         return result == WarState.FactionLeaveResult.OK ? 1 : 0;
      }
   }

   private int kick(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Faction> factionOpt = this.managedFaction(source);
      if (factionOpt.isEmpty()) {
         return 0;
      } else {
         Optional<Zone> targetOpt = this.resolveZone(source, StringArgumentType.getString(ctx, "zone"));
         if (targetOpt.isEmpty()) {
            return 0;
         } else {
            Faction faction = factionOpt.get();
            Zone target = targetOpt.get();
            WarState.FactionKickResult result = this.state.kickFromFaction(faction, target);
            switch (result) {
               case IS_FOUNDER:
                  source.sendFailure(Msg.err("warmod.faction.kick.founder"));
                  break;
               case NOT_MEMBER:
                  source.sendFailure(Msg.err("warmod.faction.kick.not_member", target.displayName, faction.displayName));
                  break;
               case OK:
                  CommandUtil.success(source, Msg.ok("warmod.faction.kick.ok", target.displayName, faction.displayName));
                  CommandUtil.notifyPlayers(source.getServer(), target.leaders, Msg.info("warmod.faction.kick.notice", target.displayName, faction.displayName));
            }

            return result == WarState.FactionKickResult.OK ? 1 : 0;
         }
      }
   }

   private int transfer(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Faction> factionOpt = this.managedFaction(source);
      if (factionOpt.isEmpty()) {
         return 0;
      } else {
         Optional<Zone> targetOpt = this.resolveZone(source, StringArgumentType.getString(ctx, "zone"));
         if (targetOpt.isEmpty()) {
            return 0;
         } else {
            Faction faction = factionOpt.get();
            Zone target = targetOpt.get();
            WarState.FactionTransferResult result = this.state.transferFaction(faction, target);
            switch (result) {
               case ALREADY_FOUNDER:
                  source.sendFailure(Msg.err("warmod.faction.transfer.already", target.displayName));
                  break;
               case NOT_MEMBER:
                  source.sendFailure(Msg.err("warmod.faction.kick.not_member", target.displayName, faction.displayName));
                  break;
               case OK:
                  CommandUtil.success(source, Msg.ok("warmod.faction.transfer.ok", faction.displayName, target.displayName));
                  CommandUtil.notifyPlayers(
                     source.getServer(), target.leaders, Msg.info("warmod.faction.transfer.notice", faction.displayName, target.displayName)
                  );
            }

            return result == WarState.FactionTransferResult.OK ? 1 : 0;
         }
      }
   }

   private int disband(CommandContext<CommandSourceStack> ctx, boolean confirmed) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Faction> factionOpt = this.managedFaction(source);
      if (factionOpt.isEmpty()) {
         return 0;
      } else {
         Faction faction = factionOpt.get();
         if (!confirmed) {
            source.sendFailure(Msg.err("warmod.faction.disband.confirm", faction.displayName));
            return 0;
         } else {
            List<UUID> allLeaders = faction.memberZoneIds.stream().flatMap(id -> this.state.zone(id).stream()).flatMap(z -> z.leaders.stream()).toList();
            this.state.disbandFaction(faction);
            CommandUtil.success(source, Msg.ok("warmod.faction.disband.ok", faction.displayName));
            CommandUtil.notifyPlayers(source.getServer(), allLeaders, Msg.info("warmod.faction.disband.ok", faction.displayName));
            return 1;
         }
      }
   }

   private int addGuarantee(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Faction> factionOpt = this.managedFaction(source);
      Optional<Zone> targetOpt = factionOpt.isEmpty() ? Optional.empty() : this.resolveZone(source, StringArgumentType.getString(ctx, "target"));
      if (!factionOpt.isEmpty() && !targetOpt.isEmpty()) {
         Faction faction = factionOpt.get();
         Zone target = targetOpt.get();
         WarState.GuaranteeResult result = this.state.factionGuarantee(faction, target, System.currentTimeMillis());
         if (result != WarState.GuaranteeResult.OK) {
            source.sendFailure(Msg.err(NationCommand.guaranteeErrKey(result), target.displayName));
            return 0;
         } else {
            CommandUtil.success(source, Msg.ok("warmod.nation.guarantee.ok", faction.displayName, target.displayName));
            CommandUtil.notifyPlayers(source.getServer(), target.leaders, Msg.info("warmod.nation.guarantee.notice", faction.displayName, target.displayName));
            return 1;
         }
      } else {
         return 0;
      }
   }

   private int removeGuarantee(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Faction> factionOpt = this.managedFaction(source);
      Optional<Zone> targetOpt = factionOpt.isEmpty() ? Optional.empty() : this.resolveZone(source, StringArgumentType.getString(ctx, "target"));
      if (!factionOpt.isEmpty() && !targetOpt.isEmpty()) {
         Faction faction = factionOpt.get();
         Zone target = targetOpt.get();
         WarState.GuaranteeResult result = this.state.removeFactionGuarantee(faction, target);
         if (result != WarState.GuaranteeResult.OK) {
            source.sendFailure(Msg.err(NationCommand.guaranteeErrKey(result), target.displayName));
            return 0;
         } else {
            CommandUtil.success(source, Msg.ok("warmod.nation.guarantee.removed", faction.displayName, target.displayName));
            CommandUtil.notifyPlayers(
               source.getServer(), target.leaders, Msg.info("warmod.nation.guarantee.removed_notice", faction.displayName, target.displayName)
            );
            return 1;
         }
      } else {
         return 0;
      }
   }

   private int info(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<String> arg = CommandUtil.optionalString(ctx, "faction");
      Optional<Faction> factionOpt = arg.isPresent() ? this.resolveFaction(source, arg.get()) : this.managedFaction(source);
      if (factionOpt.isEmpty()) {
         return 0;
      } else {
         Faction faction = factionOpt.get();
         CommandUtil.success(source, Msg.info("warmod.faction.info.header", faction.displayName, String.valueOf(this.factionMemberCount(faction))));
         CommandUtil.success(
            source, Msg.info("warmod.faction.info.founder", this.state.zone(faction.founderZoneId).map(z -> z.displayName).orElse(faction.founderZoneId))
         );
         List<Zone> guaranteed = this.state.guaranteedByFaction(faction.id);
         if (!guaranteed.isEmpty()) {
            CommandUtil.success(
               source, Msg.info("warmod.nation.info.guarantees", guaranteed.stream().map(z -> z.displayName).collect(Collectors.joining(", ")))
            );
         }

         for (String zoneId : faction.memberZoneIds) {
            Optional<Zone> member = this.state.zone(zoneId);
            if (!member.isEmpty()) {
               CommandUtil.success(source, Component.literal("- " + member.get().displayName + " (" + this.inhabitants(member.get()) + ")"));

               for (Zone colony : this.state.coloniesOf(zoneId)) {
                  CommandUtil.success(
                     source,
                     Component.literal(
                        "    - "
                           + colony.displayName
                           + " ("
                           + this.inhabitants(colony)
                           + ")"
                           + Msg.raw("warmod.nation.list.colony_suffix", member.get().displayName)
                     )
                  );
               }
            }
         }

         return 1;
      }
   }

   private int list(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Collection<Faction> factions = this.state.factions();
      CommandUtil.success(source, Msg.info("warmod.faction.list.header", String.valueOf(factions.size())));

      for (Faction faction : factions) {
         String zoneNames = faction.memberZoneIds
            .stream()
            .flatMap(id -> this.state.zone(id).stream())
            .flatMap(capital -> Stream.concat(Stream.of((Zone)capital), this.state.coloniesOf(capital.id).stream()))
            .map(z -> z.displayName)
            .collect(Collectors.joining(", "));
         CommandUtil.success(source, Msg.t("warmod.faction.list.entry", faction.displayName, String.valueOf(this.factionMemberCount(faction)), zoneNames));
      }

      return factions.size();
   }

   private int inhabitants(Zone zone) {
      return zone.leaders.size() + zone.members.size();
   }

   private int factionMemberCount(Faction faction) {
      Set<UUID> players = new HashSet<>();
      faction.memberZoneIds.stream().flatMap(id -> this.state.zone(id).stream()).forEach(capital -> {
         players.addAll(capital.leaders);
         players.addAll(capital.members);

         for (Zone colony : this.state.coloniesOf(capital.id)) {
            players.addAll(colony.leaders);
            players.addAll(colony.members);
         }
      });
      return players.size();
   }

   private int setBanner(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      Optional<Faction> factionOpt = playerOpt.isEmpty() ? Optional.empty() : this.managedFaction(source);
      if (!playerOpt.isEmpty() && !factionOpt.isEmpty()) {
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

            this.state.setFactionBanner(factionOpt.get(), new BannerData(bannerItem.getColor().getSerializedName(), var11));
            CommandUtil.success(source, Msg.ok("warmod.faction.banner.ok", factionOpt.get().displayName));
            return 1;
         }
      } else {
         return 0;
      }
   }

   private int setColor(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Faction> factionOpt = this.managedFaction(source);
      if (factionOpt.isEmpty()) {
         return 0;
      } else {
         String colorArg = StringArgumentType.getString(ctx, "color");
         OptionalInt color = ColorUtil.parse(colorArg);
         if (color.isEmpty()) {
            source.sendFailure(Msg.err("warmod.err.bad_color", colorArg));
            return 0;
         } else {
            this.state.setFactionColor(factionOpt.get(), color.getAsInt());
            CommandUtil.success(source, Msg.ok("warmod.faction.color.ok", factionOpt.get().displayName, ColorUtil.toHex(color.getAsInt())));
            return 1;
         }
      }
   }

   private int clearBanner(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Faction> factionOpt = this.managedFaction(source);
      if (factionOpt.isEmpty()) {
         return 0;
      } else {
         this.state.setFactionBanner(factionOpt.get(), null);
         CommandUtil.success(source, Msg.ok("warmod.faction.banner.cleared", factionOpt.get().displayName));
         return 1;
      }
   }

   private Optional<Faction> managedFaction(CommandSourceStack source) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(Msg.err("warmod.err.not_player"));
         return Optional.empty();
      } else {
         List<Faction> managed = this.state.factions().stream().filter(f -> this.state.canManageFaction(player.getUUID(), f)).toList();
         if (managed.size() == 1) {
            return Optional.of(managed.get(0));
         } else {
            source.sendFailure(Msg.err(managed.isEmpty() ? "warmod.faction.err.manage_none" : "warmod.faction.err.manage_many"));
            return Optional.empty();
         }
      }
   }

   private Optional<Zone> resolveZone(CommandSourceStack source, String arg) {
      Optional<Zone> zone = this.state.resolveZone(arg);
      if (zone.isEmpty()) {
         source.sendFailure(Msg.err("warmod.err.no_zone", arg));
      }

      return zone;
   }

   private Optional<Faction> resolveFaction(CommandSourceStack source, String arg) {
      Optional<Faction> faction = this.state.resolveFaction(arg);
      if (faction.isEmpty()) {
         source.sendFailure(Msg.err("warmod.err.no_faction", arg));
      }

      return faction;
   }

   private void notifyFactionLeaders(CommandSourceStack source, Faction faction, Component message) {
      Optional<Zone> founder = this.state.zone(faction.founderZoneId);
      founder.ifPresent(z -> CommandUtil.notifyPlayers(source.getServer(), z.leaders, message));
   }
}
