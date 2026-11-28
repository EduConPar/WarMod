package com.warmod.domain;

public final class ChunkKey {
   private ChunkKey() {
   }

   public static long pack(int chunkX, int chunkZ) {
      return chunkX & 4294967295L | (long)chunkZ << 32;
   }

   public static int x(long key) {
      return (int)key;
   }

   public static int z(long key) {
      return (int)(key >> 32);
   }
}
