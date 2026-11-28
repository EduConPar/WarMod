package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Pinta el objeto de una casilla del menú de servidor que hay detrás de la pantalla: el de verdad, con
 * sus datos, así que una cabeza sale con su skin y un estandarte con su dibujo, cosa que el elemento
 * «Item» de FancyMenu no sabe hacer porque solo recibe el id.
 *
 * <p>El objeto se escala para llenar el lado corto de la caja y se centra en el largo.
 */
public class MenuSlotItemElement extends AbstractElement {
   /** La casilla, con el mismo número que {@code /pantalla clic}. */
   public int slot;

   public MenuSlotItemElement(ElementBuilder<?, ?> builder) {
      super(builder);
   }

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
      if (!this.shouldRender()) {
         return;
      }

      ItemStack stack = isEditor() ? new ItemStack(Items.PLAYER_HEAD) : this.stack();
      if (stack.isEmpty()) {
         return;
      }

      int width = this.getAbsoluteWidth();
      int height = this.getAbsoluteHeight();
      float scale = Math.min(width, height) / 16.0F;
      graphics.pose().pushPose();
      graphics.pose().translate(this.getAbsoluteX() + (width - 16.0F * scale) / 2.0F, this.getAbsoluteY() + (height - 16.0F * scale) / 2.0F, 0.0F);
      graphics.pose().scale(scale, scale, 1.0F);
      graphics.renderItem(stack, 0, 0);
      graphics.pose().popPose();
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
