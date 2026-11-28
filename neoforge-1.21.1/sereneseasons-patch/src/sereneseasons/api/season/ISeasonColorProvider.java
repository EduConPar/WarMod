package sereneseasons.api.season;

public interface ISeasonColorProvider {
   int getGrassOverlay();

   float getGrassSaturationMultiplier();

   int getFoliageOverlay();

   float getFoliageSaturationMultiplier();

   int getBirchColor();

   default int getWaterColor() {
      return 16777215;
   }

   default float getWaterBlendRatio() {
      return 1.0F;
   }

   default boolean useAbsoluteColors() {
      return false;
   }

   default float getColorBlendRatio() {
      return 0.9F;
   }
}
