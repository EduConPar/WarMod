package sereneseasons.season;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import sereneseasons.api.season.ISeasonColorProvider;
import sereneseasons.api.season.ISeasonState;
import sereneseasons.api.season.SeasonHelper;
import sereneseasons.init.ModConfig;
import sereneseasons.init.ModTags;
import sereneseasons.util.NearestBiomeColorFinder;
import sereneseasons.util.SeasonColorUtil;

public class SeasonColorHandlers {
   private static final Multimap<SeasonColorHandlers.ResolverType, SeasonColorHandlers.ColorOverride> resolverOverrides = HashMultimap.create();
   private static ColorResolver originalGrassColorResolver;
   private static ColorResolver originalFoliageColorResolver;
   private static ColorResolver originalWaterColorResolver;

   public static void setup() {
      registerGrassAndFoliageColorHandlers();
   }

   public static void registerResolverOverride(SeasonColorHandlers.ResolverType type, SeasonColorHandlers.ColorOverride override) {
      resolverOverrides.put(type, override);
   }

   private static void registerGrassAndFoliageColorHandlers() {
      originalGrassColorResolver = BiomeColors.GRASS_COLOR_RESOLVER;
      originalFoliageColorResolver = BiomeColors.FOLIAGE_COLOR_RESOLVER;
      originalWaterColorResolver = BiomeColors.WATER_COLOR_RESOLVER;
      BiomeColors.GRASS_COLOR_RESOLVER = (biome, x, z) -> resolveColors(SeasonColorHandlers.ResolverType.GRASS, biome, x, z);
      BiomeColors.FOLIAGE_COLOR_RESOLVER = (biome, x, z) -> resolveColors(SeasonColorHandlers.ResolverType.FOLIAGE, biome, x, z);
      BiomeColors.WATER_COLOR_RESOLVER = (biome, x, z) -> resolveColors(SeasonColorHandlers.ResolverType.WATER, biome, x, z);
   }

   private static int resolveColors(SeasonColorHandlers.ResolverType type, Biome biome, double x, double z) {
      int originalColor = switch (type) {
         case GRASS -> originalGrassColorResolver.getColor(biome, x, z);
         case FOLIAGE -> originalFoliageColorResolver.getColor(biome, x, z);
         case WATER -> originalWaterColorResolver.getColor(biome, x, z);
      };
      Minecraft minecraft = Minecraft.getInstance();
      Level level = minecraft.level;
      if (level == null) {
         return originalColor;
      } else {
         Registry<Biome> biomeRegistry = level.registryAccess().registryOrThrow(Registries.BIOME);
         Holder<Biome> biomeHolder = biomeRegistry.getResourceKey(biome).<Holder<Biome>>flatMap(key -> biomeRegistry.getHolder(key).map(h -> (Holder<Biome>)h)).orElse(null);
         if (biomeHolder == null) {
            return originalColor;
         } else {
            // En los biomas sin color propio se toma el del bioma con color más cercano, que es lo
            // que evita los cortes bruscos en las fronteras. El agua se queda con el suyo.
            Holder<Biome> colorBiome = biomeHolder;
            if (type != SeasonColorHandlers.ResolverType.WATER
               && ModConfig.seasons.nearestBiomeColor
               && biomeHolder.is(ModTags.Biomes.NEAREST_COLOR_BIOMES)) {
               Holder<Biome> nearest = NearestBiomeColorFinder.find(level, (int)x, (int)z);
               if (nearest != null) {
                  colorBiome = nearest;
               }
            }

            ISeasonState calendar = SeasonHelper.getSeasonState(level);
            ISeasonColorProvider colorProvider = (ISeasonColorProvider)(colorBiome.is(ModTags.Biomes.TROPICAL_BIOMES)
               ? calendar.getTropicalSeason()
               : calendar.getSubSeason());

            int seasonalColor = switch (type) {
               case GRASS -> SeasonColorUtil.applySeasonalGrassColouring(colorProvider, colorBiome, originalColor);
               case FOLIAGE -> SeasonColorUtil.applySeasonalFoliageColouring(colorProvider, colorBiome, originalColor);
               case WATER -> SeasonColorUtil.applySeasonalWaterColouring(colorProvider, biomeHolder, originalColor);
            };
            int currentColor = seasonalColor;

            for (SeasonColorHandlers.ColorOverride override : resolverOverrides.get(type)) {
               currentColor = override.apply(originalColor, seasonalColor, currentColor, biomeHolder, x, z);
            }

            return currentColor;
         }
      }
   }

   public interface ColorOverride {
      int apply(int var1, int var2, int var3, Holder<Biome> var4, double var5, double var7);
   }

   public static enum ResolverType {
      GRASS,
      FOLIAGE,
      WATER;
   }
}
