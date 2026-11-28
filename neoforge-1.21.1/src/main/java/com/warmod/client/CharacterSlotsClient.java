package com.warmod.client;

import com.warmod.WarMod;
import com.warmod.api.CharacterPreview;
import com.warmod.classes.PlayerClass;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Los huecos de personaje tal y como los manda el servidor, para la pantalla de selección de FancyMenu.
 *
 * <p>Por hueco {@code N}: {@code personaje_N_estado} ({@code bloqueado}, {@code vacio} u {@code ocupado}),
 * {@code personaje_N_clase} (el nombre con su color), {@code personaje_N_clase_id} y
 * {@code personaje_N_nivel}. Lo que lleva puesto no va en variables: lo lee directamente el elemento
 * «Busto de personaje N» (ver {@code client.fancymenu}).
 */
public final class CharacterSlotsClient {
   private static final Map<Integer, CharacterPreview> SLOTS = new HashMap<>();

   private CharacterSlotsClient() {
   }

   public static CharacterPreview get(int slot) {
      return SLOTS.get(slot);
   }

   public static void apply(List<CharacterPreview> slots) {
      SLOTS.clear();
      for (CharacterPreview preview : slots) {
         SLOTS.put(preview.slot(), preview);
      }

      if (!net.neoforged.fml.ModList.get().isLoaded("fancymenu")) {
         return;
      }

      try {
         Method set = Class.forName("de.keksuccino.fancymenu.customization.variables.VariableHandler")
            .getMethod("setVariable", String.class, String.class);
         for (CharacterPreview preview : slots) {
            String prefix = "personaje_" + preview.slot() + "_";
            boolean taken = CharacterPreview.TAKEN.equals(preview.state());
            set.invoke(null, prefix + "estado", preview.state());
            set.invoke(null, prefix + "clase_id", preview.classId());
            set.invoke(null, prefix + "clase", taken ? PlayerClass.byId(preview.classId()).map(c -> c.label()).orElse("") : "");
            set.invoke(null, prefix + "nivel", taken ? String.valueOf(preview.level()) : "");
         }
      } catch (ReflectiveOperationException | LinkageError e) {
         WarMod.LOGGER.error("No se pudieron pasar los huecos de personaje a FancyMenu", e);
      }
   }
}
