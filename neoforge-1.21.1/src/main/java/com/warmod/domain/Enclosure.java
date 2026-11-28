package com.warmod.domain;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * Si desde un sitio se puede salir al exterior o está encerrado entre bloques.
 *
 * <p>Se rellena el aire desde las casillas de salida, de seis en seis vecinos, hasta dar con una casilla
 * que ya cuenta como exterior: fuera de la zona que se mira o con el cielo abierto encima. Si el aire se
 * acaba antes, está encerrado. Si hay tanto aire que se pasa del tope sin encontrar salida, también:
 * un laberinto enorme y cerrado no debe servir para esconder nada.
 *
 * <p>No sabe nada de Minecraft; el mundo se le pasa como un {@link Space}.
 */
public final class Enclosure {
   private Enclosure() {
   }

   /** Lo que hace falta saber del mundo. */
   public interface Space {
      /** Fuera de la zona: llegar ahí, sea aire o bloque, ya es salir (a los de fuera nada les impide cavar). */
      boolean outside(int x, int y, int z);

      /** Por ahí se pasa: aire, plantas, una puerta abierta. */
      boolean passable(int x, int y, int z);

      /** Casilla de paso con el cielo abierto encima. Solo se pregunta por casillas de paso. */
      boolean openAbove(int x, int y, int z);
   }

   private static final int[][] NEIGHBOURS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

   /**
    * @param starts casillas donde está lo que se mira, como {x, y, z}
    * @param maxCells casillas de aire que se recorren como mucho antes de darlo por encerrado
    * @return true si no hay forma de salir
    */
   public static boolean enclosed(Space space, int[][] starts, int maxCells) {
      Set<Long> seen = new HashSet<>();
      ArrayDeque<int[]> queue = new ArrayDeque<>();
      for (int[] start : starts) {
         if (space.outside(start[0], start[1], start[2])) {
            return false;
         }

         if (space.passable(start[0], start[1], start[2]) && seen.add(pack(start[0], start[1], start[2]))) {
            queue.add(start);
         }
      }

      while (!queue.isEmpty()) {
         int[] cell = queue.poll();
         if (space.openAbove(cell[0], cell[1], cell[2])) {
            return false;
         }

         for (int[] d : NEIGHBOURS) {
            int x = cell[0] + d[0];
            int y = cell[1] + d[1];
            int z = cell[2] + d[2];
            if (space.outside(x, y, z)) {
               return false;
            }

            if (space.passable(x, y, z) && seen.add(pack(x, y, z))) {
               if (seen.size() > maxCells) {
                  return true;
               }

               queue.add(new int[]{x, y, z});
            }
         }
      }

      return true;
   }

   /** Como {@code BlockPos.asLong}: 26 bits para x y z, 12 para y. */
   private static long pack(int x, int y, int z) {
      return ((long)x & 0x3FFFFFFL) << 38 | ((long)z & 0x3FFFFFFL) << 12 | (long)y & 0xFFFL;
   }
}
