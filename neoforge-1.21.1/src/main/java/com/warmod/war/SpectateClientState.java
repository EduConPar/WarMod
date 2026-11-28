package com.warmod.war;

/**
 * Lo último que el servidor dijo sobre el modo espectador de este cliente.
 *
 * <p>Vive aquí, en una clase sin nada de cliente dentro, a propósito: en NeoForge el manejador del
 * paquete se declara en el arranque común, así que tiene que poder cargarse también en el servidor
 * dedicado. Quien lo lee es {@link com.warmod.client.WarModClient}, que sí es solo de cliente.
 */
public final class SpectateClientState {
   private static volatile boolean active;
   private static volatile int targetId = -1;

   private SpectateClientState() {
   }

   public static void set(boolean active, int targetId) {
      SpectateClientState.active = active;
      SpectateClientState.targetId = targetId;
   }

   public static void clear() {
      set(false, -1);
   }

   public static boolean active() {
      return active;
   }

   public static int targetId() {
      return targetId;
   }
}
