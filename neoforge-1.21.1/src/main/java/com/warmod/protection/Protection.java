package com.warmod.protection;

import com.warmod.domain.NationPermission;
import com.warmod.domain.Organization;
import com.warmod.domain.Zone;
import com.warmod.state.WarState;
import java.util.UUID;

/**
 * Estado de la protección de un territorio y quién puede tocarlo.
 *
 * <p>El depósito se consume por tiempo real transcurrido, no por ticks, así que también baja mientras
 * el servidor está apagado: si no, dejar el servidor parado sería una forma gratuita de conservar la
 * protección. Se descuenta de forma perezosa, al consultarla, en vez de recorrer todas las naciones
 * cada tick.
 */
public final class Protection {
   private static final double MILLIS_PER_DAY = 24.0 * 60.0 * 60.0 * 1000.0;

   private Protection() {
   }

   /** Descuenta lo consumido desde la última vez y devuelve el depósito que queda. */
   // Copiado de la config al cargarla, como en NationGrace: tocar la clase WarMod desde aquí arrastraría
   // medio Minecraft y esto dejaría de poder probarse solo. Hasta que se carga, cuenta como encendido.
   private static volatile boolean enabled = true;

   public static void configure(boolean territoryProtection) {
      enabled = territoryProtection;
   }

   /** ¿Está encendido el apartado de protección en la config? */
   public static boolean enabled() {
      return enabled;
   }

   public static double fuel(Zone zone) {
      long now = System.currentTimeMillis();
      if (!enabled()) {
         // Apagada no corre el reloj: al volver a encenderla, el depósito está como se dejó.
         zone.protectionUpdatedAt = now;
         return zone.protectionFuel;
      }

      if (zone.protectionUpdatedAt <= 0L) {
         zone.protectionUpdatedAt = now;
         return zone.protectionFuel;
      }

      double elapsedDays = (now - zone.protectionUpdatedAt) / MILLIS_PER_DAY;
      // Primero se gasta la protección gratis de nación nueva, a un chunk-día por chunk y día; lo que
      // sobre del tiempo transcurrido ya va contra el depósito pagado.
      int chunks = zone.chunks.size();
      if (elapsedDays > 0.0 && zone.starterProtection > 0.0 && chunks > 0) {
         double starterDays = zone.starterProtection / chunks;
         if (elapsedDays <= starterDays) {
            zone.starterProtection -= chunks * elapsedDays;
            elapsedDays = 0.0;
         } else {
            zone.starterProtection = 0.0;
            elapsedDays -= starterDays;
         }
      }

      if (elapsedDays > 0.0 && zone.protectionFuel > 0.0) {
         zone.protectionFuel = Math.max(0.0, zone.protectionFuel - ProtectionCosts.drainPerDay(zone.chunks.size()) * elapsedDays);
      }

      zone.protectionUpdatedAt = now;
      return zone.protectionFuel;
   }

   /**
    * Una nación solo puede protegerse si tiene capital. La capital es la región que da sentido a la
    * protección, y sin ella el depósito estaría pagando por un territorio sin cabeza.
    */
   public static boolean hasCapital(Zone zone) {
      return zone.capitalRegion != null && zone.regions.containsKey(zone.capitalRegion);
   }

   public static boolean isProtected(Zone zone) {
      return enabled() && (fuel(zone) > 0.0 || zone.starterProtection > 0.0);
   }

   /** Días que le quedan a la protección con el territorio actual: la gratis y, detrás, la pagada. */
   public static double daysLeft(Zone zone) {
      double paid = ProtectionCosts.daysLeft(fuel(zone), zone.chunks.size());
      return starterDaysLeft(zone) + (zone.protectionFuel > 0.0 ? paid : 0.0);
   }

   /** Días que le quedan a la protección gratis de nación nueva, con el territorio actual. */
   public static double starterDaysLeft(Zone zone) {
      fuel(zone);
      return zone.starterProtection <= 0.0 ? 0.0 : zone.starterProtection / Math.max(1, zone.chunks.size());
   }

