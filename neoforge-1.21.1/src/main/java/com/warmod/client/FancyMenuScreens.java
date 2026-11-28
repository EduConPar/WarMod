package com.warmod.client;

import com.warmod.WarMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Abre una pantalla propia de FancyMenu (una «custom GUI») por su nombre.
 *
 * <p>Se abre encima de lo que haya, sin cerrar el contenedor: el servidor sigue con su menú abierto,
 * y cuando lo cierra —al confirmar la clase— Minecraft cierra también esta pantalla.
 *
 * <p>FancyMenu se llama por reflexión: es opcional y warMod no compila contra él.
 */
public final class FancyMenuScreens {
   private FancyMenuScreens() {
   }

   public static void open(String gui) {
      Minecraft minecraft = Minecraft.getInstance();
      Screen screen = create(gui, minecraft.screen);
      if (screen != null) {
         minecraft.setScreen(screen);
      }
   }

   /** La pantalla de FancyMenu con ese nombre, con {@code parent} detrás; null si no existe o no hay FancyMenu. */
   public static Screen create(String gui, Screen parent) {
      if (gui.isEmpty() || !net.neoforged.fml.ModList.get().isLoaded("fancymenu")) {
         return null;
      }

      try {
         Class<?> handler = Class.forName("de.keksuccino.fancymenu.customization.customgui.CustomGuiHandler");
         if (!(boolean)handler.getMethod("guiExists", String.class).invoke(null, gui)) {
            WarMod.LOGGER.warn("FancyMenu no tiene ninguna pantalla llamada «{}»; se queda el menú de cofre", gui);
            return null;
         }

         return (Screen)handler.getMethod("constructInstance", String.class, Screen.class, Screen.class).invoke(null, gui, parent, parent);
      } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
         WarMod.LOGGER.error("No se pudo abrir la pantalla de FancyMenu «{}»", gui, e);
         return null;
      }
   }
}
