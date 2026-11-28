package com.warmod.classes;

import com.warmod.WarMod;
import com.warmod.i18n.Msg;
import net.minecraft.ChatFormatting;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * El tooltip de la armadura cosmética: «Cosmetic» en amarillo justo bajo el nombre, y sin el bloque de
 * «When on Body:» con sus estadísticas, que en estas piezas son todas cero y solo confunden.
 *
 * <p>Pregunta por la etiqueta {@code warmod:armadura_cosmetica}, así que marca lo que el servidor
 * haya metido ahí y no una lista fija de objetos de Epic Knights.
 */
public final class CosmeticTooltip {
   private CosmeticTooltip() {
   }

   static boolean enabled() {
      return WarMod.config != null && WarMod.config.cosmeticArmourTooltip;
   }

   public static void onItemTooltip(ItemTooltipEvent event) {
      if (!enabled() || !ClassRules.isCosmeticArmour(event.getItemStack())) {
         return;
      }

      // La línea 0 es el nombre: la etiqueta va pegada debajo, antes que cualquier otra cosa.
      var lines = event.getToolTip();
      lines.add(Math.min(1, lines.size()), Msg.t("warmod.class.cosmetic_tooltip").withStyle(ChatFormatting.YELLOW));
   }
}
