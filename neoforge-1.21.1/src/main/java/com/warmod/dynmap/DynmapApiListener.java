package com.warmod.dynmap;

import org.dynmap.DynmapCommonAPI;
import org.dynmap.DynmapCommonAPIListener;

/**
 * El enganche con Dynmap, separado de {@link DynmapBridge} a propósito.
 *
 * <p>Dynmap solo está en el servidor. Si el puente heredara de {@link DynmapCommonAPIListener}, la
 * clase no podría ni cargarse en un cliente sin Dynmap —y AutoModpack, con razón, no se lo manda a
 * los jugadores—, y warMod entero fallaría al arrancar el juego. Así, lo único que exige la API de
 * Dynmap es esta clase, y solo se toca cuando Dynmap está instalado.
 */
public final class DynmapApiListener extends DynmapCommonAPIListener {
   private final DynmapBridge bridge;

   private DynmapApiListener(DynmapBridge bridge) {
      this.bridge = bridge;
   }

   public static void register(DynmapBridge bridge) {
      DynmapCommonAPIListener.register(new DynmapApiListener(bridge));
   }

   @Override
   public void apiEnabled(DynmapCommonAPI api) {
      this.bridge.apiEnabled(api);
   }

   @Override
   public void apiDisabled(DynmapCommonAPI api) {
      this.bridge.apiDisabled(api);
   }
}
