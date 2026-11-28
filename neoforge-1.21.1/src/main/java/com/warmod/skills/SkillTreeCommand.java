package com.warmod.skills;

import com.warmod.i18n.Msg;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;

/**
 * {@code /arbol} — editar los árboles de habilidades desde el juego.
 *
 * <p>Cada cambio entra al momento: se comprueba que el árbol sigue siendo válido, se les manda a los
 * jugadores que lo tengan abierto y se ve al instante. Lo que no hace es tocar el disco hasta
 * {@code /arbol guardar}, que escribe el datapack del mundo; hasta entonces todo vive en memoria y
 * {@code /arbol descartar} lo deshace.
 *
 * <p>Para mover las cosas de sitio no hace falta el comando: en la pantalla del árbol hay un modo de
 * edición en el que se arrastran con el ratón.
 */
public final class SkillTreeCommand {
   private static final SuggestionProvider<CommandSourceStack> TREES = (context, builder) ->
      SharedSuggestionProvider.suggest(SkillTrees.all().keySet(), builder);
   private static final SuggestionProvider<CommandSourceStack> NODES = (context, builder) -> nodes(context, builder);
   private static final SuggestionProvider<CommandSourceStack> STATS = (context, builder) ->
      SharedSuggestionProvider.suggest(
         Arrays.stream(SkillStat.values()).map(stat -> stat == SkillStat.SPELL_POWER ? "poder:fire" : stat.key).toList(), builder
      );

