package com.warmod.client;

import com.warmod.i18n.Msg;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.warmod.WarMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * {@code /rueda} — mueve y redimensiona el medidor de stamina sin salir del juego.
 *
 * <p>Existe porque colocar un HUD a ojo editando un JSON es insufrible: cada píxel de ajuste costaría
 * cerrar el juego, tocar el fichero y volver a entrar. Esto lo cambia en caliente y lo guarda, así que
 * se ve el resultado al momento y sobrevive al reinicio.
 *
 * <p>Es un <b>comando de cliente</b>: no viaja al servidor y cada jugador coloca la suya donde le
 * apetezca. No hace falta ser operador.
 */
public final class StaminaWheelCommand {
   private StaminaWheelCommand() {
   }

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         Commands.literal("rueda")
            .executes(StaminaWheelCommand::show)
            .then(
               Commands.literal("pos")
                  .then(
                     Commands.argument("x", IntegerArgumentType.integer(-1000, 1000))
                        .then(
                           Commands.argument("y", IntegerArgumentType.integer(-1000, 1000))
                              .executes(context -> {
                                 WarMod.config.staminaWheelOffsetX = IntegerArgumentType.getInteger(context, "x");
                                 WarMod.config.staminaWheelOffsetY = IntegerArgumentType.getInteger(context, "y");
                                 return saveAndShow(context);
                              })
                        )
                  )
            )
            .then(
               Commands.literal("tamano")
                  .then(
                     Commands.argument("radio", IntegerArgumentType.integer(4, 100))
                        .then(
                           Commands.argument("grosor", IntegerArgumentType.integer(1, 40))
                              .executes(context -> {
                                 WarMod.config.staminaWheelRadius = IntegerArgumentType.getInteger(context, "radio");
                                 WarMod.config.staminaWheelThickness = IntegerArgumentType.getInteger(context, "grosor");
                                 return saveAndShow(context);
                              })
                        )
                  )
            )
            .then(
               Commands.literal("on").executes(context -> {
                  WarMod.config.staminaWheel = true;
                  return saveAndShow(context);
               })
            )
            .then(
               Commands.literal("off").executes(context -> {
                  WarMod.config.staminaWheel = false;
                  return saveAndShow(context);
               })
            )
      );
   }

   private static int saveAndShow(CommandContext<CommandSourceStack> context) {
      WarMod.config.saveInPlace();
      return show(context);
   }

   private static int show(CommandContext<CommandSourceStack> context) {
      var config = WarMod.config;
      context.getSource()
         .sendSuccess(
            () -> Component.literal(
               (config.staminaWheel ? Msg.raw("warmod.ui.stamina_wheel.1") : Msg.raw("warmod.ui.stamina_wheel.2"))
                  + Msg.raw("warmod.ui.stamina_wheel.3") + config.staminaWheelOffsetX + " " + config.staminaWheelOffsetY
                  + Msg.raw("warmod.ui.stamina_wheel.4") + config.staminaWheelRadius
                  + Msg.raw("warmod.ui.stamina_wheel.5") + config.staminaWheelThickness
                  + Msg.raw("warmod.ui.stamina_wheel.6") + (config.staminaWheelRadius - config.staminaWheelThickness)
            ),
            false
         );
      context.getSource().sendSuccess(() -> Component.literal(Msg.raw("warmod.ui.stamina_wheel.7")
                  + Msg.raw("warmod.ui.stamina_wheel.8")), false);
      return 1;
   }
}
