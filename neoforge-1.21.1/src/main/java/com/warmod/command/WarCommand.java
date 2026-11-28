package com.warmod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.warmod.domain.Faction;
import com.warmod.domain.War;
import com.warmod.domain.WarRecord;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import com.warmod.war.WarChronicle;
import com.warmod.war.WarTicker;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.network.chat.Component;

public final class WarCommand {
   private final WarState state;
   private final WarTicker ticker;
   private static final SimpleDateFormat DATE = new SimpleDateFormat("dd/MM/yyyy");
   private static final int BOOK_PAGE_LINES = 14;
   private static final int BOOK_LINE_WIDTH = 18;

   public WarCommand(WarState state, WarTicker ticker) {
      this.state = state;
      this.ticker = ticker;
   }

   public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         Commands.literal("war")
            // --- abierto ------------------------------------------------------------------
            .then(Commands.literal("list").executes(this::list))
            .then(Commands.literal("contributions").executes(this::contributions))
            .then(Commands.literal("spectate")
               .then(Commands.argument("target", EntityArgument.player()).executes(this::spectate)))
            .then(Commands.literal("history")
               .executes(this::historyMenu)
               .then(warArg()
                  .executes(ctx -> this.history(ctx, false))
                  .then(Commands.literal("print").executes(ctx -> this.history(ctx, true)))
                  .then(Commands.literal("clear")
                     .requires(Perms::isAdmin)
                     .executes(ctx -> this.clearHistoryOne(ctx, false))
                     .then(Commands.literal("confirm").executes(ctx -> this.clearHistoryOne(ctx, true))))
                  .then(Commands.literal("upload")
                     .requires(Perms::isAdmin)
                     .executes(ctx -> this.uploadHistoryBook(ctx, false))
                     .then(Commands.literal("remove").executes(ctx -> this.uploadHistoryBook(ctx, true)))))
               .then(Commands.literal("clear")
                  .requires(Perms::isAdmin)
                  .executes(ctx -> this.clearHistory(ctx, false))
                  .then(Commands.literal("confirm").executes(ctx -> this.clearHistory(ctx, true)))))

            // --- lo declara quien gobierna, y siempre con un motivo -----------------------
            .then(Commands.literal("declare")
               .then(Commands.argument("objetivo", StringArgumentType.string())
                  .suggests(WarSuggestions.sides(this.state))
                  .then(Commands.argument("casusbelli", StringArgumentType.greedyString()).executes(this::declare))))
            .then(Commands.literal("join")
               .then(warArg()
                  .then(Commands.literal("attacker")
                     .then(Commands.argument("casusbelli", StringArgumentType.greedyString())
                        .executes(ctx -> this.joinWar(ctx, true))))
                  .then(Commands.literal("defender")
                     .then(Commands.argument("casusbelli", StringArgumentType.greedyString())
                        .executes(ctx -> this.joinWar(ctx, false))))))

