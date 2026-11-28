package com.warmod.calendar;

import com.warmod.i18n.Msg;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.warmod.WarMod;
import com.warmod.compat.SereneSeasonsCompat;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;

public final class CalendarCommand {
   private static final String[] SEASON_ICONS = new String[]{"\ud83c\udf38", "☀", "\ud83c\udf42", "❄"};

   private CalendarCommand() {
   }

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(build("fecha", false));
      dispatcher.register(build("calendario", true));
   }

   private static LiteralArgumentBuilder<CommandSourceStack> build(String name, boolean detailed) {
      Command<CommandSourceStack> executor = detailed ? CalendarCommand::executeDetailed : CalendarCommand::executeShort;
      return LiteralArgumentBuilder.<CommandSourceStack>literal(name)
         .executes(executor)
         .then(
            Commands.literal("set")
               .requires(s -> s.hasPermission(Commands.LEVEL_GAMEMASTERS))
               .then(
                  Commands.argument("dia", IntegerArgumentType.integer(1, 512))
                     .then(
                        Commands.argument("mes", IntegerArgumentType.integer(1, 12))
                           .then(Commands.argument("año", IntegerArgumentType.integer(1)).executes(CalendarCommand::executeSet))
                     )
               )
         );
   }

   private static int executeShort(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      CalendarService.FullDate date = CalendarService.get(source.getLevel());
      source.sendSuccess(() -> Component.literal("§6\ud83d\udcc5 " + date.info().dateString(date.year())), false);
      return 1;
   }

   private static int executeDetailed(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      CalendarService.FullDate date = CalendarService.get(source.getLevel());
      CalendarInfo info = date.info();
      String icon = SEASON_ICONS[info.subSeasonIndex() / 3];
      source.sendSuccess(
         () -> Component.literal(
            String.format(
               Msg.raw("warmod.ui.calendar_cmd.1"),
               info.dateString(date.year()),
               info.dayOfYear(),
               info.yearLengthDays(),
               info.leapYear() ? Msg.raw("warmod.ui.calendar_cmd.2") : ""
            )
         ),
         false
      );
      source.sendSuccess(
         () -> Component.literal(
            String.format(
               Msg.raw("warmod.ui.calendar_cmd.3"),
               icon,
               info.monthName(),
               info.subSeasonName(),
               info.dayOfMonth(),
               info.monthLengthDays(),
               info.seasonName()
            )
         ),
         false
      );
      source.sendSuccess(
         () -> Component.literal(String.format(Msg.raw("warmod.ui.calendar_cmd.4"), info.cycleDay(), info.cycleLengthDays())), false
      );
      source.sendSuccess(() -> Component.literal(String.format(Msg.raw("warmod.ui.calendar_cmd.5"), date.totalWorldDay())), false);
      if (!date.fromSereneSeasons()) {
         source.sendSuccess(() -> Component.literal(Msg.raw("warmod.ui.calendar_cmd.6")), false);
      }

      return 1;
   }

   private static int executeSet(CommandContext<CommandSourceStack> context) {
      CommandSourceStack source = (CommandSourceStack)context.getSource();
      int day = IntegerArgumentType.getInteger(context, "dia");
      int month = IntegerArgumentType.getInteger(context, "mes");
      int year = IntegerArgumentType.getInteger(context, "año");
      ServerLevel level = source.getLevel().getServer().overworld();

      java.time.LocalDate target;
      try {
         target = java.time.LocalDate.of(year, month, day);
      } catch (java.time.DateTimeException e) {
         int length = java.time.YearMonth.of(year, month).lengthOfMonth();
         source.sendFailure(Component.literal(String.format(Msg.raw("warmod.ui.calendar_cmd.7"), length, length)));
         return 0;
      }

      CalendarDays.setDate(level.getDayTime() / 24000L, target);

      // La fecha ha saltado, así que la estación salta con ella en vez de quedarse donde estaba.
      if (WarMod.sereneSeasonsLoaded) {
         try {
            SereneSeasonsCompat.alignCycleNow(level, target);
         } catch (Throwable t) {
            WarMod.LOGGER.error("Fecha cambiada, pero no se pudo mover el ciclo de Serene Seasons con ella.", t);
         }
      }

      {
         CalendarService.FullDate date = CalendarService.get(level);
         source.sendSuccess(
            () -> Component.literal(
               String.format(
                  Msg.raw("warmod.ui.calendar_cmd.8"),
                  date.info().dateString(date.year()),
                  date.info().monthName(),
                  date.info().subSeasonName()
               )
            ),
            true
         );
         return 1;
      }
   }
}
