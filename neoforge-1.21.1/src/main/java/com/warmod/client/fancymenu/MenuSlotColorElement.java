package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/**
 * Un cuadro lleno del color del nombre del objeto de una casilla: la muestra de un color elegido, que
 * puede ser cualquier RGB. Sin objeto, o con un nombre sin color, no pinta nada.
 */
public class MenuSlotColorElement extends AbstractElement {
   /** La casilla, con el mismo número que {@code /pantalla clic}. */
   public int slot;

   public MenuSlotColorElement(ElementBuilder<?, ?> builder) {
      super(builder);
   }

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
      if (!this.shouldRender()) {
         return;
      }

      int color;
      if (isEditor()) {
         color = 0xB02E26;
      } else {
         ItemStack stack = this.stack();
         TextColor text = stack.isEmpty() ? null : stack.getHoverName().getStyle().getColor();
         if (text == null) {
            return;
         }

         color = text.getValue();
      }

      int x = this.getAbsoluteX();
      int y = this.getAbsoluteY();
      graphics.fill(x, y, x + this.getAbsoluteWidth(), y + this.getAbsoluteHeight(), 0xFF000000 | color);
   }

   private ItemStack stack() {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player == null) {
         return ItemStack.EMPTY;
      }

      AbstractContainerMenu menu = minecraft.player.containerMenu;
      return this.slot >= 0 && this.slot < menu.slots.size() ? menu.getSlot(this.slot).getItem() : ItemStack.EMPTY;
   }
}