            // --- staff ---------------------------------------------------------------------
            .then(Commands.literal("battle")
               .requires(Perms::isAdmin)
               .then(Commands.literal("schedule")
                  .then(warArg()
                     .then(Commands.argument("dia", IntegerArgumentType.integer(1, 31))
                        .then(Commands.argument("mes", IntegerArgumentType.integer(1, 12))
                           .then(Commands.argument("año", IntegerArgumentType.integer(1))
                              .then(Commands.argument("hora", IntegerArgumentType.integer(0, 23))
                                 .then(Commands.argument("minuto", IntegerArgumentType.integer(0, 59))
                                    .then(Commands.argument("durationMinutes", IntegerArgumentType.integer(1))
                                       .then(Commands.argument("regions", StringArgumentType.string())
                                          .executes(ctx -> this.schedule(ctx, 900, 60))
                                          .then(Commands.argument("captureSeconds", IntegerArgumentType.integer(1))
                                             .then(Commands.argument("cooldownSeconds", IntegerArgumentType.integer(0))
                                                .executes(ctx -> this.schedule(
                                                   ctx,
                                                   IntegerArgumentType.getInteger(ctx, "captureSeconds"),
                                                   IntegerArgumentType.getInteger(ctx, "cooldownSeconds")
                                                )))))))))))))
               .then(Commands.literal("front")
                  .then(warArg()
                     .then(Commands.argument("frente", StringArgumentType.string())
                        .suggests(WarSuggestions.sides(this.state))
                        .executes(this::battleFront))))
               .then(Commands.literal("cancel").then(warArg().executes(this::cancel))))
            .then(Commands.literal("assign")
               .requires(Perms::isAdmin)
               .then(warArg()
                  .then(Commands.argument("region", StringArgumentType.string())
                     .then(Commands.argument("nation", StringArgumentType.string())
                        .suggests(WarSuggestions.zones(this.state))
                        .executes(this::assign)))))
            .then(Commands.literal("end")
               .requires(Perms::isAdmin)
               .then(warArg()
                  .executes(this::end)
                  .then(Commands.argument("winner", StringArgumentType.string()).executes(this::end))))
            .then(Commands.literal("peace")
               .requires(Perms::isAdmin)
               .then(Commands.literal("end")
                  .executes(ctx -> this.peaceEnd(ctx, null))
                  .then(warArg().executes(ctx -> this.peaceEnd(ctx, StringArgumentType.getString(ctx, "war"))))))
            .then(Commands.literal("practice")
               .requires(Perms::isAdmin)
               .then(Commands.argument("attacker", StringArgumentType.string())
                  .suggests(WarSuggestions.sides(this.state))
                  .then(Commands.argument("defender", StringArgumentType.string())
                     .suggests(WarSuggestions.sides(this.state))
                     .executes(this::declarePractice))))
            .then(Commands.literal("rename")
               .requires(Perms::isAdmin)
               .then(warArg().then(Commands.argument("name", StringArgumentType.string()).executes(this::renameWar))))
            .then(Commands.literal("battlerename")
               .requires(Perms::isAdmin)
               .then(warArg()
                  .then(Commands.argument("number", IntegerArgumentType.integer(1))
                     .then(Commands.argument("name", StringArgumentType.string()).executes(this::renameBattle)))))
            .then(Commands.literal("winner")
               .requires(Perms::isAdmin)
               .then(warArg().then(Commands.argument("winner", StringArgumentType.string()).executes(this::setWinner))))
      );
   }

   /** La fecha de la batalla tal como se anuncia: «02/06/2026 a las 12:30». */
   private static String formatWhen(java.time.LocalDateTime when) {
      return String.format(
         Msg.raw("warmod.ui.war_cmd.1"), when.getDayOfMonth(), when.getMonthValue(), when.getYear(), when.getHour(), when.getMinute()
      );
   }

   private RequiredArgumentBuilder<CommandSourceStack, String> warArg() {
      return Commands.argument("war", StringArgumentType.string()).suggests(WarSuggestions.wars(this.state));
   }

   private SuggestionProvider<CommandSourceStack> warIds() {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(this.state.wars().stream().map(w -> w.id).toList(), builder);
   }

   private SuggestionProvider<CommandSourceStack> sides() {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(
         Stream.concat(this.state.zones().stream().filter(z -> !z.isColony()).map(z -> z.id), this.state.factions().stream().map(f -> f.id))
            .map(WarSuggestions::quoteIfNeeded)
            .toList(),
         builder
      );
   }

   private SuggestionProvider<CommandSourceStack> practiceSides() {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(
         Stream.concat(this.state.zones().stream().map(z -> z.id), this.state.factions().stream().map(f -> f.id))
            .map(WarSuggestions::quoteIfNeeded)
            .toList(),
         builder
      );
   }

   private int declarePractice(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<Object> attacker = this.resolveSide(source, StringArgumentType.getString(ctx, "attacker"));
      Optional<Object> defender = this.resolveSide(source, StringArgumentType.getString(ctx, "defender"));
      if (attacker.isEmpty() || defender.isEmpty()) {
         return 0;
      } else {
         Optional<War> war = this.state
            .declarePracticeWar(
               attacker.get() instanceof Zone z ? z : null,
               attacker.get() instanceof Faction f ? f : null,
               defender.get() instanceof Zone z ? z : null,
               defender.get() instanceof Faction f ? f : null
            );
         if (war.isEmpty()) {
            source.sendFailure(Msg.err("warmod.war.err.same_side"));
            return 0;
         } else {
            CommandUtil.success(
               source,
               Msg.ok("warmod.war.practice.declared", this.ticker.sideName(war.get(), true), this.ticker.sideName(war.get(), false), war.get().id)
            );
            broadcast(source, Msg.t("warmod.war.practice.declared.broadcast", this.ticker.sideName(war.get(), true), this.ticker.sideName(war.get(), false)));
            return 1;
         }
      }
   }

   /**
    * El bando que representa quien ejecuta el comando: su facción si lidera una, y si no su nación.
    * La facción manda sobre la nación porque una guerra declarada por el líder de una facción la
    * hace la facción entera, no solo su zona de cabecera.
    *
    * <p>Es lo que sustituye a que un admin escribiera los dos bandos a mano: ahora declarar es cosa
    * de quien gobierna, y solo puede hacerlo en su propio nombre.
    */
   private Optional<Object> ownSide(CommandSourceStack source) {
      Optional<ServerPlayer> playerOpt = CommandUtil.requirePlayer(source);
      if (playerOpt.isEmpty()) {
         return Optional.empty();
      }

      UUID player = playerOpt.get().getUUID();
      List<Zone> led = this.state.zonesLedBy(player);
      if (led.isEmpty()) {
         source.sendFailure(Msg.err("warmod.err.lead_none"));
         return Optional.empty();
      }

      if (led.size() > 1) {
         source.sendFailure(Msg.err("warmod.err.specify_zone"));
         return Optional.empty();
      }

      Zone zone = led.get(0);
      if (zone.factionId != null) {
         Optional<Faction> faction = this.state.faction(zone.factionId);
         if (faction.isPresent() && faction.get().founderZoneId.equals(zone.id)) {
            return Optional.of(faction.get());
         }
      }

      return Optional.of(zone);
   }

   /** El motivo de la declaración, obligatorio y sin vaciar. */
   private Optional<String> casusBelli(CommandContext<CommandSourceStack> ctx) {
      String text = StringArgumentType.getString(ctx, "casusbelli").trim();
      if (text.isEmpty()) {
         ((CommandSourceStack)ctx.getSource()).sendFailure(Msg.err("warmod.war.err.no_casus_belli"));
         return Optional.empty();
      }

      return Optional.of(text);
   }

   private Optional<Object> resolveSide(CommandSourceStack source, String name) {
      Optional<Zone> zone = this.state.resolveZone(name);
      if (zone.isPresent()) {
         return Optional.of(zone.get());
      } else {
         Optional<Faction> faction = this.state.resolveFaction(name);
         if (faction.isPresent()) {
            return Optional.of(faction.get());
         } else {
            source.sendFailure(Msg.err("warmod.war.err.no_side", name));
            return Optional.empty();
         }
      }
   }

   private int declare(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<String> motive = this.casusBelli(ctx);
      Optional<Object> attacker = motive.isEmpty() ? Optional.empty() : this.ownSide(source);
      Optional<Object> defender = attacker.isEmpty()
         ? Optional.empty()
         : this.resolveSide(source, StringArgumentType.getString(ctx, "objetivo"));
      if (!attacker.isEmpty() && !defender.isEmpty()) {
         WarState.WarDeclareResult result = this.state
            .declareWar(
               attacker.get() instanceof Zone zx ? zx : null,
               attacker.get() instanceof Faction fx ? fx : null,
               defender.get() instanceof Zone z ? z : null,
               defender.get() instanceof Faction f ? f : null,
               motive.get()
            );
         switch (result) {
            case SAME_SIDE:
               source.sendFailure(Msg.err("warmod.war.err.same_side"));
               break;
            case ALREADY_AT_WAR:
               source.sendFailure(Msg.err("warmod.war.err.already"));
               break;
            case SIDE_IS_ABANDONED:
               source.sendFailure(Msg.err("warmod.war.err.abandoned"));
               break;
            case SIDE_IS_COLONY:
               source.sendFailure(Msg.err("warmod.war.err.colony"));
               break;
            case NOT_OWN_CAPITAL:
               source.sendFailure(Msg.err("warmod.war.err.not_own_capital"));
               break;
            case NO_CAPITAL:
               source.sendFailure(Msg.err("warmod.war.err.no_capital"));
               break;
            case IN_GRACE:
               this.state.lastGraceBlocker().ifPresent(z -> source.sendFailure(Msg.err(
                  "warmod.war.err.grace", z.displayName,
                  com.warmod.protection.ProtectionCosts.formatDays(com.warmod.protection.NationGrace.graceDaysLeft(z)))));
               break;
            case JOINED_EXISTING:
               this.state.lastJoinedWar().ifPresent(warx -> {
                  String joiner = attacker.get() instanceof Zone zxx ? zxx.displayName : ((Faction)attacker.get()).displayName;
                  String target = defender.get() instanceof Zone zx ? zx.displayName : ((Faction)defender.get()).displayName;
                  this.state.addWarParticipant(warx, joiner);
                  this.state.logWarEvent(warx, Msg.raw("warmod.war.history.event.declared_joined", joiner, target));
                  broadcast(source, Msg.t("warmod.war.history.event.declared_joined", joiner, target));
                  WarTicker.playWarHorn(source.getServer());
               });
               break;
            case OK:
               War war = this.state.wars().get(this.state.wars().size() - 1);
               CommandUtil.success(source, Msg.ok("warmod.war.declared", this.ticker.sideName(war, true), this.ticker.sideName(war, false), war.id));
               broadcast(
                  source,
                  Msg.t(
                     war.independence ? "warmod.war.declared.independence" : "warmod.war.declared.broadcast",
                     this.ticker.sideName(war, true),
                     this.ticker.sideName(war, false)
                  )
               );
               broadcast(source, Msg.t("warmod.war.casus_belli", motive.get()));
               this.state.logWarEvent(war, Msg.raw("warmod.war.casus_belli", motive.get()));
               if (war.defenderAllyZoneIds != null) {
                  for (String allyId : war.defenderAllyZoneIds) {
                     this.state
                        .zone(allyId)
                        .ifPresent(ally -> broadcast(source, Msg.t("warmod.war.allies.joined", ally.displayName, this.ticker.sideName(war, false))));
                  }
               }

               WarTicker.playWarHorn(source.getServer());
         }

         return result == WarState.WarDeclareResult.OK ? 1 : 0;
      } else {
         return 0;
      }
   }

   private Optional<War> resolveWar(CommandContext<CommandSourceStack> ctx) {
      String id = StringArgumentType.getString(ctx, "war");
      Optional<War> war = this.state.war(id);
      if (war.isEmpty()) {
         ((CommandSourceStack)ctx.getSource()).sendFailure(Msg.err("warmod.war.err.no_war", id));
      }

      return war;
   }

   private int end(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<War> warOpt = this.resolveWar(ctx);
      if (warOpt.isEmpty()) {
         return 0;
      } else {
         War war = warOpt.get();
         String a = this.ticker.sideName(war, true);
         String d = this.ticker.sideName(war, false);
         Optional<String> winnerArg = CommandUtil.optionalString(ctx, "winner");
         if (winnerArg.isPresent()) {
            Boolean attackerWon = this.resolveWinner(war, winnerArg.get());
            if (attackerWon == null) {
               source.sendFailure(Msg.err("warmod.war.err.not_a_side", winnerArg.get()));
               return 0;
            }

            this.state.setWarWinner(war.id, this.ticker.sideName(war, attackerWon));
            broadcast(source, Msg.t("warmod.war.won.broadcast", this.ticker.sideName(war, attackerWon), this.ticker.sideName(war, !attackerWon)));
            if (!this.ticker.showLeaderboard(source.getServer(), war, attackerWon)) {
               CommandUtil.success(source, Msg.info("warmod.war.points.not_applicable"));
            }
         }

         this.ticker.clearBattleRuntime(source.getServer(), war);
         this.state.logWarEvent(war, Msg.raw("warmod.war.history.event.peace", a, d));
         this.state.endWar(war);
         CommandUtil.success(source, Msg.ok("warmod.war.ended", a, d));
         broadcast(source, Msg.t("warmod.war.ended.broadcast", a, d));
         return 1;
      }
   }

   private Boolean resolveWinner(War war, String name) {
      Optional<Zone> zone = this.state.resolveZone(name);
      Optional<Faction> faction = this.state.resolveFaction(name);
      String id = zone.<String>map(z -> z.id).orElseGet(() -> faction.<String>map(f -> f.id).orElse(name));
      if (id.equals(war.attackerZoneId) || id.equals(war.attackerFactionId)) {
         return true;
      } else {
         return !id.equals(war.defenderZoneId) && !id.equals(war.defenderFactionId) ? null : false;
      }
   }

   private int schedule(CommandContext<CommandSourceStack> ctx, int captureSeconds, int cooldownSeconds) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<War> warOpt = this.resolveWar(ctx);
      if (warOpt.isEmpty()) {
         return 0;
      } else {
         War war = warOpt.get();
         int duration = IntegerArgumentType.getInteger(ctx, "durationMinutes");
         String regionsArg = StringArgumentType.getString(ctx, "regions");

         // La batalla se convoca en fecha y hora reales, no en «dentro de N minutos»: una batalla es
         // una cita a la que la gente tiene que poder venir, y para eso hace falta una fecha que se
         // pueda anunciar. Se interpreta en la zona horaria del servidor.
         java.time.LocalDateTime when;
         try {
            when = java.time.LocalDateTime.of(
               IntegerArgumentType.getInteger(ctx, "año"),
               IntegerArgumentType.getInteger(ctx, "mes"),
               IntegerArgumentType.getInteger(ctx, "dia"),
               IntegerArgumentType.getInteger(ctx, "hora"),
               IntegerArgumentType.getInteger(ctx, "minuto")
            );
         } catch (java.time.DateTimeException e) {
            source.sendFailure(Msg.err("warmod.war.err.bad_date"));
            return 0;
         }

         long startAt = when.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
         if (startAt <= System.currentTimeMillis()) {
            source.sendFailure(Msg.err("warmod.war.err.date_past"));
            return 0;
         }

         War.Battle battle = new War.Battle();
         battle.startAt = startAt;
         battle.durationMillis = duration * 60000L;
         battle.captureMillis = captureSeconds * 1000L;
         battle.cooldownMillis = cooldownSeconds * 1000L;

         for (String ref : regionsArg.split(",")) {
            String trimmed = ref.trim();
            if (!trimmed.isEmpty()) {
               Optional<WarTicker.RegionTarget> target = this.ticker.resolveRegion(trimmed);
               if (target.isEmpty()) {
                  source.sendFailure(Msg.err("warmod.war.err.no_region", trimmed));
                  return 0;
               }

               if (this.sideOwningZone(war, target.get().zone()) == null) {
                  source.sendFailure(Msg.err("warmod.war.err.region_not_defender", trimmed));
                  return 0;
               }

               battle.regions.add(trimmed);
            }
         }

         if (battle.regions.isEmpty()) {
            source.sendFailure(Msg.err("warmod.war.err.no_region", regionsArg));
            return 0;
         } else {
            this.state.scheduleBattle(war, battle);
            CommandUtil.success(
               source, Msg.ok("warmod.war.battle.scheduled", formatWhen(when), String.valueOf(duration), String.valueOf(battle.regions.size()))
            );
            broadcast(
               source,
               Msg.t("warmod.war.battle.scheduled.broadcast", this.ticker.sideName(war, true), this.ticker.sideName(war, false), formatWhen(when))
            );
            return 1;
         }
      }
   }

   /**
    * Deja apuntado en qué frente se pelea la batalla programada.
    *
    * <p>Una guerra puede tener varios atacantes que no son aliados entre sí: cada uno entró por su
    * cuenta contra el mismo defensor. La batalla es de uno de ellos, no de todos, así que hay que
    * decir de cuál. {@code todos} la devuelve al frente original, el de la declaración que abrió la
    * guerra.
    */
   private int battleFront(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<War> warOpt = this.resolveWar(ctx);
      if (warOpt.isEmpty()) {
         return 0;
      }

      War war = warOpt.get();
      if (war.battle == null) {
         source.sendFailure(Msg.err("warmod.war.err.no_battle"));
         return 0;
      }

      String arg = StringArgumentType.getString(ctx, "frente").trim();
      if (arg.equalsIgnoreCase("todos") || arg.equalsIgnoreCase("all")) {
         this.state.setBattleFront(war, null);
         CommandUtil.success(source, Msg.ok("warmod.war.battle.front.main"));
         return 1;
      }

      Optional<Object> side = this.resolveSide(source, arg);
      if (side.isEmpty()) {
         return 0;
      }

      String id = side.get() instanceof Zone z ? z.id : ((Faction)side.get()).id;
      String name = side.get() instanceof Zone z2 ? z2.displayName : ((Faction)side.get()).displayName;
      if (this.state.sideOfParticipant(war, id) == null) {
         source.sendFailure(Msg.err("warmod.war.battle.front.err.not_in_war", name));
         return 0;
      }

      this.state.setBattleFront(war, this.state.frontOf(war, id));
      CommandUtil.success(source, Msg.ok("warmod.war.battle.front.ok", name));
      return 1;
   }

   private int cancel(CommandContext<CommandSourceStack> ctx) {
      Optional<War> war = this.resolveWar(ctx);
      if (war.isEmpty()) {
         return 0;
      } else {
         this.ticker.clearBattleRuntime(((CommandSourceStack)ctx.getSource()).getServer(), war.get());
         this.state.cancelBattle(war.get());
         CommandUtil.success((CommandSourceStack)ctx.getSource(), Msg.ok("warmod.war.battle.cancelled", war.get().id));
         return 1;
      }
   }

   private int assign(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<War> warOpt = this.resolveWar(ctx);
      if (warOpt.isEmpty()) {
         return 0;
      } else {
         War war = warOpt.get();
         String regionName = StringArgumentType.getString(ctx, "region");
         String nationName = StringArgumentType.getString(ctx, "nation");
         Optional<War.PendingConquest> pending = war.pendingConquests.stream().filter(p -> p.region.equalsIgnoreCase(regionName)).findFirst();
         if (pending.isEmpty()) {
            source.sendFailure(Msg.err("warmod.war.err.no_pending", regionName));
            return 0;
         } else {
            String conquerorFactionId = pending.get().factionId != null ? pending.get().factionId : war.attackerFactionId;
            Optional<Faction> faction = conquerorFactionId == null ? Optional.empty() : this.state.faction(conquerorFactionId);
            if (!Perms.isAdmin(source)) {
               ServerPlayer player = source.getPlayer();
               if (player == null || faction.isEmpty() || !this.state.canManageFaction(player.getUUID(), faction.get())) {
                  source.sendFailure(Msg.err("warmod.war.err.not_manager"));
                  return 0;
               }
            }

            Optional<Zone> nation = this.state.resolveZone(nationName);
            if (nation.isEmpty()) {
               source.sendFailure(Msg.err("warmod.err.no_zone", nationName));
               return 0;
            } else if (faction.isPresent() && !faction.get().memberZoneIds.contains(nation.get().id)) {
               source.sendFailure(Msg.err("warmod.war.err.not_in_attacker_faction", nation.get().displayName));
               return 0;
            } else {
               this.state.assignConquest(war, pending.get(), nation.get());
               CommandUtil.success(source, Msg.ok("warmod.war.assigned", regionName, nation.get().displayName));
               broadcast(source, Msg.t("warmod.war.assigned.broadcast", regionName, nation.get().displayName));
               return 1;
            }
         }
      }
   }

   private int list(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      List<War> wars = this.state.wars();
      CommandUtil.success(source, Msg.info("warmod.war.list.header", String.valueOf(wars.size())));

      for (War war : wars) {
         StringBuilder line = new StringBuilder("- " + war.id + " — " + this.ticker.sideName(war, true) + " ⚔ " + this.ticker.sideName(war, false));
         if (war.practice) {
            line.append(" ").append(Msg.raw("warmod.war.list.practice"));
         }

         if (war.battle != null) {
            long minutes = Math.max(0L, (war.battle.startAt - System.currentTimeMillis()) / 60000L);
            line.append(
               war.battle.started ? " " + Msg.raw("warmod.war.list.battle_active") : " " + Msg.raw("warmod.war.list.battle_in", String.valueOf(minutes))
            );
         }

         if (!war.pendingConquests.isEmpty()) {
            line.append(" ").append(Msg.raw("warmod.war.list.pending", String.valueOf(war.pendingConquests.size())));
         }

         CommandUtil.success(source, Component.literal(line.toString()));
      }

      return wars.size();
   }

   private int joinWar(CommandContext<CommandSourceStack> ctx, boolean attackerSide) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<War> warOpt = this.resolveWar(ctx);
      Optional<String> motive = warOpt.isEmpty() ? Optional.empty() : this.casusBelli(ctx);
      Optional<Object> joiner = motive.isEmpty() ? Optional.empty() : this.ownSide(source);
      if (!warOpt.isEmpty() && !joiner.isEmpty()) {
         War war = warOpt.get();
         Zone zone = joiner.get() instanceof Zone z ? z : null;
         Faction faction = joiner.get() instanceof Faction f ? f : null;
         String joinMotive = motive.get();
         switch (this.state.joinWar(war, attackerSide, zone, faction)) {
            case SIDE_IS_ABANDONED:
               source.sendFailure(Msg.err("warmod.war.err.abandoned"));
               return 0;
            case SIDE_IS_COLONY:
               source.sendFailure(Msg.err("warmod.war.err.colony"));
               return 0;
            case ALREADY_IN_WAR:
               source.sendFailure(Msg.err("warmod.war.err.already"));
               return 0;
            case IN_GRACE:
               this.state.lastGraceBlocker().ifPresent(z -> source.sendFailure(Msg.err(
                  "warmod.war.err.grace", z.displayName,
                  com.warmod.protection.ProtectionCosts.formatDays(com.warmod.protection.NationGrace.graceDaysLeft(z)))));
               return 0;
            case OK:
               String name = zone != null ? zone.displayName : faction.displayName;
               String sideName = this.ticker.sideName(war, attackerSide);
               this.state.addWarParticipant(war, name);
               this.state.logWarEvent(war, Msg.raw("warmod.war.joined", name, sideName));
               broadcast(source, Msg.t("warmod.war.joined", name, sideName));
               broadcast(source, Msg.t("warmod.war.casus_belli", joinMotive));
               this.state.logWarEvent(war, Msg.raw("warmod.war.casus_belli", joinMotive));
               WarTicker.playWarHorn(source.getServer());
            default:
               return 1;
         }
      } else {
         return 0;
      }
   }

   private int clearHistory(CommandContext<CommandSourceStack> ctx, boolean confirmed) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      long ended = this.state.warHistory().stream().filter(r -> r.endedAt != 0L).count();
      if (ended == 0L) {
         source.sendFailure(Msg.err("warmod.war.history.clear.none"));
         return 0;
      } else if (!confirmed) {
         source.sendFailure(Msg.err("warmod.war.history.clear.confirm", String.valueOf(ended)));
         return 0;
      } else {
         int removed = this.state.clearHistory();
         CommandUtil.success(source, Msg.ok("warmod.war.history.cleared", String.valueOf(removed)));
         return removed;
      }
   }

   private int clearHistoryOne(CommandContext<CommandSourceStack> ctx, boolean confirmed) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      String warId = StringArgumentType.getString(ctx, "war");
      Optional<WarRecord> record = this.state.historyOf(warId);
      if (record.isEmpty() || record.get().endedAt == 0L) {
         source.sendFailure(Msg.err("warmod.war.history.clear.none_single", warId));
         return 0;
      } else {
         String label = record.get().name != null && !record.get().name.isBlank() ? record.get().name : warId;
         if (!confirmed) {
            source.sendFailure(Msg.err("warmod.war.history.clear.confirm_single", label, warId));
            return 0;
         } else {
            this.state.clearHistoryEntry(record.get());
            CommandUtil.success(source, Msg.ok("warmod.war.history.cleared_single", label));
            return 1;
         }
      }
   }

   private SuggestionProvider<CommandSourceStack> historyIds() {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(this.state.warHistory().stream().map(r -> r.warId).distinct().toList(), builder);
   }

   private int renameWar(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      String warId = StringArgumentType.getString(ctx, "war");
      String name = StringArgumentType.getString(ctx, "name").trim();

      switch (this.state.renameWar(warId, name)) {
         case NOT_FOUND:
            source.sendFailure(Msg.err("warmod.war.err.no_war", warId));
            return 0;
         case INVALID_NAME:
            source.sendFailure(Msg.err("warmod.war.rename.err.invalid"));
            return 0;
         case ID_TAKEN:
            source.sendFailure(Msg.err("warmod.war.rename.err.id_taken", name));
            return 0;
         case IN_BATTLE:
            source.sendFailure(Msg.err("warmod.war.rename.err.in_battle"));
            return 0;
         default:
            CommandUtil.success(source, Msg.ok("warmod.war.history.renamed", name, WarState.idForName(name)));
            return 1;
      }
   }

   private int renameBattle(CommandContext<CommandSourceStack> ctx) {
      String warId = StringArgumentType.getString(ctx, "war");
      int number = IntegerArgumentType.getInteger(ctx, "number");
      String name = StringArgumentType.getString(ctx, "name");
      if (!this.state.renameBattle(warId, number, name)) {
         ((CommandSourceStack)ctx.getSource()).sendFailure(Msg.err("warmod.war.history.err.no_battle", String.valueOf(number)));
         return 0;
      } else {
         CommandUtil.success((CommandSourceStack)ctx.getSource(), Msg.ok("warmod.war.history.battle_renamed", String.valueOf(number), name));
         return 1;
      }
   }

   /**
    * Abre la crónica entera. Es lo que hace {@code /war history} a secas, que antes se quedaba en
    * «comando incompleto»: leer la historia del servidor es lo que más se va a hacer con ella, y
    * pedía saberse de memoria el id de una guerra.
    */
   private int historyMenu(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      com.warmod.menu.WarMenu.open(this.state, player.get(), new com.warmod.menu.WarListScreen());
      return 1;
   }

   private int history(CommandContext<CommandSourceStack> ctx, boolean print) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      String warId = StringArgumentType.getString(ctx, "war");
      Optional<WarRecord> recordOpt = this.state.historyOf(warId);
      if (recordOpt.isEmpty()) {
         source.sendFailure(Msg.err("warmod.war.err.no_war", warId));
         return 0;
      } else {
         WarRecord record = recordOpt.get();

         // Con una crónica escrita a mano, esa es la única versión que se entrega: nada por el chat y
         // nada de regenerar el resumen automático.
         if (record.book != null) {
            if (print) {
               source.sendFailure(Msg.err("warmod.war.history.print.has_book", record.name));
               return 0;
            }

            ServerPlayer reader = source.getPlayer();
            if (reader == null) {
               source.sendFailure(Msg.err("warmod.err.not_player"));
               return 0;
            }

            WarChronicle.giveOrDrop(reader, WarChronicle.writtenBook(record.book));
            return 1;
         }

         List<String> lines = WarChronicle.renderHistory(record);
         if (print) {
            ServerPlayer player = source.getPlayer();
            if (player == null) {
               source.sendFailure(Msg.err("warmod.err.not_player"));
               return 0;
            } else {
               WarChronicle.giveHistoryBook(player, record, lines);
               CommandUtil.success(source, Msg.ok("warmod.war.history.printed", record.name));
               return 1;
            }
         } else {
            for (String line : lines) {
               CommandUtil.success(source, Component.literal(line));
            }

            return 1;
         }
      }
   }


   /**
    * "08/03/97 (04/08/2026)" — día del calendario in-game de WarMod (capturado en el momento
    * del evento) primero, día real entre paréntesis. Si WarMod no estaba disponible cuando se
    * registró el evento, {@code serverDate} es null y se muestra solo la fecha real.
    */

   private SuggestionProvider<CommandSourceStack> participants() {
      return (ctx, builder) -> {
         String warArg;
         try {
            warArg = StringArgumentType.getString(ctx, "war");
         } catch (IllegalArgumentException var5) {
            return builder.buildFuture();
         }

         return SharedSuggestionProvider.suggest(
            this.state.historyOf(warArg).map(r -> r.participants.stream()).orElseGet(Stream::of).map(WarSuggestions::quoteIfNeeded), builder
         );
      };
   }

   private int setWinner(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      String warId = StringArgumentType.getString(ctx, "war");
      String winnerArg = StringArgumentType.getString(ctx, "winner").trim();
      Optional<WarRecord> recordOpt = this.state.historyOf(warId);
      if (recordOpt.isEmpty()) {
         source.sendFailure(Msg.err("warmod.war.err.no_war", warId));
         return 0;
      } else {
         WarRecord record = recordOpt.get();
         if (record.endedAt == 0L) {
            source.sendFailure(Msg.err("warmod.war.winner.err.ongoing", record.name));
            return 0;
         } else {
            String winner = record.participants
               .stream()
               .filter(p -> p.equalsIgnoreCase(winnerArg))
               .findFirst()
               .orElseGet(
                  () -> this.state
                     .resolveZone(winnerArg)
                     .map(z -> z.displayName)
                     .orElseGet(() -> this.state.resolveFaction(winnerArg).map(f -> f.displayName).orElse(null))
               );
            if (winner == null || !record.participants.contains(winner)) {
               source.sendFailure(Msg.err("warmod.war.winner.err.not_participant", winnerArg, String.join(", ", record.participants)));
               return 0;
            } else {
               this.state.setWarWinner(warId, winner);
               CommandUtil.success(source, Msg.ok("warmod.war.winner.set", record.name, winner));
               return 1;
            }
         }
      }
   }

   private int uploadHistoryBook(CommandContext<CommandSourceStack> ctx, boolean remove) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      String warId = StringArgumentType.getString(ctx, "war");
      Optional<WarRecord> recordOpt = this.state.historyOf(warId);
      if (recordOpt.isEmpty()) {
         source.sendFailure(Msg.err("warmod.war.err.no_war", warId));
         return 0;
      } else {
         WarRecord record = recordOpt.get();
         if (remove) {
            if (record.book == null) {
               source.sendFailure(Msg.err("warmod.war.history.upload.err.none", record.name));
               return 0;
            } else {
               this.state.setWarBook(warId, null);
               CommandUtil.success(source, Msg.ok("warmod.war.history.upload.removed", record.name));
               return 1;
            }
         } else {
            ServerPlayer player = source.getPlayer();
            if (player == null) {
               source.sendFailure(Msg.err("warmod.err.not_player"));
               return 0;
            } else {
               ItemStack held = player.getMainHandItem();
               WarRecord.BookRecord book = readBook(held, player, record.name);
               if (book == null) {
                  source.sendFailure(Msg.err("warmod.war.history.upload.err.no_book"));
                  return 0;
               } else {
                  this.state.setWarBook(warId, book);
                  CommandUtil.success(source, Msg.ok("warmod.war.history.upload.ok", record.name, book.author));
                  return 1;
               }
            }
         }
      }
   }

   /** Lee el libro de la mano, ya venga firmado o como libro y pluma sin firmar. */
   private static WarRecord.BookRecord readBook(ItemStack held, ServerPlayer uploader, String fallbackTitle) {
      WarRecord.BookRecord book = new WarRecord.BookRecord();
      WrittenBookContent written = (WrittenBookContent)held.get(DataComponents.WRITTEN_BOOK_CONTENT);
      if (written != null) {
         book.title = written.title().get(false);
         book.author = written.author();

         for (Filterable<Component> page : written.pages()) {
            book.pages.add(page.get(false).getString());
         }

         return book;
      } else {
         WritableBookContent draft = (WritableBookContent)held.get(DataComponents.WRITABLE_BOOK_CONTENT);
         if (draft == null) {
            return null;
         } else {
            // Un libro y pluma no lleva firma, así que lo firma quien lo sube.
            book.title = fallbackTitle;
            book.author = uploader.getGameProfile().getName();

            for (Filterable<String> pagex : draft.pages()) {
               book.pages.add(pagex.get(false));
            }

            return book;
         }
      }
   }

   /** Libro firmado y ya no editable, con la generación de 'copia original'. */



   private int contributions(CommandContext<CommandSourceStack> ctx) {
      ServerPlayer player = ((CommandSourceStack)ctx.getSource()).getPlayer();
      if (player == null) {
         ((CommandSourceStack)ctx.getSource()).sendFailure(Msg.err("warmod.err.not_player"));
         return 0;
      } else if (!this.ticker.showContributions(player)) {
         ((CommandSourceStack)ctx.getSource()).sendFailure(Msg.err("warmod.war.contributions.none"));
         return 0;
      } else {
         return 1;
      }
   }

   private int peaceEnd(CommandContext<CommandSourceStack> ctx, String warId) {
      int ended = this.ticker.endNegotiations(((CommandSourceStack)ctx.getSource()).getServer(), warId);
      if (ended == 0) {
         ((CommandSourceStack)ctx.getSource()).sendFailure(Msg.err("warmod.war.peace.none"));
         return 0;
      } else {
         CommandUtil.success((CommandSourceStack)ctx.getSource(), Msg.ok("warmod.war.peace.ended.ok", String.valueOf(ended)));
         return ended;
      }
   }

   private int spectate(CommandContext<CommandSourceStack> ctx) {
      ServerPlayer player = ((CommandSourceStack)ctx.getSource()).getPlayer();
      if (player == null) {
         ((CommandSourceStack)ctx.getSource()).sendFailure(Msg.err("warmod.err.not_player"));
         return 0;
      } else {
         try {
            ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
            return this.ticker.spectate(player, target) ? 1 : 0;
         } catch (CommandSyntaxException var4) {
            ((CommandSourceStack)ctx.getSource()).sendFailure(Msg.err("warmod.err.one_player"));
            return 0;
         }
      }
   }

   private Boolean sideOwningZone(War war, Zone zone) {
      if (this.sideContains(war, false, zone.id)) {
         return true;
      } else if (this.sideContains(war, true, zone.id)) {
         return false;
      } else {
         String anchor = zone.isColony() ? zone.parentZoneId : zone.id;
         if (this.sideContains(war, false, anchor)) {
            return true;
         } else {
            return this.sideContains(war, true, anchor) ? false : null;
         }
      }
   }

   private boolean sideContains(War war, boolean attacker, String anchor) {
      String zoneId = attacker ? war.attackerZoneId : war.defenderZoneId;
      if (zoneId != null && zoneId.equals(anchor)) {
         return true;
      } else {
         String factionId = attacker ? war.attackerFactionId : war.defenderFactionId;
         if (this.state.faction(factionId).map(f -> f.memberZoneIds.contains(anchor)).orElse(false)) {
            return true;
         } else {
            Set<String> allies = attacker ? war.attackerAllyZoneIds : war.defenderAllyZoneIds;
            return allies != null && allies.contains(anchor);
         }
      }
   }

   private static void broadcast(CommandSourceStack source, Component message) {
      source.getServer().getPlayerList().broadcastSystemMessage(message, false);
   }
}
