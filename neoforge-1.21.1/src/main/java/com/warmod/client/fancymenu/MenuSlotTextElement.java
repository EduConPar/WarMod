package com.warmod.client.fancymenu;

import com.warmod.i18n.Msg;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * El nombre del objeto de una casilla del menú de detrás, centrado en la caja y tan grande como
 * quepa, en el color que traiga el nombre (cualquier RGB, no solo los 16 de los códigos). Si el
 * objeto lleva un color de contorno en su {@code custom_data} ({@code warmod_contorno}), las letras van
 * contorneadas, como en un cartel brillante.
 *
 * <p>Con {@code text_align = left} va pegado a la izquierda y centrado en alto, y con
 * {@code text_scale} a ese tamaño fijo (1 es el de la letra normal) en vez de tan grande como quepa; lo
 * que no quepa a lo ancho acaba en «…». {@code text_shadow = true} le pone sombra.
 */
public class MenuSlotTextElement extends AbstractElement {
   private static final String OUTLINE = "warmod_contorno";
   private static final int DEFAULT_COLOR = 0x4A1A5E;

   /** La casilla, con el mismo número que {@code /pantalla clic}. */
   public int slot;
   /** {@code center} o {@code left}. */
   public String align = "center";
   /** Tamaño fijo de la letra; 0 para tan grande como quepa. */
   public float scale;
   public boolean shadow;

   public MenuSlotTextElement(ElementBuilder<?, ?> builder) {
      super(builder);
   }

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
      if (!this.shouldRender()) {
         return;
      }

      Component name;
      int fill;
      int outline;
      if (isEditor()) {
         name = Component.literal(Msg.raw("warmod.ui.fm_slot_text_el.1"));
         fill = DEFAULT_COLOR;
         outline = 0x000000;
      } else {
         ItemStack stack = this.stack();
         if (stack.isEmpty()) {
            return;
         }

         name = stack.getHoverName();
         TextColor color = name.getStyle().getColor();
         fill = color == null ? DEFAULT_COLOR : color.getValue();
         outline = outline(stack);
      }

      Font font = Minecraft.getInstance().font;
      String text = name.getString();
      int width = this.getAbsoluteWidth();
      int height = this.getAbsoluteHeight();
      boolean left = "left".equals(this.align);
      float scale;
      if (this.scale > 0.0F) {
         scale = this.scale;
         // A tamaño fijo, lo que no quepa se corta con «…».
         int room = (int)((width - 2.0F) / scale);
         if (font.width(text) > room) {
            text = font.plainSubstrByWidth(text, Math.max(0, room - font.width("…"))) + "…";
         }
      } else {
         // La letra mide 9 de alto: tan grande como deje la caja, y más pequeña si no cabe a lo ancho.
         scale = Math.min(height / 10.0F, (width - 2.0F) / (Math.max(1, font.width(text)) + 2.0F));
      }

      int textWidth = Math.max(1, font.width(text));
      graphics.pose().pushPose();
      graphics.pose().translate(left ? this.getAbsoluteX() + 1.0F : this.getAbsoluteX() + width / 2.0F, this.getAbsoluteY() + height / 2.0F, 0.0F);
      graphics.pose().scale(scale, scale, 1.0F);
      float x = left ? 0.0F : -textWidth / 2.0F;
      float y = -4.0F;
      if (outline >= 0) {
         font.drawInBatch8xOutline(Component.literal(text).getVisualOrderText(), x, y, 0xFF000000 | fill, 0xFF000000 | outline,
            graphics.pose().last().pose(), graphics.bufferSource(), LightTexture.FULL_BRIGHT);
         graphics.flush();
      } else {
         graphics.drawString(font, text, Math.round(x), Math.round(y), 0xFF000000 | fill, this.shadow);
      }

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

   /** El color del contorno, o -1 si no lleva. */
   private static int outline(ItemStack stack) {
      CustomData data = stack.get(DataComponents.CUSTOM_DATA);
      if (data == null) {
         return -1;
      }

      CompoundTag tag = data.copyTag();
      return tag.contains(OUTLINE, Tag.TAG_INT) ? tag.getInt(OUTLINE) & 0xFFFFFF : -1;
   }
}
