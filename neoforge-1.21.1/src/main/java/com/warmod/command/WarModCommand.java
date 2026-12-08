package com.warmod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.warmod.WarMod;
import com.warmod.config.WarModConfig;
import com.warmod.i18n.Msg;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.loading.FMLPaths;

/**
 * {@code /warmod recargar} — vuelve a leer {@code config/warmod.json} sin reiniciar el servidor.
 *
 * <p>Casi todo lo lee el mod cada vez que lo usa, así que basta con cambiar el objeto de config. Lo
 * poco que se calcula al arrancar —la gracia de naciones, Epic Fight, la familia de Create, los
 * árboles del ingeniero, el idioma— se vuelve a aplicar aquí. Las opciones {@code enable…} no: encienden
 * o apagan sistemas enteros en el arranque del mod, así que si cambia alguna se avisa de que hace falta
 * reiniciar.
 */
public final class WarModCommand {
   private WarModCommand() {
   }

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         Commands.literal("warmod")
            .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
            .then(Commands.literal("recargar").executes(WarModCommand::reload))
            .then(Commands.literal("reload").executes(WarModCommand::reload))
      );
   }

   private static int reload(CommandContext<CommandSourceStack> ctx) {
      CommandSourceStack source = ctx.getSource();
      WarModConfig before = WarMod.config;
      WarModConfig after;
      try {
         after = WarModConfig.load(FMLPaths.CONFIGDIR.get());
      } catch (Exception e) {
         // Un JSON mal escrito no puede dejar el servidor sin config: se queda la que había.
         WarMod.LOGGER.error("No se pudo recargar config/warmod.json", e);
         source.sendFailure(Component.literal(Msg.raw("warmod.ui.warmod_cmd.1") + e.getMessage()));
         return 0;
      }

      WarMod.config = after;
      List<String> problems = new ArrayList<>();
      run(problems, "gracia de naciones", () -> com.warmod.protection.NationGrace.configure(after.nationWarGraceDays, after.nationStarterProtectionDays));
      run(problems, "protección de territorio", () -> com.warmod.protection.Protection.configure(after.territoryProtection));
      run(problems, "idioma", () -> Msg.init(after.language()));
      if (WarMod.epicFightLoaded) {
         run(problems, "Epic Fight", () -> {
            com.warmod.compat.EpicFightCompat.onServerStarted(after.epicFightWeaponStaminaCosts);
            com.warmod.compat.EpicFightCompat.applyGameRules(source.getServer(), after.epicFightGameRules);
         });
      }

      if (before.enableClasses && after.enableClasses) {
         run(problems, "clases", () -> com.warmod.classes.ClassManager.applyConfig(after.engineerCraftNamespaces));
      }

      List<String> restart = changedSwitches(before, after);
      source.sendSuccess(() -> Component.literal(Msg.raw("warmod.ui.warmod_cmd.2")), true);
      if (!restart.isEmpty()) {
         source.sendSuccess(() -> Component.literal(Msg.raw("warmod.ui.warmod_cmd.3") + String.join(", ", restart)), false);
      }

      if (!problems.isEmpty()) {
         source.sendFailure(Component.literal(Msg.raw("warmod.ui.warmod_cmd.4") + String.join(", ", problems) + Msg.raw("warmod.ui.warmod_cmd.5")));
      }

      return 1;
   }

   private static void run(List<String> problems, String what, Runnable step) {
      try {
         step.run();
      } catch (Throwable t) {
         WarMod.LOGGER.error("Al recargar la config: falló {}", what, t);
         problems.add(what);
      }
   }

   /** Las opciones {@code enable…} que han cambiado: esas solo cuentan al arrancar. */
   private static List<String> changedSwitches(WarModConfig before, WarModConfig after) {
      List<String> out = new ArrayList<>();
      for (Field field : WarModConfig.class.getDeclaredFields()) {
         if (field.getName().startsWith("enable") && field.getType() == boolean.class && !Modifier.isStatic(field.getModifiers())) {
            try {
               field.setAccessible(true);
               if (!Objects.equals(field.get(before), field.get(after))) {
                  out.add(field.getName());
               }
            } catch (IllegalAccessException e) {
               // No debería pasar con setAccessible; si pasa, se pierde solo el aviso.
            }
         }
      }

      return out;
   }
}
