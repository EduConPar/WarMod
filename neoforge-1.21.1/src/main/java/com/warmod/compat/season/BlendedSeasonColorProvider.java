package com.warmod.compat.season;

import sereneseasons.api.season.ISeasonColorProvider;

/**
 * Linearly interpolates between two Serene Seasons color providers (a SubSeason or a
 * TropicalSeason, both of which only expose fixed, constant colors on their own).
 * Used to turn Serene Seasons' abrupt per-SubSeason color jumps into a smooth fade.
 */
public final class BlendedSeasonColorProvider implements ISeasonColorProvider {
   private final ISeasonColorProvider from;
   private final ISeasonColorProvider to;
   private final float t;

   public BlendedSeasonColorProvider(ISeasonColorProvider from, ISeasonColorProvider to, float t) {
      this.from = from;
      this.to = to;
      this.t = t;
   }

   private static int lerpColor(int a, int b, float t) {
      int ar = a >> 16 & 255;
      int ag = a >> 8 & 255;
      int ab = a & 255;
      int br = b >> 16 & 255;
      int bg = b >> 8 & 255;
      int bb = b & 255;
      int r = Math.round(ar + (br - ar) * t);
      int g = Math.round(ag + (bg - ag) * t);
      int bl = Math.round(ab + (bb - ab) * t);
      return r << 16 | g << 8 | bl;
   }

   private static float lerp(float a, float b, float t) {
      return a + (b - a) * t;
   }

   @Override
   public int getGrassOverlay() {
      return lerpColor(this.from.getGrassOverlay(), this.to.getGrassOverlay(), this.t);
   }

   @Override
   public float getGrassSaturationMultiplier() {
      float a = this.from.getGrassSaturationMultiplier();
      float b = this.to.getGrassSaturationMultiplier();
      return a < 0.0F || b < 0.0F ? a : lerp(a, b, this.t);
   }

   @Override
   public int getFoliageOverlay() {
      return lerpColor(this.from.getFoliageOverlay(), this.to.getFoliageOverlay(), this.t);
   }

   @Override
   public float getFoliageSaturationMultiplier() {
      float a = this.from.getFoliageSaturationMultiplier();
      float b = this.to.getFoliageSaturationMultiplier();
      return a < 0.0F || b < 0.0F ? a : lerp(a, b, this.t);
   }

   @Override
   public int getBirchColor() {
      return lerpColor(this.from.getBirchColor(), this.to.getBirchColor(), this.t);
   }

   @Override
   public int getWaterColor() {
      return lerpColor(this.from.getWaterColor(), this.to.getWaterColor(), this.t);
   }

   @Override
   public float getWaterBlendRatio() {
      return lerp(this.from.getWaterBlendRatio(), this.to.getWaterBlendRatio(), this.t);
   }

   @Override
   public boolean useAbsoluteColors() {
      return this.from.useAbsoluteColors();
   }

   @Override
   public float getColorBlendRatio() {
      return lerp(this.from.getColorBlendRatio(), this.to.getColorBlendRatio(), this.t);
   }
}
