package com.warmod.client;

import com.warmod.WarMod;
import com.warmod.classes.ClassRules;
import net.neoforged.neoforge.client.event.GatherSkippedAttributeTooltipsEvent;

/**
 * Quita de la armadura cosmética el bloque «When on Body:» / «When on Head:» con sus estadísticas.
 *
 * <p>NeoForge pregunta con este evento qué modificadores de atributo enseñar en el tooltip; en una
 * pieza cosmética, ninguno: son todos cero y solo confunden. Va en el paquete de cliente porque el
 * evento solo existe allí.
 */
public final class CosmeticAttributeTooltips {
   private CosmeticAttributeTooltips() {
   }

   public static void onGatherSkippedAttributes(GatherSkippedAttributeTooltipsEvent event) {
      if (WarMod.config != null && WarMod.config.cosmeticArmourTooltip && ClassRules.isCosmeticArmour(event.getStack())) {
         event.setSkipAll(true);
      }
   }
}
