package com.warmod.client;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Los colores de los códigos de warMod para FancyMenu ({@code §g}, {@code §h}…, ver
 * {@code CompanyBook.COLOR_CODES}): el menú abierto los trae en el {@code custom_data} de algún objeto
 * ({@code warmod_colores}, una lista de RGB en el orden de los códigos). Se vuelven a leer cada vez que
 * llega el menú; un código sin color pinta del color normal del texto.
 */
public final class MenuPalette {
   /** Los siete primeros toman color de la paleta; el último ({@code §t}) es siempre el color normal del texto. */
   public static final String CODES = "ghijpqst";
   private static final String KEY = "warmod_colores";
   private static final int[] COLORS = new int[CODES.length()];

   static {
      java.util.Arrays.fill(COLORS, -1);
   }

   private MenuPalette() {
   }

   /** El color del código en esa posición, o -1 si el menú no le ha dado ninguno. */
   public static int color(int index) {
      return index >= 0 && index < COLORS.length ? COLORS[index] : -1;
   }

   /** Toma la paleta del primer objeto del menú que la lleve. */
   public static void update(AbstractContainerMenu menu) {
      java.util.Arrays.fill(COLORS, -1);
      for (int i = 0; i < menu.slots.size(); i++) {
         ItemStack stack = menu.getSlot(i).getItem();
         CustomData data = stack.get(DataComponents.CUSTOM_DATA);
         if (data == null) {
            continue;
         }

         CompoundTag tag = data.copyTag();
         if (tag.contains(KEY, Tag.TAG_INT_ARRAY)) {
            int[] colors = tag.getIntArray(KEY);
            for (int c = 0; c < colors.length && c < COLORS.length; c++) {
               COLORS[c] = colors[c] & 0xFFFFFF;
            }

            return;
         }
      }
   }
}
