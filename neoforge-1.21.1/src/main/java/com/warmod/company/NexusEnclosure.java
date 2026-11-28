package com.warmod.company;

import com.warmod.domain.Enclosure;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Si al nexo se puede llegar desde fuera, visto con los bloques de verdad.
 *
 * <p>En tierra la zona es el campamento: se sale llegando al cielo abierto o al borde de los nueve
 * chunks, que por fuera ya se puede cavar. En una nave la zona son sus bloques: se sale por una
 * cubierta sin nada encima o por fuera del casco. Cuenta como pared todo lo que tenga colisión, puertas
 * y trampillas cerradas incluidas, porque los de fuera no pueden abrirlas.
 */
final class NexusEnclosure {
   /** Casillas de aire que se recorren como mucho: un cubo de 32 de lado. */
   private static final int MAX_CELLS = 32_768;

   private NexusEnclosure() {
   }

   /**
    * @param asAir bloques que se miran como si no estuvieran, para saber si uno recién puesto es el que lo cierra
    */
   static boolean enclosed(NexusEntity entity, Set<BlockPos> asAir) {
      Level level = entity.level();
      BlockPos feet = entity.blockPosition();
      int[][] starts = {{feet.getX(), feet.getY(), feet.getZ()}, {feet.getX(), feet.getY() + 1, feet.getZ()}, {feet.getX(), feet.getY() + 2, feet.getZ()}};
      UUID ship = Ships.shipOf(entity);
      if (ship != null) {
         int[] bounds = Ships.localBounds(level, ship);
         // Sin saber dónde acaba la nave no se castiga a nadie.
         return bounds != null && Enclosure.enclosed(new ShipSpace(level, bounds, asAir), starts, MAX_CELLS);
      }

      return Enclosure.enclosed(new CampSpace(level, feet.getX() >> 4, feet.getZ() >> 4, asAir), starts, MAX_CELLS);
   }

   private static boolean passable(Level level, BlockPos pos, Set<BlockPos> asAir) {
      if (asAir.contains(pos)) {
         return true;
      }

      BlockState state = level.getBlockState(pos);
      if ((state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock || state.getBlock() instanceof FenceGateBlock)
         && state.getValue(BlockStateProperties.OPEN)) {
         return true;
      }

      return state.getCollisionShape(level, pos).isEmpty();
   }

   private record CampSpace(Level level, int chunkX, int chunkZ, Set<BlockPos> asAir) implements Enclosure.Space {
      @Override
      public boolean outside(int x, int y, int z) {
         int cx = x >> 4;
         int cz = z >> 4;
         return Math.abs(cx - this.chunkX) > 1 || Math.abs(cz - this.chunkZ) > 1 || y >= this.level.getMaxBuildHeight()
            // Un chunk sin cargar no se lee: se da por abierto antes que cargarlo desde aquí.
            || !this.level.hasChunk(cx, cz);
      }

      @Override
      public boolean passable(int x, int y, int z) {
         return y >= this.level.getMinBuildHeight() && NexusEnclosure.passable(this.level, new BlockPos(x, y, z), this.asAir);
      }

      @Override
      public boolean openAbove(int x, int y, int z) {
         int surface = this.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
         if (!this.asAir.isEmpty()) {
            // El mapa de alturas ya cuenta los bloques que se miran como aire: se baja hasta el primero de verdad.
            while (surface > y) {
               BlockPos top = new BlockPos(x, surface - 1, z);
               BlockState state = this.level.getBlockState(top);
               if (!this.asAir.contains(top) && (state.blocksMotion() || !state.getFluidState().isEmpty())) {
                  break;
               }

               surface--;
            }
         }

         return y >= surface;
      }
   }

   private record ShipSpace(Level level, int[] bounds, Set<BlockPos> asAir, java.util.Map<Long, Integer> roofs) implements Enclosure.Space {
      ShipSpace(Level level, int[] bounds, Set<BlockPos> asAir) {
         this(level, bounds, asAir, new java.util.HashMap<>());
      }

      @Override
      public boolean outside(int x, int y, int z) {
         return x < this.bounds[0] || y < this.bounds[1] || z < this.bounds[2] || x > this.bounds[3] || y > this.bounds[4] || z > this.bounds[5];
      }

      @Override
      public boolean passable(int x, int y, int z) {
         return NexusEnclosure.passable(this.level, new BlockPos(x, y, z), this.asAir);
      }

      @Override
      public boolean openAbove(int x, int y, int z) {
         return y > this.roof(x, z);
      }

      /** El bloque más alto de la nave en esa columna; cada columna se mira una sola vez. */
      private int roof(int x, int z) {
         return this.roofs.computeIfAbsent((long)x << 32 | z & 0xFFFFFFFFL, key -> {
            for (int y = this.bounds[4]; y >= this.bounds[1]; y--) {
               if (!NexusEnclosure.passable(this.level, new BlockPos(x, y, z), this.asAir)) {
                  return y;
               }
            }

            return this.bounds[1] - 1;
         });
      }
   }
}
