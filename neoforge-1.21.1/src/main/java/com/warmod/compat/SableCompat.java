package com.warmod.compat;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Lo único de warMod que toca las clases de Sable, las físicas de Create Aeronautics.
 *
 * <p>Una nave de Sable es un «sub-nivel»: sus bloques viven en una parcela lejana del mismo mundo y
 * se dibujan donde está la nave, movidos y girados según su pose. Todo lo que hay dentro de la
 * parcela —bloques y entidades— va con la nave; por eso aquí se habla de dos coordenadas, las de la
 * parcela y las del mundo.
 *
 * <p>Solo se carga si Sable está instalado: el resto del mod pasa por {@link com.warmod.company.Ships}.
 */
public final class SableCompat {
   private SableCompat() {
   }

   private static UUID live(SubLevel ship) {
      return ship == null || ship.isRemoved() ? null : ship.getUniqueId();
   }

   /** La nave a la que pertenece ese bloque (en coordenadas de parcela), o null si es del mundo. */
   public static UUID shipAt(Level level, BlockPos pos) {
      return live(Sable.HELPER.getContaining(level, pos));
   }

   /** La nave dentro de la que va esa entidad, o null si está en el mundo. */
   public static UUID shipOf(Entity entity) {
      return live(Sable.HELPER.getContaining(entity));
   }

   /** Dónde se ve la entidad en el mundo: si va en una nave, su sitio de la parcela movido con la nave. */
   public static Vec3 worldPosition(Entity entity) {
      SubLevel ship = Sable.HELPER.getContaining(entity);
      return ship == null || ship.isRemoved() ? entity.position() : ship.logicalPose().transformPosition(entity.position());
   }

   /** Un punto del mundo pasado a la parcela de esa nave, o null si la nave no está cargada. */
   public static Vec3 toShip(Level level, UUID shipId, Vec3 world) {
      SubLevelContainer container = SubLevelContainer.getContainer(level);
      SubLevel ship = container == null ? null : container.getSubLevel(shipId);
      return ship == null || ship.isRemoved() ? null : ship.logicalPose().transformPositionInverse(world);
   }

   /**
    * La nave sobre cuya cubierta están esos pies, o null si pisan el mundo. Se mira el bloque justo
    * debajo dentro de la parcela de cada nave que pase por ahí, no solo que la nave esté cerca: una
    * nave que pasa por encima de alguien no lo lleva a bordo.
    */
   public static UUID shipBelow(Level level, Vec3 feet) {
      BoundingBox3d probe = new BoundingBox3d(feet.x - 0.3, feet.y - 1.0, feet.z - 0.3, feet.x + 0.3, feet.y + 0.1, feet.z + 0.3);
      for (SubLevel ship : Sable.HELPER.getAllIntersecting(level, probe)) {
         if (ship.isRemoved()) {
            continue;
         }

         Vec3 local = ship.logicalPose().transformPositionInverse(feet);
         for (double depth : new double[]{0.2, 0.7}) {
            BlockPos below = BlockPos.containing(local.x, local.y - depth, local.z);
            if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
               return ship.getUniqueId();
            }
         }
      }

      return null;
   }

   /**
    * La caja que ocupan los bloques de la nave en su parcela, como {minX, minY, minZ, maxX, maxY, maxZ}
    * con los máximos incluidos, o null si la nave no está cargada.
    */
   public static int[] localBounds(Level level, UUID shipId) {
      SubLevelContainer container = SubLevelContainer.getContainer(level);
      SubLevel ship = container == null ? null : container.getSubLevel(shipId);
      if (ship == null || ship.isRemoved() || ship.getPlot() == null) {
         return null;
      }

      dev.ryanhcode.sable.companion.math.BoundingBox3ic box = ship.getPlot().getBoundingBox();
      return box == null ? null : new int[]{box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()};
   }

   /** Distancia al cuadrado entre dos puntos, sabiendo que cualquiera de los dos puede ir en una nave. */
   public static double distanceSq(Level level, Vec3 a, Vec3 b) {
      return Sable.HELPER.distanceSquaredWithSubLevels(level, a, b);
   }
}
