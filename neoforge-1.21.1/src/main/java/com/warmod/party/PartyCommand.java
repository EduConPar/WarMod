package com.warmod.party;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.List;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /party}: grupos de hasta seis para jugar juntos.
 *
 * <pre>
 * /party crear                     funda una party (invitar también la funda)
 * /party invitar &lt;jugador&gt;         solo el líder
 * /party expulsar &lt;jugador&gt;        solo el líder
 * /party lista                     solo el líder: miembros y quién está conectado
 * /party disolver                  solo el líder: todos fuera
 * /party aceptar|rechazar [líder]  quien ha sido invitado
 * /party salir                     cualquier miembro menos el líder
 * </pre>
 *
 * <p>Cada subcomando tiene también su nombre en inglés ({@code invite}, {@code kick}, {@code list},
 * {@code disband}…), que es como mucha gente lo va a escribir por costumbre.
 */
public final class PartyCommand {
   private PartyCommand() {
   }

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("party").executes(ctx -> run(ctx, PartyCommand::help));
      for (String word : List.of("crear", "create")) {
         root.then(Commands.literal(word).executes(ctx -> run(ctx, p -> PartyService.get().create(p))));
      }

      for (String word : List.of("invitar", "invite")) {
         root.then(Commands.literal(word).then(Commands.argument("jugador", EntityArgument.player())
            .executes(ctx -> {
               ServerPlayer target = EntityArgument.getPlayer(ctx, "jugador");
               return run(ctx, p -> PartyService.get().invite(p, target));
            })));
      }

      for (String word : List.of("expulsar", "kick")) {
         root.then(Commands.literal(word).then(Commands.argument("jugador", StringArgumentType.word()).suggests(kickable())
            .executes(ctx -> run(ctx, p -> PartyService.get().kick(p, StringArgumentType.getString(ctx, "jugador"))))));
      }

      for (String word : List.of("lista", "list")) {
         root.then(Commands.literal(word).executes(ctx -> run(ctx, p -> PartyService.get().list(p))));
      }

      for (String word : List.of("disolver", "disband")) {
         root.then(Commands.literal(word).executes(ctx -> run(ctx, p -> PartyService.get().disband(p))));
      }

      for (String word : List.of("aceptar", "accept")) {
         root.then(Commands.literal(word)
            .executes(ctx -> run(ctx, p -> PartyService.get().accept(p, null)))
            .then(Commands.argument("lider", StringArgumentType.word()).suggests(inviters())
               .executes(ctx -> run(ctx, p -> PartyService.get().accept(p, StringArgumentType.getString(ctx, "lider"))))));
      }

      for (String word : List.of("rechazar", "decline")) {
         root.then(Commands.literal(word)
            .executes(ctx -> run(ctx, p -> PartyService.get().decline(p, null)))
            .then(Commands.argument("lider", StringArgumentType.word()).suggests(inviters())
               .executes(ctx -> run(ctx, p -> PartyService.get().decline(p, StringArgumentType.getString(ctx, "lider"))))));
      }

      for (String word : List.of("salir", "leave")) {
         root.then(Commands.literal(word).executes(ctx -> run(ctx, p -> PartyService.get().leave(p))));
      }

      dispatcher.register(root);
   }

   private static int run(CommandContext<CommandSourceStack> ctx, Function<ServerPlayer, Integer> action) throws CommandSyntaxException {
      return action.apply(ctx.getSource().getPlayerOrException());
   }

   private static int help(ServerPlayer player) {
      player.sendSystemMessage(com.warmod.i18n.Msg.info("warmod.party.help"));
      return 1;
   }

   private static SuggestionProvider<CommandSourceStack> kickable() {
      return (ctx, builder) -> {
         ServerPlayer player = ctx.getSource().getPlayer();
         return SharedSuggestionProvider.suggest(player == null ? List.of() : PartyService.get().kickableNames(player.getUUID()), builder);
      };
   }

   private static SuggestionProvider<CommandSourceStack> inviters() {
      return (ctx, builder) -> {
         ServerPlayer player = ctx.getSource().getPlayer();
         return SharedSuggestionProvider.suggest(player == null ? List.of() : PartyService.get().invitingLeaders(player.getUUID()), builder);
      };
   }
}
