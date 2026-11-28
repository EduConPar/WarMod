package com.warmod.client;

import com.warmod.WarMod;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceLocation;

/**
 * Pasa la lista de hechizos del mago a variables de FancyMenu, que es quien pinta la pantalla de clase.
 *
 * <p>Por casilla {@code N} (de 1 a 6): {@code hechizo_oferta_N} con el id, {@code hechizo_oferta_N_nombre}
 * con el nombre ya traducido y {@code hechizo_oferta_N_icono} con la textura del icono, lista para
 * ponerla detrás de {@code [source:location]}. Las casillas sin hechizo quedan vacías.
 *
 * <p>FancyMenu se llama por reflexión: es opcional y warMod no compila contra él.
 */
public final class ClassOfferVariables {
   private static final int SLOTS = 6;

   private ClassOfferVariables() {
   }

   public static void apply(List<String> spells) {
      if (!net.neoforged.fml.ModList.get().isLoaded("fancymenu")) {
         return;
      }

      try {
         Method set = Class.forName("de.keksuccino.fancymenu.customization.variables.VariableHandler")
            .getMethod("setVariable", String.class, String.class);
         for (int i = 0; i < SLOTS; i++) {
            String key = "hechizo_oferta_" + (i + 1);
            ResourceLocation id = i < spells.size() ? ResourceLocation.tryParse(spells.get(i)) : null;
            set.invoke(null, key, id == null ? "" : id.toString());
            set.invoke(null, key + "_nombre", id == null ? "" : I18n.get("spell." + id.getNamespace() + "." + id.getPath()));
            set.invoke(null, key + "_icono", id == null ? "" : id.getNamespace() + ":textures/gui/spell_icons/" + id.getPath() + ".png");
         }
      } catch (ReflectiveOperationException | LinkageError e) {
         WarMod.LOGGER.error("Clases: no se pudieron pasar los hechizos del mago a FancyMenu", e);
      }
   }
}
