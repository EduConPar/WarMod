package com.warmod.calendar;

import com.warmod.WarMod;
import com.warmod.i18n.Msg;
import java.util.HashMap;
import java.util.IllegalFormatException;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

public final class CalendarAnnouncer {
   private static final Map<Level, Long> lastDay = new HashMap<>();
   private static final Map<Level, Integer> lastYear = new HashMap<>();

   private CalendarAnnouncer() {
   }

   public static void tick(ServerLevel level) {
      if (level.dimension() == Level.OVERWORLD) {
         CalendarService.FullDate date = null;
         if (WarMod.sereneSeasonsLoaded) {
            date = CalendarService.get(level);
            Integer previousYear = lastYear.put(level, date.year());
            if (previousYear != null && date.year() > previousYear) {
               broadcast(level, newYearMessage(date.year()));
            }
         }

         long day = level.getDayTime() / 24000L;
         Long previous = lastDay.put(level, day);
         if (previous != null && previous != day && WarMod.config.announceNewDay) {
            if (date == null) {
               date = CalendarService.get(level);
            }

            String message;
            try {
               message = String.format(WarMod.config.msgNewDay, date.info().dateString(date.year()), date.info().monthName(), date.info().subSeasonName());
            } catch (IllegalFormatException e) {
               message = "§6\ud83d\udcc5 " + date.info().dateString(date.year());
            }

            broadcast(level, message);
         }
      }
   }

   private static String newYearMessage(int year) {
      String custom = WarMod.config.msgNewYear;
      if (custom != null && !custom.isBlank()) {
         try {
            return String.format(custom, year);
         } catch (IllegalFormatException e) {
            WarMod.LOGGER.warn("msgNewYear in warmod.json is not a valid format, using the default text");
         }
      }

      return Msg.raw("warmod.calendar.new_year", year);
   }

   private static void broadcast(ServerLevel level, String message) {
      Component text = Component.literal(message);

      for (ServerPlayer player : level.players()) {
         player.sendSystemMessage(text, false);
      }
   }
}
