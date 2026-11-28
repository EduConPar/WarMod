package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.ElementRegistry;

/**
 * Los elementos que warMod añade a FancyMenu. Solo se llama si FancyMenu está cargado: esta clase y las
 * de su paquete se compilan contra él y no se pueden ni cargar sin el mod.
 */
public final class FancyMenuElements {
   /** Cuántos «Busto de personaje N» hay en el editor. Más que huecos tendrá nadie. */
   public static final int BUST_SLOTS = 8;

   private FancyMenuElements() {
   }

   public static void register() {
      for (int slot = 1; slot <= BUST_SLOTS; slot++) {
         ElementRegistry.register(new CharacterBustBuilder(slot));
      }

      ElementRegistry.register(new MenuSlotItemBuilder());
      ElementRegistry.register(new MenuSlotNexusBuilder());
      ElementRegistry.register(new MenuSlotTextBuilder());
      ElementRegistry.register(new MenuSlotPlayerBuilder());
      ElementRegistry.register(new ColorPickerBuilder());
      ElementRegistry.register(new MenuSlotColorBuilder());
      ElementRegistry.register(new DragListBuilder());

      // Los códigos de color de warMod (§g, §h…): cada uno pinta del color que le dé el menú abierto.
      for (int i = 0; i < com.warmod.client.MenuPalette.CODES.length(); i++) {
         int index = i;
         de.keksuccino.fancymenu.util.rendering.text.color.TextColorFormatterRegistry.register("warmod_color_" + i,
            new de.keksuccino.fancymenu.util.rendering.text.color.DynamicTextColorFormatter(com.warmod.client.MenuPalette.CODES.charAt(i), () -> {
               int rgb = com.warmod.client.MenuPalette.color(index);
               return rgb < 0 ? de.keksuccino.fancymenu.util.rendering.DrawableColor.of(74, 52, 36)
                  : de.keksuccino.fancymenu.util.rendering.DrawableColor.of(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF);
            }));
      }
   }
}
