package com.warmod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.warmod.domain.Company;
import com.warmod.domain.Faction;
import com.warmod.domain.Organization;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.server.level.ServerPlayer;

/**
 * Quién manda: ceder el liderazgo de una nación o una compañía, y ponerlo o quitarlo desde la
 * administración. Una organización tiene un solo líder: al dárselo a otro, el anterior pasa a miembro.
 *
 * <ul>
 * <li>{@code /nation leader <jugador> [nación]}: el líder cede el mando. En una colonia también lo
 *     puede cambiar, cuando quiera, el líder de su capital, y poner a alguien de la capital.</li>
 * <li>{@code /compania lider <jugador>}: lo mismo en una compañía.</li>
 * <li>{@code /nation admin leader set|remove}, {@code /compania admin lider dar|quitar} y
 *     {@code /faction admin leader <facción> <nación>}: para la administración. Una facción no tiene
 *     un jugador al mando sino una nación, la fundadora, así que lo que se cambia es esa nación.</li>
 * </ul>
 */
public final class LeaderCommands {
   private final WarState state;

   public LeaderCommands(WarState state) {
      this.state = state;
   }

   public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      // Se cuelgan de los comandos que ya existen: registrar otra vez el mismo literal le añade ramas.
      dispatcher.register(Commands.literal("nation")
         .then(Commands.literal("leader")
            .then(Commands.argument("player", GameProfileArgument.gameProfile())
               .executes(this::nationTransfer)
               .then(Commands.argument("zone", StringArgumentType.string()).suggests(WarSuggestions.zones(this.state))
                  .executes(this::nationTransfer))))
         .then(Commands.literal("admin").requires(Perms::isAdmin)
            .then(Commands.literal("leader")
               .then(Commands.literal("set")
                  .then(Commands.argument("zone", StringArgumentType.string()).suggests(WarSuggestions.zones(this.state))
                     .then(Commands.argument("player", GameProfileArgument.gameProfile()).executes(this::nationAdminSet))))
               .then(Commands.literal("remove")
                  .then(Commands.argument("zone", StringArgumentType.string()).suggests(WarSuggestions.zones(this.state))
                     .executes(this::nationAdminRemove))))));
      dispatcher.register(Commands.literal("faction")
         .then(Commands.literal("admin").requires(Perms::isAdmin)
            .then(Commands.literal("leader")
               .then(Commands.argument("faction", StringArgumentType.string()).suggests(WarSuggestions.factions(this.state))
                  .then(Commands.argument("zone", StringArgumentType.string()).suggests(WarSuggestions.zones(this.state))
                     .executes(this::factionAdminSet))))));
      dispatcher.register(this.company("compania"));
      dispatcher.register(this.company("company"));
   }

   private LiteralArgumentBuilder<CommandSourceStack> company(String root) {
      return Commands.literal(root)
         .then(Commands.literal("lider")
            .then(Commands.argument("jugador", GameProfileArgument.gameProfile()).executes(this::companyTransfer)))
         .then(Commands.literal("admin").requires(Perms::isAdmin)
            .then(Commands.literal("lider")
               .then(Commands.literal("dar")
                  .then(Commands.argument("compania", StringArgumentType.string())
                     .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(this.state.companies().all().stream().map(c -> c.id), builder))
                     .then(Commands.argument("jugador", GameProfileArgument.gameProfile()).executes(this::companyAdminSet))))
               .then(Commands.literal("quitar")
                  .then(Commands.argument("compania", StringArgumentType.string())
                     .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(this.state.companies().all().stream().map(c -> c.id), builder))
                     .executes(this::companyAdminRemove)))));
   }

   // --- naciones ------------------------------------------------------------------------------------

   private int nationTransfer(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      // El líder de la nación, el de su capital si es una colonia, o la administración.
      Optional<Zone> zoneOpt = CommandUtil.governedZone(ctx, this.state, "zone");
      var target = CommandUtil.singleProfile(source, GameProfileArgument.getGameProfiles(ctx, "player"));
      if (zoneOpt.isEmpty() || target.isEmpty()) {
         return 0;
      }

      Zone zone = zoneOpt.get();
      UUID who = CommandUtil.idOf(target.get());
      // A una colonia se le puede poner de líder a alguien de la capital, que entra en ella.
      boolean fromCapital = zone.isColony()
         && this.state.zone(zone.parentZoneId).map(capital -> capital.isInhabitant(who) && !WarState.isMercenary(capital, who)).orElse(false);
      return this.set(source, zone, who, CommandUtil.nameOf(target.get()), Perms.isAdmin(source) || fromCapital);
   }

   private int nationAdminSet(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      Optional<Zone> zone = this.zone(source, StringArgumentType.getString(ctx, "zone"));
      var target = CommandUtil.singleProfile(source, GameProfileArgument.getGameProfiles(ctx, "player"));
      if (zone.isEmpty() || target.isEmpty()) {
         return 0;
      }

      return this.set(source, zone.get(), CommandUtil.idOf(target.get()), CommandUtil.nameOf(target.get()), true);
   }

   private int nationAdminRemove(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      Optional<Zone> zone = this.zone(source, StringArgumentType.getString(ctx, "zone"));
      return zone.isPresent() ? this.remove(source, zone.get()) : 0;
   }

   private Optional<Zone> zone(CommandSourceStack source, String arg) {
      Optional<Zone> zone = this.state.resolveZone(arg);
      if (zone.isEmpty()) {
         source.sendFailure(Msg.err("warmod.err.no_zone", arg));
      }

      return zone;
   }

   // --- compañías -----------------------------------------------------------------------------------

   private int companyTransfer(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      Optional<Company> company = this.state.companies().of(player.get().getUUID());
      if (company.isEmpty()) {
         source.sendFailure(Msg.err("warmod.company.err.none"));
         return 0;
      }

      if (!company.get().leaders.contains(player.get().getUUID())) {
         source.sendFailure(Msg.err("warmod.leader.err.not_leader", company.get().displayName));
         return 0;
      }

      var target = CommandUtil.singleProfile(source, GameProfileArgument.getGameProfiles(ctx, "jugador"));
      if (target.isEmpty()) {
         return 0;
      }

      return this.set(source, company.get(), CommandUtil.idOf(target.get()), CommandUtil.nameOf(target.get()), false);
   }

   private int companyAdminSet(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      Optional<Company> company = this.company(source, StringArgumentType.getString(ctx, "compania"));
      var target = CommandUtil.singleProfile(source, GameProfileArgument.getGameProfiles(ctx, "jugador"));
      if (company.isEmpty() || target.isEmpty()) {
         return 0;
      }

      UUID who = CommandUtil.idOf(target.get());
      // De fuera solo puede entrar quien no esté ya en otra compañía ni en una nación, como al invitar.
      if (!company.get().isInhabitant(who) && (this.state.companies().of(who).isPresent() || this.state.companies().isInNation(who))) {
         source.sendFailure(Msg.err("warmod.leader.err.elsewhere", CommandUtil.nameOf(target.get())));
         return 0;
      }

      int done = this.set(source, company.get(), who, CommandUtil.nameOf(target.get()), true);
      if (done == 1) {
         company.get().lastSeen.put(who, System.currentTimeMillis());
      }

      return done;
   }

   private int companyAdminRemove(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      Optional<Company> company = this.company(source, StringArgumentType.getString(ctx, "compania"));
      return company.isPresent() ? this.remove(source, company.get()) : 0;
   }

   private Optional<Company> company(CommandSourceStack source, String arg) {
      Optional<Company> company = this.state.companies().resolve(arg);
      if (company.isEmpty()) {
         source.sendFailure(Msg.err("warmod.company.err.not_found", arg));
      }

      return company;
   }

   // --- facciones -----------------------------------------------------------------------------------

   private int factionAdminSet(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      String factionArg = StringArgumentType.getString(ctx, "faction");
      Optional<Faction> faction = this.state.resolveFaction(factionArg);
      if (faction.isEmpty()) {
         source.sendFailure(Msg.err("warmod.err.no_faction", factionArg));
         return 0;
      }

      Optional<Zone> zone = this.zone(source, StringArgumentType.getString(ctx, "zone"));
      if (zone.isEmpty()) {
         return 0;
      }

      switch (this.state.transferFaction(faction.get(), zone.get())) {
         case ALREADY_FOUNDER -> source.sendFailure(Msg.err("warmod.faction.transfer.already", zone.get().displayName));
         case NOT_MEMBER -> source.sendFailure(Msg.err("warmod.faction.kick.not_member", zone.get().displayName, faction.get().displayName));
         case OK -> {
            source.sendSuccess(() -> Msg.ok("warmod.faction.transfer.ok", faction.get().displayName, zone.get().displayName), true);
            CommandUtil.notifyPlayers(source.getServer(), zone.get().leaders,
               Msg.info("warmod.faction.transfer.notice", faction.get().displayName, zone.get().displayName));
            return 1;
         }
      }

      return 0;
   }

   // --- lo común ------------------------------------------------------------------------------------

   private int set(CommandSourceStack source, Organization org, UUID who, String name, boolean mayJoin) {
      List<UUID> before = List.copyOf(org.leaders());
      switch (this.state.setLeader(org, who, mayJoin)) {
         case ALREADY_LEADER -> source.sendFailure(Msg.err("warmod.leader.err.already", name, org.displayName()));
         case NOT_MEMBER -> source.sendFailure(Msg.err("warmod.leader.err.not_member", name, org.displayName()));
         case MERCENARY -> source.sendFailure(Msg.err("warmod.leader.err.mercenary", name));
         case OK -> {
            source.sendSuccess(() -> Msg.ok("warmod.leader.set.ok", name, org.displayName()), true);
            CommandUtil.notifyPlayer(source.getServer(), who, Msg.info("warmod.leader.set.notice", org.displayName()));
            for (UUID old : before) {
               if (!old.equals(who)) {
                  CommandUtil.notifyPlayer(source.getServer(), old, Msg.info("warmod.leader.set.demoted", org.displayName(), name));
               }
            }

            return 1;
         }
      }

      return 0;
   }

   private int remove(CommandSourceStack source, Organization org) {
      List<UUID> before = List.copyOf(org.leaders());
      if (!this.state.clearLeaders(org)) {
         source.sendFailure(Msg.err("warmod.leader.remove.none", org.displayName()));
         return 0;
      }

      source.sendSuccess(() -> Msg.ok("warmod.leader.remove.ok", org.displayName()), true);
      CommandUtil.notifyPlayers(source.getServer(), before, Msg.info("warmod.leader.remove.notice", org.displayName()));
      return 1;
   }
}
