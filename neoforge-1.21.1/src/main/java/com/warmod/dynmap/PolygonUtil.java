package com.warmod.dynmap;

public final class PolygonUtil {
   private PolygonUtil() {
   }

   public static boolean contains(double[] xs, double[] zs, double px, double pz) {
      if (xs != null && zs != null && xs.length >= 2 && xs.length == zs.length) {
         if (xs.length == 2) {
            double minX = Math.min(xs[0], xs[1]);
            double maxX = Math.max(xs[0], xs[1]);
            double minZ = Math.min(zs[0], zs[1]);
            double maxZ = Math.max(zs[0], zs[1]);
            return px >= minX && px <= maxX && pz >= minZ && pz <= maxZ;
         } else {
            boolean inside = false;
            int i = 0;

            for (int j = xs.length - 1; i < xs.length; j = i++) {
               boolean crosses = zs[i] > pz != zs[j] > pz && px < (xs[j] - xs[i]) * (pz - zs[i]) / (zs[j] - zs[i]) + xs[i];
               if (crosses) {
                  inside = !inside;
               }
            }

            return inside;
         }
      } else {
         return false;
      }
   }
}
