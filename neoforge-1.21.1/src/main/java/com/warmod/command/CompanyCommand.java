package com.warmod.command;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.warmod.company.CompanyService;
import com.warmod.domain.Company;
import com.warmod.domain.Permission;
import com.warmod.i18n.Msg;
import com.warmod.menu.NationMenu;
import com.warmod.protection.Protection;
import com.warmod.state.CompanyBook;
import com.warmod.state.WarState;
import com.warmod.war.RegionPainter;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /compania}: fundar, gestionar y abandonar compañías de mercenarios.
 *
 * <p>Casi todo lo del día a día se hace desde el menú; aquí queda lo que necesita escribir un nombre o
 * señalar a un jugador, y lo que un admin tiene que poder hacer sin estar dentro.
 */
public final class CompanyCommand {
   private final WarState state;
   private final RegionPainter painter;

   public CompanyCommand(WarState state, RegionPainter painter) {
      this.state = state;
      this.painter = painter;
   }

   public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(this.build("compania"));
      dispatcher.register(this.build("company"));
   }

   private LiteralArgumentBuilder<CommandSourceStack> build(String root) {
      return Commands.literal(root)
         .executes(this::menu)
         .then(Commands.literal("menu").executes(this::menu))
         .then(Commands.literal("lista").executes(this::list))
         .then(Commands.literal("info").executes(ctx -> this.info(ctx, null))
            .then(companyArg().executes(ctx -> this.info(ctx, StringArgumentType.getString(ctx, "compania")))))
         .then(Commands.literal("crear")
            .then(Commands.argument("nombre", StringArgumentType.greedyString()).executes(this::create)))
         .then(Commands.literal("invitar")
            .then(Commands.argument("jugador", GameProfileArgument.gameProfile()).executes(this::invite)))
         .then(Commands.literal("aceptar").then(companyArg().executes(ctx -> this.answer(ctx, true))))
         .then(Commands.literal("rechazar").then(companyArg().executes(ctx -> this.answer(ctx, false))))
         .then(Commands.literal("salir").executes(this::leave))
         .then(Commands.literal("expulsar")
            .then(Commands.argument("jugador", GameProfileArgument.gameProfile()).executes(this::kick)))
         .then(Commands.literal("nexo")
            .executes(this::nexusInfo)
            .then(Commands.literal("info").executes(this::nexusInfo))
            .then(Commands.literal("plantar").executes(ctx -> this.withOwn(ctx, (p, c) -> CompanyService.get().place(p, c))))
            .then(Commands.literal("retirar").executes(ctx -> this.withOwn(ctx, (p, c) -> CompanyService.get().pickUp(p, c)))))
         .then(Commands.literal("evolucionar").executes(ctx -> this.evolve(ctx, false))
            .then(Commands.literal("confirmar").executes(ctx -> this.evolve(ctx, true))))
         .then(Commands.literal("disolver").executes(ctx -> this.disband(ctx, false))
            .then(Commands.literal("confirmar").executes(ctx -> this.disband(ctx, true))))
         .then(Commands.literal("admin").requires(s -> s.hasPermission(Commands.LEVEL_GAMEMASTERS))
            .then(Commands.literal("disolver").then(companyArg().executes(this::adminDisband)))
            .then(Commands.literal("nexo")
               .then(Commands.literal("plantar").then(companyArg()
                  .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(this::adminPlace))))
               .then(Commands.literal("retirar").then(companyArg().executes(this::adminPickUp)))));
   }

   private RequiredArgumentBuilder<CommandSourceStack, String> companyArg() {
      return Commands.argument("compania", StringArgumentType.string())
         .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(this.state.companies().all().stream().map(c -> c.id), builder));
   }

   /** La compañía de quien ejecuta, avisando si no tiene. */
   private Optional<Company> own(CommandSourceStack source, ServerPlayer player) {
      Optional<Company> company = this.state.companies().of(player.getUUID());
      if (company.isEmpty()) {
         source.sendFailure(Msg.err("warmod.company.err.none"));
      }

      return company;
   }

   private boolean allowed(CommandSourceStack source, Company company, ServerPlayer player, String permissionId) {
      if (Protection.hasPermission(this.state, company, player.getUUID(), permissionId)) {
         return true;
      }

      source.sendFailure(Msg.err("warmod.company.err.no_permission"));
      return false;
   }

   private int menu(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      Optional<Company> company = this.own(source, player.get());
      if (company.isEmpty()) {
         return 0;
      }

      NationMenu.open(this.state, this.painter, player.get(), company.get());
      return 1;
   }

   private int list(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      var all = this.state.companies().all();
      CommandUtil.success(source, Msg.info("warmod.company.list.header", String.valueOf(all.size())));
      for (Company company : all) {
         CommandUtil.success(source, Component.literal("- " + company.displayName + " (" + company.id + ") · " + company.everyone().size()));
      }

      return all.size();
   }

   private int info(CommandContext<CommandSourceStack> ctx, String arg) {
      CommandSourceStack source = ctx.getSource();
      Optional<Company> company;
      if (arg != null) {
         company = this.state.companies().resolve(arg);
         if (company.isEmpty()) {
            source.sendFailure(Msg.err("warmod.company.err.not_found", arg));
            return 0;
         }
      } else {
         Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
         if (player.isEmpty()) {
            return 0;
         }

         company = this.own(source, player.get());
         if (company.isEmpty()) {
            return 0;
         }
      }

      Company c = company.get();
      MinecraftServer server = source.getServer();
      CommandUtil.success(source, Msg.info("warmod.company.info.header", c.displayName, c.id));
      CommandUtil.success(source, Msg.info("warmod.company.info.leaders", names(server, c.leaders)));
      CommandUtil.success(source, Msg.info("warmod.company.info.members", c.members.isEmpty() ? Msg.raw("warmod.none") : names(server, c.members)));
      return 1;
   }

   private static String names(MinecraftServer server, java.util.Collection<UUID> ids) {
      return ids.stream().map(id -> CommandUtil.nameOf(server, id)).collect(Collectors.joining(", "));
   }

   private int create(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      String name = StringArgumentType.getString(ctx, "nombre").trim();
      CompanyBook.CreateResult result = this.state.companies().create(name, player.get().getUUID(), System.currentTimeMillis());
      switch (result.result()) {
         case OK -> {
            CommandUtil.success(source, Msg.ok("warmod.company.create.ok", result.company().displayName));
            return 1;
         }
         case IN_NATION -> source.sendFailure(Msg.err("warmod.company.create.err.in_nation"));
         case IN_COMPANY -> source.sendFailure(Msg.err("warmod.company.create.err.in_company"));
         case NAME_TAKEN -> source.sendFailure(Msg.err("warmod.company.create.err.name_taken", name));
         default -> source.sendFailure(Msg.err("warmod.company.create.err.name"));
      }

      return 0;
   }

   private int invite(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      Optional<Company> company = this.own(source, player.get());
      if (company.isEmpty() || !this.allowed(source, company.get(), player.get(), Permission.INVITES)) {
         return 0;
      }

      Optional<GameProfile> target = CommandUtil.singleProfile(source, GameProfileArgument.getGameProfiles(ctx, "jugador"));
      if (target.isEmpty()) {
         return 0;
      }

      Company c = company.get();
      CompanyBook.Result result = this.state.companies().invite(c, target.get().getId(), System.currentTimeMillis());
      switch (result) {
         case OK -> {
            CommandUtil.success(source, Msg.ok("warmod.company.invite.sent", target.get().getName(), c.displayName));
            CommandUtil.notifyPlayer(
               source.getServer(),
               target.get().getId(),
               Msg.t("warmod.company.invite.received", c.displayName)
                  .append(CommandUtil.acceptDeclineButtons("/compania aceptar " + c.id, "/compania rechazar " + c.id))
            );
            return 1;
         }
         case ALREADY_MEMBER -> source.sendFailure(Msg.err("warmod.company.invite.already_member", target.get().getName()));
         case ALREADY_INVITED -> source.sendFailure(Msg.err("warmod.company.invite.already_invited", target.get().getName()));
         case IN_NATION -> source.sendFailure(Msg.err("warmod.company.invite.in_nation", target.get().getName()));
         case IN_COMPANY -> source.sendFailure(Msg.err("warmod.company.invite.in_company", target.get().getName()));
         default -> {
         }
      }

      return 0;
   }

   private int answer(CommandContext<CommandSourceStack> ctx, boolean accept) {
      CommandSourceStack source = ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      String arg = StringArgumentType.getString(ctx, "compania");
      Optional<Company> company = this.state.companies().resolve(arg);
      if (company.isEmpty()) {
         source.sendFailure(Msg.err("warmod.company.err.not_found", arg));
         return 0;
      }

      Company c = company.get();
      UUID id = player.get().getUUID();
      CompanyBook.Result result = accept
         ? this.state.companies().accept(id, c, System.currentTimeMillis())
         : this.state.companies().decline(id, c);
      switch (result) {
         case OK -> {
            if (accept) {
               CommandUtil.success(source, Msg.ok("warmod.company.accept.ok", c.displayName));
               CommandUtil.notifyPlayers(source.getServer(), c.leaders,
                  Msg.info("warmod.company.accept.leader_notice", player.get().getGameProfile().getName(), c.displayName));
            } else {
               CommandUtil.success(source, Msg.ok("warmod.company.decline.ok", c.displayName));
            }

            return 1;
         }
         case NO_INVITE -> source.sendFailure(Msg.err("warmod.company.accept.none", c.displayName));
         case IN_NATION -> source.sendFailure(Msg.err("warmod.company.create.err.in_nation"));
         case IN_COMPANY -> source.sendFailure(Msg.err("warmod.company.create.err.in_company"));
         default -> {
         }
      }

      return 0;
   }

   private int leave(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      Optional<Company> company = this.own(source, player.get());
      if (company.isEmpty()) {
         return 0;
      }

      Company c = company.get();
      WarState.LeaveResult result = this.state.leave(c, player.get().getUUID());
      if (result == WarState.LeaveResult.LAST_LEADER) {
         source.sendFailure(Msg.err("warmod.company.leave.last_leader"));
         return 0;
      }

      CommandUtil.success(source, Msg.ok("warmod.company.leave.ok", c.displayName));
      return 1;
   }

   private int kick(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      Optional<Company> company = this.own(source, player.get());
      if (company.isEmpty() || !this.allowed(source, company.get(), player.get(), Permission.MEMBERS_MANAGE)) {
         return 0;
      }

      Optional<GameProfile> target = CommandUtil.singleProfile(source, GameProfileArgument.getGameProfiles(ctx, "jugador"));
      if (target.isEmpty()) {
         return 0;
      }

      Company c = company.get();
      UUID viewer = player.get().getUUID();
      UUID victim = target.get().getId();
      // Igual que en el menú: solo se echa a quien lleva un rol por debajo del propio.
      if (viewer.equals(victim) || c.isInhabitant(victim) && c.roleOf(viewer).rank >= c.roleOf(victim).rank) {
         source.sendFailure(Msg.err("warmod.nation.role.err.above"));
         return 0;
      }

      WarState.KickResult result = this.state.kick(c, victim);
      switch (result) {
         case OK -> {
            CommandUtil.success(source, Msg.ok("warmod.nation.kick.ok", target.get().getName(), c.displayName));
            CommandUtil.notifyPlayer(source.getServer(), victim, Msg.info("warmod.company.kick.notice", c.displayName));
            return 1;
         }
         case IS_LEADER -> source.sendFailure(Msg.err("warmod.nation.kick.is_leader", target.get().getName()));
         case NOT_MEMBER -> source.sendFailure(Msg.err("warmod.nation.kick.not_member", target.get().getName(), c.displayName));
      }

      return 0;
   }

   private int disband(CommandContext<CommandSourceStack> ctx, boolean confirmed) {
      CommandSourceStack source = ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      Optional<Company> company = this.own(source, player.get());
      if (company.isEmpty() || !this.allowed(source, company.get(), player.get(), "company")) {
         return 0;
      }

      Company c = company.get();
      if (!confirmed) {
         source.sendFailure(Msg.err("warmod.company.disband.confirm", c.displayName, String.valueOf(c.everyone().size())));
         return 0;
      }

      this.dissolve(source.getServer(), c, "warmod.company.disband.notice");
      CommandUtil.success(source, Msg.ok("warmod.company.disband.ok", c.displayName));
      return 1;
   }

   private int adminDisband(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      String arg = StringArgumentType.getString(ctx, "compania");
      Optional<Company> company = this.state.companies().resolve(arg);
      if (company.isEmpty()) {
         source.sendFailure(Msg.err("warmod.company.err.not_found", arg));
         return 0;
      }

      this.dissolve(source.getServer(), company.get(), "warmod.company.disband.notice");
      source.sendSuccess(() -> Msg.ok("warmod.company.disband.ok", company.get().displayName), true);
      return 1;
   }

   /** Disuelve y avisa a quien quede conectado. El almacén del nexo, si está plantado, cae al suelo. */
   private void dissolve(MinecraftServer server, Company company, String noticeKey) {
      CompanyService.get().dissolve(server, company, noticeKey);
   }

   private int adminPlace(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      String arg = StringArgumentType.getString(ctx, "compania");
      Optional<Company> company = this.state.companies().resolve(arg);
      if (company.isEmpty()) {
         source.sendFailure(Msg.err("warmod.company.err.not_found", arg));
         return 0;
      }

      var pos = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(ctx, "pos");
      if (!CompanyService.get().placeAt(source.getLevel(), pos, 0.0F, source.getTextName(), company.get(), source::sendFailure)) {
         return 0;
      }

      source.sendSuccess(() -> Msg.ok("warmod.company.nexus.placed", source.getTextName(), CompanyService.coords(company.get().nexus), "-"), true);
      return 1;
   }

   private int adminPickUp(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      String arg = StringArgumentType.getString(ctx, "compania");
      Optional<Company> company = this.state.companies().resolve(arg);
      if (company.isEmpty() || company.get().nexus == null) {
         source.sendFailure(Msg.err(company.isEmpty() ? "warmod.company.err.not_found" : "warmod.company.nexus.err.none", arg));
         return 0;
      }

      CompanyService.get().forcePickUp(source.getServer(), company.get(), source.getTextName());
      source.sendSuccess(() -> Msg.ok("warmod.company.nexus.picked_up", source.getTextName(), "-"), true);
      return 1;
   }

   /** Ejecuta una acción del jugador sobre su propia compañía. */
   private int withOwn(CommandContext<CommandSourceStack> ctx, java.util.function.BiPredicate<ServerPlayer, Company> action) {
      CommandSourceStack source = ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      Optional<Company> company = this.own(source, player.get());
      return company.isPresent() && action.test(player.get(), company.get()) ? 1 : 0;
   }

   private int nexusInfo(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      Optional<Company> company = this.own(source, player.get());
      if (company.isEmpty()) {
         return 0;
      }

      Company c = company.get();
      long now = System.currentTimeMillis();
      if (c.nexus == null) {
         String deadline = c.relocateDeadline > 0L ? CompanyService.remaining(c.relocateDeadline, now) : "-";
         CommandUtil.success(source, Msg.info(c.nexusDestroyed ? "warmod.company.nexus.info.destroyed" : "warmod.company.nexus.info.none", deadline));
         return 1;
      }

      String move = now >= c.moveCooldownUntil ? Msg.raw("warmod.company.nexus.info.can_move") : CompanyService.remaining(c.moveCooldownUntil, now);
      String health = CompanyService.get().findEntity(source.getServer(), c)
         .map(e -> (int)Math.ceil(e.getHealth()) + "/" + (int)e.getMaxHealth())
         .orElse("?");
      CommandUtil.success(source, Msg.info("warmod.company.nexus.info.placed", CompanyService.coords(c.nexus), c.nexus.dimension, health, move));
      return 1;
   }

   private int evolve(CommandContext<CommandSourceStack> ctx, boolean confirmed) {
      CommandSourceStack source = ctx.getSource();
      Optional<ServerPlayer> player = CommandUtil.requirePlayer(source);
      if (player.isEmpty()) {
         return 0;
      }

      Optional<Company> company = this.own(source, player.get());
      if (company.isEmpty() || !this.allowed(source, company.get(), player.get(), "company")) {
         return 0;
      }

      if (!confirmed) {
         source.sendFailure(Msg.err("warmod.company.evolve.confirm", company.get().displayName));
         return 0;
      }

      return CompanyService.get().evolve(player.get(), company.get()) ? 1 : 0;
   }
}
