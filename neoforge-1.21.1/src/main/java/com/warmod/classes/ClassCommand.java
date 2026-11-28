package com.warmod.classes;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.warmod.WarMod;
import com.warmod.i18n.Msg;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * {@code /clase} — ver la propia, y las operaciones de administración.
 *
 * <p>El orden de los argumentos es el de {@code /gamemode}: <b>primero la clase y el jugador
 * después, opcional</b>. Así {@code /clase set mago} se aplica a quien lo escribe, que es el 90 % de
 * las veces que se usa —probar una clase—, y de paso no hay ambigüedad que resolver: con el jugador
 * delante, Brigadier no puede saber si {@code /clase set mago} nombra a una clase o a un jugador
 * llamado «mago».
 *
 * <p>No hay forma de que un jugador normal se <i>cambie</i> la clase él solo, y es a propósito: la gracia
 * del sistema es que la elección pese. Todo pide nivel de gamemaster salvo {@code /clase elegir}, que solo
 * sirve a quien aún no tiene clase o, con el mod de personajes, a quien está creando un personaje.
 */
public final class ClassCommand {
   private ClassCommand() {
   }

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(build("clase"));
      dispatcher.register(build("class"));
   }

   private static LiteralArgumentBuilder<CommandSourceStack> build(String name) {
      return LiteralArgumentBuilder.<CommandSourceStack>literal(name)
         .executes(ClassCommand::executeMine)
         // La única rama sin nivel de admin: la usa la pantalla de FancyMenu, que no puede clicar en el
         // cofre de ClassMenu y en su lugar manda este comando. Solo sirve a quien aún no tiene clase, o
         // con el mod de personajes, a quien está creando un personaje.
         .then(
            Commands.literal("elegir")
               .then(
                  Commands.argument("clase", StringArgumentType.word())
                     .suggests(ClassCommand::suggestClasses)
                     .executes(ctx -> choose(ctx, ""))
                     // Lo que elige cada clase: el id del arma del guerrero, o las casillas de los
                     // hechizos del mago («3 5»). Un texto libre porque cada clase pide una cosa.
                     .then(
                        Commands.argument("eleccion", StringArgumentType.greedyString())
                           .executes(ctx -> choose(ctx, StringArgumentType.getString(ctx, "eleccion")))
                     )
               )
         )
         .then(Commands.literal("info").requires(ClassCommand::isAdmin).executes(ClassCommand::executeInfo))
         .then(Commands.literal("arma").requires(ClassCommand::isAdmin).executes(ClassCommand::executeWeapon))
         .then(
            Commands.literal("set")
               .requires(ClassCommand::isAdmin)
               .then(
                  Commands.argument("clase", StringArgumentType.word())
                     .suggests(ClassCommand::suggestClasses)
                     .executes(ctx -> set(ctx, self(ctx)))
                     .then(Commands.argument("jugador", EntityArgument.player()).executes(ctx -> set(ctx, target(ctx))))
               )
         )
         .then(
            Commands.literal("equipo")
               .requires(ClassCommand::isAdmin)
               .executes(ctx -> kit(ctx, self(ctx)))
               .then(Commands.argument("jugador", EntityArgument.player()).executes(ctx -> kit(ctx, target(ctx))))
         )
         .then(
            Commands.literal("reset")
               .requires(ClassCommand::isAdmin)
               .executes(ctx -> reset(ctx, self(ctx)))
               .then(Commands.argument("jugador", EntityArgument.player()).executes(ctx -> reset(ctx, target(ctx))))
         );
   }

   private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestClasses(
      CommandContext<CommandSourceStack> ctx, com.mojang.brigadier.suggestion.SuggestionsBuilder builder
   ) {
      for (PlayerClass playerClass : PlayerClass.values()) {
         builder.suggest(playerClass.id);
      }

      return builder.buildFuture();
   }

   private static boolean isAdmin(CommandSourceStack source) {
      return source.hasPermission(Commands.LEVEL_GAMEMASTERS);
   }

   /** Sin jugador explícito, el objetivo es quien escribe. Null desde la consola. */
   private static ServerPlayer self(CommandContext<CommandSourceStack> ctx) {
      return ctx.getSource().getPlayer();
   }

   private static ServerPlayer target(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
      return EntityArgument.getPlayer(ctx, "jugador");
   }

   private static int set(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
      CommandSourceStack source = ctx.getSource();

      // La clase se valida antes que el objetivo a propósito: si no, escribir mal el nombre de la
      // clase desde la consola se queja del jugador que falta y esconde el error de verdad.
      String wanted = StringArgumentType.getString(ctx, "clase");
      Optional<PlayerClass> playerClass = PlayerClass.byId(wanted);
      if (playerClass.isEmpty()) {
         source.sendFailure(Msg.err("warmod.class.unknown", wanted));
         return 0;
      }

      if (target == null) {
         source.sendFailure(Msg.err("warmod.class.err.console"));
         return 0;
      }

      PlayerClass chosen = playerClass.get();
      // Sin equipo inicial: cambiar de clase para probar algo no debería repartir otra armadura de
      // mago cada vez. Para eso está `/clase equipo`, que se pide aparte y cuando hace falta.
      ClassManager.assign(target, chosen, false);
      target.sendSystemMessage(Msg.ok("warmod.class.current", chosen.label()));
      source.sendSuccess(() -> Msg.ok("warmod.class.set", target.getGameProfile().getName(), chosen.label()), true);
      return 1;
   }

   /**
    * La elección del propio jugador, la misma que el botón de confirmar de {@link ClassMenu}.
    *
    * <p>Lo elegido se comprueba entero aquí y no en la pantalla: este comando lo puede escribir
    * cualquiera a mano. El guerrero tiene que nombrar una de sus armas y el mago tantas casillas
    * distintas de su lista como hechizos le tocan; si no, no se le asigna nada y se le dice qué falta.
    */
   private static int choose(CommandContext<CommandSourceStack> ctx, String choice) {
      CommandSourceStack source = ctx.getSource();
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(Msg.err("warmod.err.not_player"));
         return 0;
      }

      String wanted = StringArgumentType.getString(ctx, "clase");
      Optional<PlayerClass> playerClass = PlayerClass.byId(wanted);
      if (playerClass.isEmpty()) {
         source.sendFailure(Msg.err("warmod.class.unknown", wanted));
         return 0;
      }

      // Con el mod de personajes la clase se elige al crear el personaje: la elección se le pasa a él,
      // que sabe en qué hueco se estaba creando. Ahí el jugador ya tiene la clase del personaje que
      // está jugando, así que no se mira si «ya tiene clase».
      Optional<com.warmod.api.CharacterApi.ClassChoiceHandler> handler = com.warmod.api.CharacterApi.classChoiceHandler();
      if (handler.isEmpty()) {
         if (ClassStore.has(player.getUUID())) {
            source.sendFailure(Msg.err("warmod.class.err.already_chosen"));
            return 0;
         }

         if (!ClassManager.ownsClassMenu()) {
            source.sendFailure(Msg.err("warmod.class.err.not_here"));
            return 0;
         }
      }

      String weapon = null;
      java.util.List<String> spells = java.util.List.of();
      String[] parts = choice.trim().isEmpty() ? new String[0] : choice.trim().split("\\s+");
      switch (playerClass.get()) {
         case WARRIOR -> {
            java.util.List<String> weapons = ClassKits.choiceIds(PlayerClass.WARRIOR);
            if (!weapons.isEmpty()) {
               if (parts.length != 1 || !weapons.contains(parts[0])) {
                  source.sendFailure(Msg.err("warmod.class.err.pick_weapon"));
                  return 0;
               }

               weapon = parts[0];
            }
         }
         case MAGE -> {
            java.util.List<String> offer = ClassOffer.spells(player);
            int needed = ClassOffer.spellsToPick(offer);
            java.util.List<String> picked = new java.util.ArrayList<>();
            for (String part : parts) {
               int slot;
               try {
                  slot = Integer.parseInt(part);
               } catch (NumberFormatException e) {
                  slot = 0;
               }

               if (slot < 1 || slot > offer.size() || picked.contains(offer.get(slot - 1))) {
                  picked = null;
                  break;
               }

               picked.add(offer.get(slot - 1));
            }

            if (picked == null || picked.size() != needed) {
               source.sendFailure(Msg.err("warmod.class.err.pick_spells", needed));
               return 0;
            }

            spells = picked;
         }
         case ENGINEER -> {
         }
      }

      if (handler.isPresent()) {
         return handler.get().choose(player, playerClass.get().id, weapon, spells) ? 1 : 0;
      }

      // Si no se cierra, el barrido de ClassManager no lo nota y el cofre se queda abierto debajo.
      if (player.containerMenu instanceof ClassMenu) {
         player.closeContainer();
      }

      ClassManager.choose(player, playerClass.get(), weapon, spells);
      return 1;
   }

   /** Entrega el equipo inicial de la clase que ya se tenga. Se puede repetir; duplica a posta. */
   private static int kit(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
      CommandSourceStack source = ctx.getSource();
      if (target == null) {
         source.sendFailure(Msg.err("warmod.class.err.console"));
         return 0;
      }

      Optional<PlayerClass> playerClass = ClassStore.get(target.getUUID());
      if (playerClass.isEmpty()) {
         source.sendFailure(Msg.err("warmod.class.err.no_class", target.getGameProfile().getName()));
         return 0;
      }

      ClassKits.give(target, playerClass.get(), null);
      source.sendSuccess(() -> Msg.ok("warmod.class.kit", target.getGameProfile().getName(), playerClass.get().label()), true);
      return 1;
   }

   private static int reset(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
      CommandSourceStack source = ctx.getSource();
      if (target == null) {
         source.sendFailure(Msg.err("warmod.class.err.console"));
         return 0;
      }

      ClassManager.reset(target);
      source.sendSuccess(() -> Msg.ok("warmod.class.reset", target.getGameProfile().getName()), true);
      return 1;
   }

   private static int executeMine(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = context.getSource();
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(Msg.err("warmod.err.not_player"));
         return 0;
      }

      Optional<PlayerClass> playerClass = ClassStore.get(player.getUUID());
      if (playerClass.isEmpty()) {
         source.sendSuccess(() -> Msg.info("warmod.class.none"), false);
         return 0;
      }

      PlayerClass found = playerClass.get();
      source.sendSuccess(() -> Msg.info("warmod.class.current", found.label()), false);
      source.sendSuccess(
         () -> Component.literal(
            Msg.raw("warmod.ui.class_cmd.1") + (int)(found.maxHealth / 2.0) + Msg.raw("warmod.ui.class_cmd.2") + (int)found.maxMana
               + (found.meleeMultiplier == 1.0 ? "" : Msg.raw("warmod.ui.class_cmd.3") + found.meleeMultiplier)
         ),
         false
      );
      return 1;
   }

   /**
    * De cuántos hechizos sale el sorteo del tomo del mago. Se enseña aquí porque el filtro —comunes a
    * nivel 1— depende de la config de hechizos del servidor, y un sorteo vacío no se nota de otra forma.
    */
   private static String starterSpells() {
      int wanted = com.warmod.WarMod.config == null ? 0 : com.warmod.WarMod.config.mageStartingSpells;
      if (!com.warmod.WarMod.ironsSpellbooksLoaded) {
         return Msg.raw("warmod.ui.class_cmd.4");
      }

      if (wanted <= 0) {
         return Msg.raw("warmod.ui.class_cmd.5");
      }

      try {
         return wanted + Msg.raw("warmod.ui.class_cmd.6") + com.warmod.compat.SpellbookCompat.starterPoolSize() + Msg.raw("warmod.ui.class_cmd.7");
      } catch (Throwable t) {
         return Msg.raw("warmod.ui.class_cmd.8");
      }
   }

   /**
    * Qué categoría de Epic Fight tiene el arma que llevas en la mano, y si con ella se entra en modo
    * de combate.
    *
    * <p>Un arma sin categoría no entra en combate <i>y</i> no cuesta stamina, y desde dentro del juego
    * las dos cosas parecen fallos distintos. Con esto se ve la causa de las dos de un vistazo, en vez
    * de ir probando armas a ciegas.
    */
   private static int executeWeapon(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
      CommandSourceStack source = ctx.getSource();
      ServerPlayer player = source.getPlayerOrException();
      ItemStack held = player.getMainHandItem();

      if (held.isEmpty()) {
         source.sendSuccess(() -> Component.literal(Msg.raw("warmod.ui.class_cmd.9")), false);
         return 1;
      }

      String id = String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()));
      if (!WarMod.epicFightLoaded) {
         source.sendSuccess(() -> Component.literal("§8" + id + Msg.raw("warmod.ui.class_cmd.10")), false);
         return 1;
      }

      String category;
      try {
         category = com.warmod.compat.EpicFightCompat.weaponCategoryOf(held);
      } catch (Throwable t) {
         source.sendFailure(Component.literal(Msg.raw("warmod.ui.class_cmd.11") + t));
         return 0;
      }

      if (category == null) {
         source.sendSuccess(
            () -> Component.literal("§8" + id + Msg.raw("warmod.ui.class_cmd.12")),
            false
         );
         try {
            String detalle = com.warmod.compat.EpicFightCompat.diagnose(held);
            source.sendSuccess(() -> Component.literal("§8  " + detalle), false);
         } catch (Throwable ignored) {
         }
         return 1;
      }

      boolean battle = WarMod.config.epicFightBattleModeCategories.contains(category);
      Double cost = WarMod.config.epicFightWeaponStaminaCosts.get(category);
      String linea = "§8" + id + Msg.raw("warmod.ui.class_cmd.13") + category
         + Msg.raw("warmod.ui.class_cmd.14") + (battle ? Msg.raw("warmod.ui.class_cmd.15") : Msg.raw("warmod.ui.class_cmd.16"))
         + Msg.raw("warmod.ui.class_cmd.17") + (cost == null ? "0" : cost);
      source.sendSuccess(() -> Component.literal(linea), false);
      try {
         String detalle = com.warmod.compat.EpicFightCompat.diagnose(held);
         source.sendSuccess(() -> Component.literal("§8  " + detalle), false);
         WarMod.LOGGER.info("/clase arma {}: {} | {}", id, linea, detalle);
      } catch (Throwable t) {
         WarMod.LOGGER.warn("/clase arma: no se pudo diagnosticar {}", id, t);
      }
      return 1;
   }

   /** Qué ha detectado el mod. Sirve para comprobar de un vistazo que un addon nuevo ha entrado. */
   private static int executeInfo(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = context.getSource();
      source.sendSuccess(
         () -> Component.literal(
            CreateFamily.isEmpty()
               ? Msg.raw("warmod.ui.class_cmd.18")
               : Msg.raw("warmod.ui.class_cmd.19") + CreateFamily.sorted()
         ),
         false
      );

      for (PlayerClass playerClass : PlayerClass.values()) {
         source.sendSuccess(() -> Component.literal("§8" + playerClass.label() + "§8: " + ClassRules.summary(playerClass)), false);
      }

      // Lo que además de ingeniero pide un árbol: mod entero por config, o suelto por etiqueta.
      for (PlayerClass tree : TreeGates.trees()) {
         source.sendSuccess(
            () -> Component.literal(Msg.raw("warmod.ui.class_cmd.20") + tree.label() + "§8: " + TreeGates.summary(tree)), false);
      }

      source.sendSuccess(() -> Component.literal(Msg.raw("warmod.ui.class_cmd.21") + starterSpells()), false);
      // Igual que los de clase: una etiqueta que no resuelve no da error, solo deja de aplicarse.
      source.sendSuccess(
         () -> Component.literal(Msg.raw("warmod.ui.class_cmd.22") + ClassRules.cosmeticArmourCount() + Msg.raw("warmod.ui.class_cmd.23")),
         false
      );
      return 1;
   }
}
