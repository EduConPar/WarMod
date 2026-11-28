package com.warmod.dynmap;

import com.warmod.domain.ChunkKey;
import java.util.HashSet;
import java.util.Set;

public final class ChunkRasterizer {
   static final long MAX_CHUNKS = 4000000L;

   private ChunkRasterizer() {
   }

   public static Set<Long> rasterize(double[] xs, double[] zs) {
      Set<Long> result = new HashSet<>();
      if (xs != null && zs != null && xs.length >= 2 && xs.length == zs.length) {
         double minX = Double.MAX_VALUE;
         double maxX = -Double.MAX_VALUE;
         double minZ = Double.MAX_VALUE;
         double maxZ = -Double.MAX_VALUE;

         for (int i = 0; i < xs.length; i++) {
            minX = Math.min(minX, xs[i]);
            maxX = Math.max(maxX, xs[i]);
            minZ = Math.min(minZ, zs[i]);
            maxZ = Math.max(maxZ, zs[i]);
         }

         int cMinX = Math.floorDiv((int)Math.floor(minX), 16);
         int cMaxX = Math.floorDiv((int)Math.ceil(maxX), 16);
         int cMinZ = Math.floorDiv((int)Math.floor(minZ), 16);
         int cMaxZ = Math.floorDiv((int)Math.ceil(maxZ), 16);
         long span = (long)(cMaxX - cMinX + 1) * (cMaxZ - cMinZ + 1);
         if (span > 4000000L) {
            return result;
         } else {
            for (int cx = cMinX; cx <= cMaxX; cx++) {
               for (int cz = cMinZ; cz <= cMaxZ; cz++) {
                  if (PolygonUtil.contains(xs, zs, cx * 16 + 8.0, cz * 16 + 8.0)) {
                     result.add(ChunkKey.pack(cx, cz));
                  }
               }
            }

            if (result.isEmpty()) {
               double cx = (minX + maxX) / 2.0;
               double czx = (minZ + maxZ) / 2.0;
               result.add(ChunkKey.pack(Math.floorDiv((int)Math.floor(cx), 16), Math.floorDiv((int)Math.floor(czx), 16)));
            }

            return result;
         }
      } else {
         return result;
      }
   }
}
