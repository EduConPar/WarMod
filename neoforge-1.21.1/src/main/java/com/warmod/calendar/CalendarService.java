package com.warmod.calendar;

import com.warmod.WarMod;
import com.warmod.compat.SereneSeasonsCompat;
import java.time.LocalDate;
import net.minecraft.server.level.ServerLevel;

/**
 * Resuelve la fecha del día in-game actual.
 *
 * <p>La fecha va <b>uno a uno con los días del mundo</b> y sale de {@link CalendarDays}: cada día
 * in-game es un día de calendario, con los meses de su longitud real y los años bisiestos donde
 * tocan. Ya no se deriva del ciclo de estaciones, porque atarla a él obligaba a que los doce meses
 * durasen lo mismo.
 *
 * <p>De Serene Seasons se sigue leyendo la <b>subestación</b>, que es lo que da el nombre de la fase
 * (Inicios/Mediados/Finales) y lo que alimenta el blend de colores. Nada de eso se toca: el ciclo, el
 * desplazamiento de {@code SeasonShift} y el blend siguen exactamente como estaban.
 */
public final class CalendarService {
   private static boolean compatBroken = false;

   private CalendarService() {
   }

   public static FullDate get(ServerLevel anyLevel) {
      ServerLevel level = anyLevel.getServer().overworld();
      long totalDay = level.getDayTime() / 24000L;
      LocalDate date = CalendarDays.dateFor(totalDay);

      int subSeasonIndex = subSeasonFromMonth(date.getMonthValue());
      int cycleDay = 0;
      int cycleLengthDays = 0;
      int cycleTicks = 0;
      boolean fromSereneSeasons = false;
      if (WarMod.sereneSeasonsLoaded && !compatBroken) {
         try {
            SereneSeasonsCompat.CyclePosition pos = SereneSeasonsCompat.cyclePosition(level);
            subSeasonIndex = pos.subSeasonIndex();
            cycleDay = pos.cycleDay();
            cycleLengthDays = pos.cycleLengthDays();
            cycleTicks = pos.cycleTicks();
            fromSereneSeasons = true;
         } catch (Throwable t) {
            compatBroken = true;
            WarMod.LOGGER.error("No se pudo leer el ciclo de Serene Seasons; la fecha sigue, la fase se deduce del mes.", t);
         }
      }

      CalendarInfo info = new CalendarInfo(
         date.getMonthValue(),
         date.getDayOfMonth(),
         date.lengthOfMonth(),
         date.getDayOfYear(),
         date.lengthOfYear(),
         subSeasonIndex,
         cycleDay,
         cycleLengthDays,
         cycleTicks
      );
      return new FullDate(info, date.getYear(), totalDay, fromSereneSeasons);
   }

   /**
    * Fase de la estación deducida del mes, para cuando Serene Seasons no está. Mantiene la
    * correspondencia de siempre: marzo es la subestación 0, Inicios de Primavera.
    */
   private static int subSeasonFromMonth(int monthNumber) {
      return (monthNumber + 9) % 12;
   }

   public record FullDate(CalendarInfo info, int year, long totalWorldDay, boolean fromSereneSeasons) {
   }
}
