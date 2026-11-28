package com.warmod.dynmap;

import com.warmod.i18n.Msg;
import com.warmod.domain.Zone;
import com.warmod.state.WarState;

public final class MarkerLabels {
   private MarkerLabels() {
   }

   /** Lo que se lee sobre el área en el mapa. */
   public static String labelFor(Zone zone, WarState state) {
      if (zone.isAbandoned()) {
         // Se muestra igual que una colonia, pero en vez del nombre de su capital lleva el aviso de
         // que ahí ya no manda nadie.
         return Msg.raw("warmod.ui.marker.1") + zone.displayName;
      } else if (zone.isColony()) {
         String capitalName = state.zone(zone.parentZoneId).map(c -> c.displayName).orElse(zone.parentZoneId);
         return "[" + capitalName + "] " + zone.displayName;
      } else {
         return zone.displayName;
      }
   }
}
