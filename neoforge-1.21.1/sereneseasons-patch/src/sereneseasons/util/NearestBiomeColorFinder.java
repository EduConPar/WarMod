package sereneseasons.util;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import sereneseasons.init.ModTags;

public final class NearestBiomeColorFinder {
   private static final int[] RADII = new int[]{4, 8, 12, 16, 24, 32, 48};
   private static final int[][] DIRECTIONS = new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
   private static final Object NONE = new Object();
   private static final int MAX_CACHE_SIZE = 262144;
   private static final Map<LevelReader, ConcurrentHashMap<Long, Object>> CACHES = Collections.synchronizedMap(new WeakHashMap<>());

   private NearestBiomeColorFinder() {
   }

   public static Holder<Biome> find(LevelReader level, int blockX, int blockZ) {
      ConcurrentHashMap<Long, Object> cache = CACHES.computeIfAbsent(level, k -> new ConcurrentHashMap<>());
      long key = ChunkPos.asLong(blockX >> 2, blockZ >> 2);
      Object cached = cache.get(key);
      if (cached == null) {
         Holder<Biome> found = search(level, blockX, blockZ);
         if (cache.size() >= MAX_CACHE_SIZE) {
            cache.clear();
         }

         cached = found == null ? NONE : found;
         cache.put(key, cached);
      }

      return cached == NONE ? null : (Holder<Biome>)cached;
   }

   private static Holder<Biome> search(LevelReader level, int blockX, int blockZ) {
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      int y = level.getSeaLevel();

      for (int radius : RADII) {
         for (int[] dir : DIRECTIONS) {
            pos.set(blockX + dir[0] * radius, y, blockZ + dir[1] * radius);
            Holder<Biome> biome = level.getBiome(pos);
            if (!biome.is(ModTags.Biomes.NEAREST_COLOR_BIOMES) && !biome.is(ModTags.Biomes.BLACKLISTED_BIOMES)) {
               return biome;
            }
         }
      }

      return null;
   }
}
