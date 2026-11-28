package com.warmod.domain;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EnclosureTest {
   private static final int[][] NEXUS = {{0, 0, 0}, {0, 1, 0}, {0, 2, 0}};

   /** Una zona de -8 a 8 en horizontal y de -8 a 20 en vertical; el cielo está en y = 20 salvo bajo techo. */
   private static final class Grid implements Enclosure.Space {
      final Set<Long> solid = new HashSet<>();

      void set(int x, int y, int z) {
         this.solid.add(key(x, y, z));
      }

      void box(int x0, int y0, int z0, int x1, int y1, int z1) {
         for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
               for (int z = z0; z <= z1; z++) {
                  this.set(x, y, z);
               }
            }
         }
      }

      /** Caja hueca: paredes, suelo y techo. */
      void shell(int x0, int y0, int z0, int x1, int y1, int z1) {
         this.box(x0, y0, z0, x1, y1, z1);
         for (int x = x0 + 1; x < x1; x++) {
            for (int y = y0 + 1; y < y1; y++) {
               for (int z = z0 + 1; z < z1; z++) {
                  this.solid.remove(key(x, y, z));
               }
            }
         }
      }

      @Override
      public boolean outside(int x, int y, int z) {
         return Math.abs(x) > 8 || Math.abs(z) > 8 || y > 20;
      }

      @Override
      public boolean passable(int x, int y, int z) {
         return y >= -8 && !this.solid.contains(key(x, y, z));
      }

      @Override
      public boolean openAbove(int x, int y, int z) {
         for (int above = y + 1; above <= 20; above++) {
            if (this.solid.contains(key(x, above, z))) {
               return false;
            }
         }

         return true;
      }

      private static long key(int x, int y, int z) {
         return ((long)x & 0xFFFFF) << 40 | ((long)z & 0xFFFFF) << 20 | (long)y & 0xFFFFF;
      }
   }

   @Test
   void openFieldIsNotEnclosed() {
      assertFalse(Enclosure.enclosed(new Grid(), NEXUS, 10_000));
   }

   @Test
   void roofWithOpenSidesIsNotEnclosed() {
      Grid grid = new Grid();
      grid.box(-2, 3, -2, 2, 3, 2);
      assertFalse(Enclosure.enclosed(grid, NEXUS, 10_000));
   }

   @Test
   void sealedRoomIsEnclosed() {
      Grid grid = new Grid();
      grid.shell(-2, -1, -2, 2, 3, 2);
      assertTrue(Enclosure.enclosed(grid, NEXUS, 10_000));
   }

   @Test
   void oneHoleInTheWallOpensIt() {
      Grid grid = new Grid();
      grid.shell(-2, -1, -2, 2, 3, 2);
      grid.solid.remove(Grid.key(2, 1, 0));
      assertFalse(Enclosure.enclosed(grid, NEXUS, 10_000));
   }

   @Test
   void wallsFarAwayWithoutRoofAreNotEnclosed() {
      Grid grid = new Grid();
      grid.box(-6, -1, -6, 6, 5, -6);
      grid.box(-6, -1, 6, 6, 5, 6);
      grid.box(-6, -1, -6, -6, 5, 6);
      grid.box(6, -1, -6, 6, 5, 6);
      assertFalse(Enclosure.enclosed(grid, NEXUS, 10_000));
   }

   @Test
   void tunnelThatLeavesTheZoneOpensIt() {
      Grid grid = new Grid();
      // Todo macizo salvo un túnel desde el nexo hasta el borde.
      grid.box(-8, -8, -8, 8, 20, 8);
      for (int y = 0; y < 3; y++) {
         grid.solid.remove(Grid.key(0, y, 0));
      }

      for (int x = 1; x <= 8; x++) {
         grid.solid.remove(Grid.key(x, 0, 0));
      }

      assertFalse(Enclosure.enclosed(grid, NEXUS, 10_000));
   }

   @Test
   void buriedNexusIsEnclosed() {
      Grid grid = new Grid();
      grid.box(-8, -8, -8, 8, 20, 8);
      assertTrue(Enclosure.enclosed(grid, NEXUS, 10_000));
   }

   @Test
   void hugeSealedSpaceCountsAsEnclosed() {
      Grid grid = new Grid();
      grid.shell(-7, -7, -7, 7, 19, 7);
      assertFalse(Enclosure.enclosed(new Grid(), NEXUS, 50));
      assertTrue(Enclosure.enclosed(grid, NEXUS, 50));
   }
}
