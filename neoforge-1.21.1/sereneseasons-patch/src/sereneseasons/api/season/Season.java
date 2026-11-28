package sereneseasons.api.season;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum Season {
   SPRING,
   SUMMER,
   AUTUMN,
   WINTER;

   public static enum SubSeason implements ISeasonColorProvider, StringRepresentable {
      EARLY_SPRING(Season.SPRING, 9229702, 16036810, 14988223, 0.9F, 4020182, 0.3F),
      MID_SPRING(Season.SPRING, 5555016, 16027569, 15046058, 0.9F, 16777215, 0.0F),
      LATE_SPRING(Season.SPRING, 5555016, 16027569, 11705983, 0.45F, 4445678, 0.35F),
      EARLY_SUMMER(Season.SUMMER, 5555016, 16027569, 10265196, 0.25F, 4445678, 0.7F),
      MID_SUMMER(Season.SUMMER, 16777215, 16777215, 8431445, 0.0F, 4445678, 1.0F),
      LATE_SUMMER(Season.SUMMER, 14190139, 15760410, 10591044, 0.3F, 6337200, 0.91F),
      EARLY_AUTUMN(Season.AUTUMN, 14190139, 15760410, 12750644, 0.6F, 7902330, 0.84F),
      MID_AUTUMN(Season.AUTUMN, 14190139, 15760410, 14910244, 0.9F, 9859389, 0.75F),
      LATE_AUTUMN(Season.AUTUMN, 14790013, 15837032, 14919527, 0.9F, 7759730, 0.84F),
      EARLY_WINTER(Season.WINTER, 15388855, 15912107, 14927778, 0.9F, 6054048, 0.91F),
      MID_WINTER(Season.WINTER, 16054522, 16054522, 15003110, 0.9F, 4020182, 1.0F),
      LATE_WINTER(Season.WINTER, 12379579, 16045024, 14994897, 0.9F, 4020182, 0.7F);

      public static final Codec<Season.SubSeason> CODEC = StringRepresentable.fromEnum(Season.SubSeason::values);
      public static final Season.SubSeason[] VALUES = values();
      private final Season season;
      private final int grassColor;
      private final int foliageColor;
      private final int birchColor;
      private final float colorBlendRatio;
      private final int waterColor;
      private final float waterBlendRatio;

      private SubSeason(Season season, int grassColor, int foliageColor, int birchColor, float colorBlendRatio, int waterColor, float waterBlendRatio) {
         this.season = season;
         this.grassColor = grassColor;
         this.foliageColor = foliageColor;
         this.birchColor = birchColor;
         this.colorBlendRatio = colorBlendRatio;
         this.waterColor = waterColor;
         this.waterBlendRatio = waterBlendRatio;
      }

      public Season getSeason() {
         return this.season;
      }

      @Override
      public int getGrassOverlay() {
         return this.grassColor;
      }

      @Override
      public float getGrassSaturationMultiplier() {
         return -1.0F;
      }

      @Override
      public int getFoliageOverlay() {
         return this.foliageColor;
      }

      @Override
      public float getFoliageSaturationMultiplier() {
         return -1.0F;
      }

      @Override
      public int getBirchColor() {
         return this.birchColor;
      }

      @Override
      public float getColorBlendRatio() {
         return this.colorBlendRatio;
      }

      @Override
      public int getWaterColor() {
         return this.waterColor;
      }

      @Override
      public float getWaterBlendRatio() {
         return this.waterBlendRatio;
      }

      @Override
      public boolean useAbsoluteColors() {
         return true;
      }

      public String getSerializedName() {
         return this.name().toLowerCase(Locale.ROOT);
      }
   }

   public static enum TropicalSeason implements ISeasonColorProvider {
      EARLY_DRY(16777215, 16777215, 8431445),
      MID_DRY(10847848, 0.8F, 12027516, 0.95F, 10003787),
      LATE_DRY(9337709, 0.9F, 10521478, 0.975F, 8431445),
      EARLY_WET(7703690, 7507089, 8431445),
      MID_WET(5538692, 2398382, 7777388),
      LATE_WET(6654345, 5146771, 8431445);

      public static final Season.TropicalSeason[] VALUES = values();
      private int grassOverlay;
      private float grassSaturationMultiplier;
      private int foliageOverlay;
      private float foliageSaturationMultiplier;
      private int birchColor;

      private TropicalSeason(int grassColour, float grassSaturation, int foliageColour, float foliageSaturation, int birchColor) {
         this.grassOverlay = grassColour;
         this.grassSaturationMultiplier = grassSaturation;
         this.foliageOverlay = foliageColour;
         this.foliageSaturationMultiplier = foliageSaturation;
         this.birchColor = birchColor;
      }

      private TropicalSeason(int grassColour, int foliageColour, int birchColor) {
         this(grassColour, -1.0F, foliageColour, -1.0F, birchColor);
      }

      @Override
      public int getGrassOverlay() {
         return this.grassOverlay;
      }

      @Override
      public float getGrassSaturationMultiplier() {
         return this.grassSaturationMultiplier;
      }

      @Override
      public int getFoliageOverlay() {
         return this.foliageOverlay;
      }

      @Override
      public float getFoliageSaturationMultiplier() {
         return this.foliageSaturationMultiplier;
      }

      @Override
      public int getBirchColor() {
         return this.birchColor;
      }
   }
}
