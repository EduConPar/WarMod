package com.warmod.domain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ChunkSets {
   private ChunkSets() {
   }

   public static List<Set<Long>> components(Set<Long> chunks) {
      List<Set<Long>> result = new ArrayList<>();
      Set<Long> remaining = new HashSet<>(chunks);

      while (!remaining.isEmpty()) {
         long seed = remaining.iterator().next();
         Set<Long> component = new HashSet<>();
         ArrayDeque<Long> queue = new ArrayDeque<>();
         queue.add(seed);
         remaining.remove(seed);

         while (!queue.isEmpty()) {
            long key = queue.poll();
            component.add(key);

            for (long n : neighbors(key)) {
               if (remaining.remove(n)) {
                  queue.add(n);
               }
            }
         }

         result.add(component);
      }

      return result;
   }

   public static long[] neighbors(long key) {
      int x = ChunkKey.x(key);
      int z = ChunkKey.z(key);
      return new long[]{ChunkKey.pack(x + 1, z), ChunkKey.pack(x - 1, z), ChunkKey.pack(x, z + 1), ChunkKey.pack(x, z - 1)};
   }
}
