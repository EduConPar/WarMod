package com.warmod.protection;

import com.warmod.domain.Zone;

/**
 * Lo que recibe una nación al fundarse: una semana de reloj sin guerras (ni contra ella ni suyas) y
 * protección de territorio gratis. La gracia cuenta tiempo real, esté o no conectado nadie.
 */
public final class NationGrace {
   private static final long MILLIS_PER_DAY = 24L * 60L * 60L * 1000L;

   private NationGrace() {
   }

   // Copiados de la config al cargarla. Aquí y no leídos de WarMod.config porque tocar la clase WarMod
   // arrastra las de Minecraft, y WarState (que funda las naciones) se prueba sin ellas.
   private static volatile double graceDays = 7.0;
   private static volatile double starterDays = 7.0;

   public static void configure(double warGraceDays, double starterProtectionDays) {
      graceDays = warGraceDays;
      starterDays = starterProtectionDays;
   }

   private static double graceDays() {
      return graceDays;
   }

   private static double starterDays() {
      return starterDays;
   }

   /** Se llama al registrar una nación nueva, venga de un comando o de una compañía. */
   public static void onFounded(Zone zone, long now) {
      zone.foundedAt = now;
      // En chunk-días: vale starterDays con un chunk, la mitad con dos, y así.
      zone.starterProtection = Math.max(0.0, starterDays());
      zone.protectionUpdatedAt = now;
   }

   /** Milisegundos de gracia contra la guerra que le quedan, o 0. */
   public static long graceLeftMillis(Zone zone) {
      if (zone == null || zone.foundedAt <= 0L) {
         return 0L;
      }

      long end = zone.foundedAt + (long)(graceDays() * MILLIS_PER_DAY);
      return Math.max(0L, end - System.currentTimeMillis());
   }

   public static boolean inGrace(Zone zone) {
      return graceLeftMillis(zone) > 0L;
   }

   /** La gracia que queda, en días, para escribirla con {@link ProtectionCosts#formatDays}. */
   public static double graceDaysLeft(Zone zone) {
      return graceLeftMillis(zone) / (double)MILLIS_PER_DAY;
   }
}
