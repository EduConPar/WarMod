package com.warmod.compat;

import com.warmod.compat.season.SeasonShift;
import net.minecraft.server.level.ServerLevel;
import sereneseasons.api.season.ISeasonState;
import sereneseasons.api.season.SeasonHelper;
import sereneseasons.api.season.Season.SubSeason;
import sereneseasons.season.SeasonHandler;
import sereneseasons.season.SeasonSavedData;

public final class SereneSeasonsCompat {
   private SereneSeasonsCompat() {
   }

   /**
    * Dónde está el ciclo de estaciones ahora mismo, sin interpretar.
    *
    * @param subSeasonIndex  subestación de Serene Seasons, 0 = Inicios de Primavera. Es lo que
    *                        decide el mes, igual que siempre: subestación 0 = marzo.
    * @param monthProgress   avance dentro de esa subestación, de 0 (inclusive) a 1 (exclusive). El
    *                        día del mes sale de repartir esto sobre la longitud real del mes, cosa
    *                        que hace {@link com.warmod.calendar.CalendarService} porque necesita
    *                        saber el año para febrero.
    */
   public record CyclePosition(int subSeasonIndex, float monthProgress, int cycleDay, int cycleLengthDays, int cycleTicks) {
   }

   public static CyclePosition cyclePosition(ServerLevel level) {
      ISeasonState state = SeasonHelper.getSeasonState(level);
      int dayDuration = state.getDayDuration();
      int subSeasonDuration = state.getSubSeasonDuration();
      int shiftTicks = SeasonShift.shiftTicks(state);
      int shiftedTicks = Math.floorMod(state.getSeasonCycleTicks() - shiftTicks, state.getCycleDuration());
      int subSeasonIndex = shiftedTicks / subSeasonDuration % SubSeason.values().length;
      float monthProgress = shiftedTicks % subSeasonDuration / (float)subSeasonDuration;
      return new CyclePosition(
         subSeasonIndex, monthProgress, shiftedTicks / dayDuration + 1, state.getCycleDuration() / dayDuration, state.getSeasonCycleTicks()
      );
   }

   /**
    * Mueve el ciclo de estaciones al punto que le corresponde a una fecha. Lo llama
    * {@code /fecha set}, para que al saltar la fecha la estación salte con ella en vez de quedarse
    * donde estaba.
    *
    * <p>Usa la correspondencia de siempre —marzo es la subestación 0— y coloca el ciclo en el tramo
    * proporcional al día dentro del mes. El desplazamiento de {@link SeasonShift} se respeta igual.
    */
   public static void alignCycle(ServerLevel level, java.time.LocalDate date, float dayFraction) {
      ISeasonState state = SeasonHelper.getSeasonState(level);
      int subSeasonDuration = state.getSubSeasonDuration();
      int cycleDuration = state.getCycleDuration();
      int subSeasonIndex = (date.getMonthValue() + 9) % 12;
      // Se incluye la fracción del día en curso para que el blend de colores avance de forma
      // continua en vez de congelarse durante el día y pegar un salto a medianoche.
      float progress = (date.getDayOfMonth() - 1 + Math.clamp(dayFraction, 0.0F, 0.999F)) / date.lengthOfMonth();
      int intoSubSeason = Math.round(progress * subSeasonDuration);
      int rawTicks = Math.floorMod(subSeasonIndex * subSeasonDuration + intoSubSeason + SeasonShift.shiftTicks(state), cycleDuration);

      SeasonHandler.getSeasonSavedData(level).seasonCycleTicks = rawTicks;
   }

   /**
    * Como {@link #alignCycle(ServerLevel, java.time.LocalDate, float)} pero además guarda y avisa a
    * los clientes en el acto, para cuando la fecha da un salto y no se puede esperar al siguiente
    * ciclo de sincronización.
    */
   public static void alignCycleNow(ServerLevel level, java.time.LocalDate date) {
      alignCycle(level, date, 0.0F);
      SeasonSavedData data = SeasonHandler.getSeasonSavedData(level);
      data.setDirty();
      SeasonHandler.sendSeasonUpdate(level);
   }

   /** Ticks del ciclo anual actual de Serene Seasons, para que CycleCounter detecte la vuelta a cero. */
   public static int seasonCycleTicks(ServerLevel level) {
      return SeasonHelper.getSeasonState(level).getSeasonCycleTicks();
   }
}
