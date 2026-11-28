package com.warmod.compat.season;

import net.minecraft.world.level.Level;
import sereneseasons.api.season.ISeasonColorProvider;
import sereneseasons.api.season.ISeasonState;
import sereneseasons.api.season.Season;
import sereneseasons.api.season.SeasonHelper;

/**
 * Replaces Serene Seasons' discrete per-SubSeason (or per-TropicalSeason) colors with a
 * continuous blend between the current and the next one, using the same time offset as
 * {@link SeasonShift} so the fade lines up with the shifted calendar dates.
 */
public final class SeasonColorBlend {
   private SeasonColorBlend() {
   }

   public static ISeasonColorProvider blend(ISeasonColorProvider provider, Level world) {
      if (world == null) {
         return provider;
      }

      try {
         ISeasonState state = SeasonHelper.getSeasonState(world);
         if (provider instanceof Season.SubSeason) {
            return blendSubSeason(state);
         } else if (provider instanceof Season.TropicalSeason) {
            return blendTropicalSeason(state);
         }
      } catch (Throwable ignored) {
      }

      return provider;
   }

   private static ISeasonColorProvider blendSubSeason(ISeasonState state) {
      Season.SubSeason[] values = Season.SubSeason.values();
      int subSeasonDuration = state.getSubSeasonDuration();
      int shifted = shiftedTicks(state);
      int index = shifted / subSeasonDuration % values.length;
      int nextIndex = (index + 1) % values.length;
      float t = shifted % subSeasonDuration / (float)subSeasonDuration;
      return new BlendedSeasonColorProvider(values[index], values[nextIndex], t);
   }

   private static ISeasonColorProvider blendTropicalSeason(ISeasonState state) {
      Season.TropicalSeason[] values = Season.TropicalSeason.values();
      int subSeasonDuration = state.getSubSeasonDuration();
      int shifted = shiftedTicks(state);
      // Mirrors ISeasonState#getTropicalSeason()'s ((time/subSeasonDuration + 11) / 2 + 5) % 6,
      // but kept in continuous (double) form so we can recover a fractional progress too.
      double x = shifted / (double)subSeasonDuration;
      double raw = (x + 11.0) / 2.0 + 5.0;
      double mod = raw - Math.floor(raw / values.length) * values.length;
      int index = (int)Math.floor(mod);
      float t = (float)(mod - index);
      int nextIndex = (index + 1) % values.length;
      return new BlendedSeasonColorProvider(values[index], values[nextIndex], t);
   }

   private static int shiftedTicks(ISeasonState state) {
      int shiftTicks = SeasonShift.shiftTicks(state);
      return Math.floorMod(state.getSeasonCycleTicks() - shiftTicks, state.getCycleDuration());
   }
}
