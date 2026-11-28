package com.warmod.company;

import com.warmod.WarMod;
import com.warmod.compat.SableCompat;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Las naves de Create Aeronautics vistas desde warMod, con o sin Sable instalado.
 *
 * <p>Sin Sable no hay naves: todo está en el mundo y las respuestas son las de siempre. Con él, se
 * pregunta a {@link SableCompat}. Nadie fuera de aquí debe tocar esa clase, o warMod dejaría de
 * arrancar en un servidor sin Aeronautics.
 */
public final class Ships {
   private Ships() {
   }

   public static boolean enabled() {
      return WarMod.sableLoaded;
   }

   public static UUID shipAt(Level level, BlockPos pos) {
      return enabled() ? SableCompat.shipAt(level, pos) : null;
   }

   public static UUID shipOf(Entity entity) {
      return enabled() ? SableCompat.shipOf(entity) : null;
   }

   public static Vec3 worldPosition(Entity entity) {
      return enabled() ? SableCompat.worldPosition(entity) : entity.position();
   }

   public static Vec3 toShip(Level level, UUID ship, Vec3 world) {
      return enabled() ? SableCompat.toShip(level, ship, world) : null;
   }

   public static UUID shipBelow(Level level, Vec3 feet) {
      return enabled() ? SableCompat.shipBelow(level, feet) : null;
   }

   public static int[] localBounds(Level level, UUID ship) {
      return enabled() ? SableCompat.localBounds(level, ship) : null;
   }

   public static double distanceSq(Level level, Vec3 a, Vec3 b) {
      return enabled() ? SableCompat.distanceSq(level, a, b) : a.distanceToSqr(b);
   }
}
