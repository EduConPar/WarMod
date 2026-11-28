package com.warmod.calendar;

import com.warmod.WarMod;
import net.minecraft.server.MinecraftServer;

public final class CalendarApi {
   private CalendarApi() {
   }

   public static String currentDateString() {
      MinecraftServer server = WarMod.currentServer;
      if (server != null && WarMod.config != null && WarMod.config.enableCalendar) {
         CalendarService.FullDate date = CalendarService.get(server.overworld());
         return date.info().dateString(date.year());
      } else {
         return null;
      }
   }
}
