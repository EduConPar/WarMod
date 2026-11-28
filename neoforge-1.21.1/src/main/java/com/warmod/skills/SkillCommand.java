package com.warmod.skills;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.warmod.i18n.Msg;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /habilidades} — abre el árbol propio; y lo de administración: dar puntos, ver cómo va alguien
 * y devolverle lo gastado.
 *
 * <p>Abrirlo no necesita el comando —hay tecla—, pero el comando sirve igual desde el chat y deja claro
 * a quien no sepa la tecla dónde está el árbol.
 */
public final class SkillCommand {
   private SkillCommand() {
   }

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(build("habilidades"));
      dispatcher.register(build("skills"));
   }

   private static LiteralArgumentBuilder<CommandSourceStack> build(String name) {
      return LiteralArgumentBuilder.<CommandSourceStack>literal(name)
         .executes(ctx -> {
            SkillManager.open(ctx.getSource().getPlayerOrException());
            return 1;
         })
         .then(
            Commands.literal("info")
               .requires(SkillCommand::isAdmin)
               .executes(ctx -> info(ctx, ctx.getSource().getPlayerOrException()))
               .then(Commands.argument("jugador", EntityArgument.player()).executes(ctx -> info(ctx, EntityArgument.getPlayer(ctx, "jugador"))))
         )
         .then(
            Commands.literal("puntos")
               .requires(SkillCommand::isAdmin)
               // Con la cantidad sola, para uno mismo: es lo que se usa al probar cosas en el mundo.
               .then(
                  Commands.argument("cantidad", IntegerArgumentType.integer(-1000, 1000))
                     .executes(ctx -> points(ctx, ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "cantidad")))
               )
               .then(
                  Commands.argument("jugador", EntityArgument.player())
                     .then(
                        Commands.argument("cantidad", IntegerArgumentType.integer(-1000, 1000))
                           .executes(ctx -> points(ctx, EntityArgument.getPlayer(ctx, "jugador"), IntegerArgumentType.getInteger(ctx, "cantidad")))
                     )
               )
         )
         .then(
            Commands.literal("reset")
               .requires(SkillCommand::isAdmin)
               .executes(ctx -> reset(ctx, ctx.getSource().getPlayerOrException()))
               .then(Commands.argument("jugador", EntityArgument.player()).executes(ctx -> reset(ctx, EntityArgument.getPlayer(ctx, "jugador"))))
         );
   }

   private static boolean isAdmin(CommandSourceStack source) {
      return source.hasPermission(Commands.LEVEL_GAMEMASTERS);
   }

   private static int info(CommandContext<CommandSourceStack> ctx, ServerPlayer player) {
      var trees = SkillManager.accessibleTrees(player);
      if (trees.isEmpty()) {
         ctx.getSource().sendFailure(Msg.t("warmod.skills.err.no_tree_for", player.getGameProfile().getName()));
         return 0;
      }

      SkillProgress progress = SkillStore.get(player.getUUID());
      int nodes = 0;
      for (SkillTree tree : trees) {
         nodes += progress.unlocked(tree.id()).size();
      }

      Map<String, Integer> totals = SkillManager.totals(player);
      int unlockedNodes = nodes;
      ctx.getSource().sendSuccess(
         () -> Msg.info(
            "warmod.skills.info",
            player.getGameProfile().getName(),
            trees.stream().map(SkillTree::title).collect(java.util.stream.Collectors.joining(", ")),
            SkillManager.availablePoints(player),
            unlockedNodes,
            progress.highestLevel(),
            progress.bonusPoints(),
            totals.isEmpty() ? "-" : totals.toString()
         ),
         false
      );
      return 1;
   }

   private static int points(CommandContext<CommandSourceStack> ctx, ServerPlayer player, int amount) {
      SkillManager.givePoints(player, amount);
      ctx.getSource().sendSuccess(
         () -> Msg.ok("warmod.skills.points_given", amount, player.getGameProfile().getName(), SkillManager.availablePoints(player)),
         true
      );
      return 1;
   }

   private static int reset(CommandContext<CommandSourceStack> ctx, ServerPlayer player) {
      SkillManager.resetTree(player);
      ctx.getSource().sendSuccess(() -> Msg.ok("warmod.skills.reset", player.getGameProfile().getName()), true);
      return 1;
   }
}