   /** Renuncia a la protección gratis. La pagada, si la hay, sigue. @return false si no tenía. */
   public static boolean dropStarter(WarState state, Zone zone) {
      if (starterDaysLeft(zone) <= 0.0) {
         return false;
      }

      zone.starterProtection = 0.0;
      state.markChanged();
      return true;
   }

   /**
    * Una nación que se hace colonia se queda con la protección que tenga su capital: si a la capital le
    * quedan tres días, a ella también; si la capital no tiene, ella tampoco. La suya propia se pierde.
    * Se guarda como depósito pagado, calculado para que dure esos días con el territorio de la colonia.
    */
   public static void inheritFromCapital(Zone capital, Zone colony) {
      double days = daysLeft(capital);
      fuel(colony);
      colony.starterProtection = 0.0;
      colony.protectionFuel = days > 0.0 && Double.isFinite(days) ? ProtectionCosts.costFor(colony.chunks.size(), days) : 0.0;
      colony.protectionUpdatedAt = System.currentTimeMillis();
   }

   /** Añade material al depósito. Devuelve el depósito resultante. */
   public static double addFuel(WarState state, Zone zone, double ironEquivalent) {
      fuel(zone);
      zone.protectionFuel += Math.max(0.0, ironEquivalent);
      zone.protectionUpdatedAt = System.currentTimeMillis();
      state.markChanged();
      return zone.protectionFuel;
   }

   /**
    * ¿Puede este jugador construir o romper en esta zona?
    *
    * <p>Sin protección activa, cualquiera puede: es justo lo que distingue a este sistema de un claim
    * clásico. Con protección, solo la gente de la nación, y dentro de ella solo quien tenga el
    * permiso de construir — que los miembros llevan por defecto y el líder puede retirar por rol.
    */
   public static boolean canBuild(WarState state, Zone zone, UUID player) {
      return canUse(state, zone, player, NationPermission.BUILD);
   }

   /**
    * ¿Puede este jugador hacer esto aquí? Es la misma regla que construir, pero con el permiso que
    * toque: poner y romper bloques y abrir cofres se reparten por separado.
    */
   public static boolean canUse(WarState state, Zone zone, UUID player, NationPermission permission) {
      if (!isProtected(zone)) {
         return true;
      }

      if (zone.leaders.contains(player)) {
         return true;
      }

      // Quien gobierna la capital manda también en sus colonias.
      if (zone.isColony() && state.zone(zone.parentZoneId).map(c -> c.leaders.contains(player)).orElse(false)) {
         return true;
      }

      if (!zone.isInhabitant(player)) {
         return false;
      }

      return hasPermission(zone, player, permission);
   }

   /**
    * Igual que {@link #hasPermission(Zone, UUID, NationPermission)}, pero contando también a quien
    * gobierna la zona desde fuera: los líderes de una capital administran sus colonias sin ser
    * miembros de ellas.
    */
   public static boolean hasPermission(WarState state, Zone zone, UUID player, NationPermission permission) {
      return state.canGovern(player, zone) || hasPermission(zone, player, permission);
   }

   /**
    * Lo mismo para cualquier organización, preguntando por el id del permiso. Es lo que usan las
    * pantallas compartidas de miembros y roles, que no saben si están ante una nación o una compañía.
    */
   public static boolean hasPermission(WarState state, Organization org, UUID player, String permissionId) {
      return state.canGovern(player, org) || org.hasPermission(player, permissionId);
   }

   /**
    * Permisos de un miembro, que salen del rol que lleve. Quien no sea de la nación no tiene ninguno,
    * y quien no tenga rol asignado lleva el de base.
    */
   public static boolean hasPermission(Zone zone, UUID player, NationPermission permission) {
      if (zone.leaders.contains(player)) {
         return true;
      }

      return zone.isInhabitant(player) && zone.roleOf(player).has(permission);
   }
}