   private SkillTreeCommand() {
   }

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(build("arbol"));
      dispatcher.register(build("tree"));
   }

   private static LiteralArgumentBuilder<CommandSourceStack> build(String name) {
      return Commands.literal(name)
         .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
         .then(Commands.literal("listar").then(tree().executes(SkillTreeCommand::list)))
         .then(Commands.literal("guardar").executes(SkillTreeCommand::save))
         .then(Commands.literal("descartar").executes(SkillTreeCommand::discard))
         .then(
            Commands.literal("mover")
               .then(tree().then(node().then(
                  Commands.argument("x", DoubleArgumentType.doubleArg(-100, 100))
                     .then(Commands.argument("y", DoubleArgumentType.doubleArg(-100, 100)).executes(SkillTreeCommand::move))
               )))
         )
         .then(
            Commands.literal("punto")
               .then(tree().then(
                  Commands.argument("id", StringArgumentType.word()).then(node("padre").then(
                     Commands.argument("estadistica", StringArgumentType.word()).suggests(STATS).then(
                        Commands.argument("cantidad", IntegerArgumentType.integer(-20, 20)).executes(SkillTreeCommand::addStat)
                     )
                  ))
               ))
         )
         .then(
            Commands.literal("habilidad")
               .then(tree().then(
                  Commands.argument("id", StringArgumentType.word()).then(node("padre").then(
                     Commands.argument("epicfight", net.minecraft.commands.arguments.ResourceLocationArgument.id()).then(
                        Commands.argument("nombre", StringArgumentType.greedyString()).executes(SkillTreeCommand::addSkill)
                     )
                  ))
               ))
         )
         .then(Commands.literal("borrar").then(tree().then(node().executes(SkillTreeCommand::remove))))
         .then(
            Commands.literal("requiere")
               .then(tree().then(node().then(
                  Commands.argument("padres", StringArgumentType.greedyString()).executes(SkillTreeCommand::requires)
               )))
         )
         .then(
            Commands.literal("stat")
               .then(tree().then(node().then(
                  Commands.argument("estadistica", StringArgumentType.word()).suggests(STATS).then(
                     Commands.argument("cantidad", IntegerArgumentType.integer(-20, 20)).executes(SkillTreeCommand::setStat)
                  )
               )))
         )
         .then(
            Commands.literal("coste")
               .then(tree().then(node().then(
                  Commands.argument("puntos", IntegerArgumentType.integer(0, 10)).executes(ctx -> number(ctx, "cost", "puntos"))
               )))
         )
         .then(
            Commands.literal("exclusivo")
               .then(tree().then(node().then(
                  Commands.argument("grupo", StringArgumentType.word()).executes(ctx -> string(ctx, "exclusive", "grupo"))
               )))
         )
         .then(
            Commands.literal("nombre")
               .then(tree().then(node().then(
                  Commands.argument("texto", StringArgumentType.greedyString()).executes(ctx -> string(ctx, "title", "texto"))
               )))
         )
         .then(
            Commands.literal("descripcion")
               .then(tree().then(node().then(
                  Commands.argument("texto", StringArgumentType.greedyString()).executes(ctx -> string(ctx, "description", "texto"))
               )))
         )
         .then(
            Commands.literal("icono")
               .then(tree().then(node().then(
                  Commands.argument("objeto", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                     .executes(ctx -> string(ctx, "icon", "objeto"))
               )))
         )
         .then(
            Commands.literal("forma")
               .then(tree().then(node().then(
                  Commands.argument("forma", StringArgumentType.word())
                     .suggests((context, builder) -> SharedSuggestionProvider.suggest(List.of("auto", "square", "circle"), builder))
                     .executes(ctx -> string(ctx, "shape", "forma"))
               )))
         );
   }

   private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> tree() {
      return Commands.argument("arbol", StringArgumentType.word()).suggests(TREES);
   }

   private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> node() {
      return node("nodo");
   }

   private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> node(String name) {
      return Commands.argument(name, StringArgumentType.word()).suggests(NODES);
   }

   /** Sugiere las habilidades del árbol que ya se ha escrito en el comando. */
   private static CompletableFuture<Suggestions> nodes(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
      try {
         SkillTree tree = SkillTrees.all().get(StringArgumentType.getString(context, "arbol"));
         if (tree != null) {
            return SharedSuggestionProvider.suggest(tree.nodes().keySet(), builder);
         }
      } catch (IllegalArgumentException ignored) {
         // Todavía no ha escrito el árbol; sin sugerencias y ya está.
      }

      return builder.buildFuture();
   }

   // --- operaciones --------------------------------------------------------------------------------

   private static int run(CommandContext<CommandSourceStack> context, Runnable change, String message) {
      try {
         change.run();
      } catch (SkillTreeEditor.EditException e) {
         context.getSource().sendFailure(Component.literal(e.getMessage()).withStyle(ChatFormatting.RED));
         return 0;
      }

      SkillManager.refreshAll(context.getSource().getServer());
      context.getSource().sendSuccess(() -> Component.literal(message).withStyle(ChatFormatting.GREEN), false);
      return 1;
   }

   private static int move(CommandContext<CommandSourceStack> context) {
      String tree = StringArgumentType.getString(context, "arbol");
      String node = StringArgumentType.getString(context, "nodo");
      double x = DoubleArgumentType.getDouble(context, "x");
      double y = DoubleArgumentType.getDouble(context, "y");
      return run(context, () -> SkillTreeEditor.move(tree, node, x, y), node + Msg.raw("warmod.ui.skilltree_cmd.1") + x + ", " + y);
   }

   private static int addStat(CommandContext<CommandSourceStack> context) {
      String tree = StringArgumentType.getString(context, "arbol");
      String id = StringArgumentType.getString(context, "id");
      String parent = StringArgumentType.getString(context, "padre");
      String stat = StringArgumentType.getString(context, "estadistica");
      int amount = IntegerArgumentType.getInteger(context, "cantidad");
      return run(
         context,
         () -> SkillTreeEditor.addStat(tree, id, parent, stat, amount),
         Msg.raw("warmod.ui.skilltree_cmd.2") + SkillTreeEditor.statTitle(stat, amount) + " (" + id + Msg.raw("warmod.ui.skilltree_cmd.3") + parent
      );
   }

   private static int addSkill(CommandContext<CommandSourceStack> context) {
      String tree = StringArgumentType.getString(context, "arbol");
      String id = StringArgumentType.getString(context, "id");
      String parent = StringArgumentType.getString(context, "padre");
      String skill = net.minecraft.commands.arguments.ResourceLocationArgument.getId(context, "epicfight").toString();
      String title = StringArgumentType.getString(context, "nombre");
      return run(
         context,
         () -> SkillTreeEditor.addSkill(tree, id, parent, skill, title),
         Msg.raw("warmod.ui.skilltree_cmd.4") + title + " (" + id + Msg.raw("warmod.ui.skilltree_cmd.3") + parent
      );
   }

   private static int remove(CommandContext<CommandSourceStack> context) {
      String tree = StringArgumentType.getString(context, "arbol");
      String node = StringArgumentType.getString(context, "nodo");
      return run(context, () -> SkillTreeEditor.remove(tree, node), Msg.raw("warmod.ui.skilltree_cmd.5") + node);
   }

   private static int requires(CommandContext<CommandSourceStack> context) {
      String tree = StringArgumentType.getString(context, "arbol");
      String node = StringArgumentType.getString(context, "nodo");
      List<String> parents = Arrays.stream(StringArgumentType.getString(context, "padres").split("[ ,]+"))
         .filter(part -> !part.isBlank())
         .toList();
      return run(context, () -> SkillTreeEditor.setRequires(tree, node, parents), node + Msg.raw("warmod.ui.skilltree_cmd.6") + String.join(", ", parents));
   }

   private static int setStat(CommandContext<CommandSourceStack> context) {
      String tree = StringArgumentType.getString(context, "arbol");
      String node = StringArgumentType.getString(context, "nodo");
      String stat = StringArgumentType.getString(context, "estadistica");
      int amount = IntegerArgumentType.getInteger(context, "cantidad");
      return run(
         context,
         () -> SkillTreeEditor.setStat(tree, node, stat, amount),
         amount == 0 ? node + Msg.raw("warmod.ui.skilltree_cmd.7") + stat : node + Msg.raw("warmod.ui.skilltree_cmd.8") + SkillTreeEditor.statTitle(stat, amount)
      );
   }

   private static int number(CommandContext<CommandSourceStack> context, String field, String argument) {
      String tree = StringArgumentType.getString(context, "arbol");
      String node = StringArgumentType.getString(context, "nodo");
      int value = IntegerArgumentType.getInteger(context, argument);
      return run(context, () -> SkillTreeEditor.setNumber(tree, node, field, value), node + ": " + field + " = " + value);
   }

   private static int string(CommandContext<CommandSourceStack> context, String field, String argument) {
      String tree = StringArgumentType.getString(context, "arbol");
      String node = StringArgumentType.getString(context, "nodo");
      String value = field.equals("icon")
         ? net.minecraft.commands.arguments.ResourceLocationArgument.getId(context, argument).toString()
         : StringArgumentType.getString(context, argument);
      return run(context, () -> SkillTreeEditor.setString(tree, node, field, value), node + ": " + field + " = " + value);
   }

   private static int list(CommandContext<CommandSourceStack> context) {
      SkillTree tree = SkillTrees.all().get(StringArgumentType.getString(context, "arbol"));
      if (tree == null) {
         context.getSource().sendFailure(Component.literal(Msg.raw("warmod.ui.skilltree_cmd.9")).withStyle(ChatFormatting.RED));
         return 0;
      }

      context.getSource().sendSuccess(
         () -> Component.literal(tree.title() + " — " + tree.nodes().size() + Msg.raw("warmod.ui.skilltree_cmd.10")).withStyle(ChatFormatting.GOLD), false
      );
      for (SkillNode node : tree.nodes().values()) {
         String line = "§7" + node.id() + " §f" + node.title() + " §8(" + node.x() + ", " + node.y() + ")"
            + (node.requires().isEmpty() ? Msg.raw("warmod.ui.skilltree_cmd.11") : " §8← " + String.join(", ", node.requires()))
            + (node.epicFightSkill() == null ? "" : " §8· " + node.epicFightSkill())
            + (node.stats().isEmpty() ? "" : " §8· " + node.stats());
         context.getSource().sendSuccess(() -> Component.literal(line), false);
      }

      return tree.nodes().size();
   }

   private static int save(CommandContext<CommandSourceStack> context) {
      int written = SkillTreeEditor.save(context.getSource().getServer());
      if (written < 0) {
         context.getSource().sendFailure(Component.literal(Msg.raw("warmod.ui.skilltree_cmd.12")).withStyle(ChatFormatting.RED));
         return 0;
      }

      context.getSource().sendSuccess(
         () -> Component.literal(written + Msg.raw("warmod.ui.skilltree_cmd.13") + SkillTreeEditor.PACK_ID + ")")
            .withStyle(ChatFormatting.GREEN),
         true
      );
      return written;
   }

   private static int discard(CommandContext<CommandSourceStack> context) {
      SkillTreeEditor.discard(context.getSource().getServer());
      context.getSource().sendSuccess(() -> Component.literal(Msg.raw("warmod.ui.skilltree_cmd.14")).withStyle(ChatFormatting.YELLOW), true);
      return 1;
   }
}
