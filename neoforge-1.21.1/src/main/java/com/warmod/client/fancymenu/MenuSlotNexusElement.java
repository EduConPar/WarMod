package com.warmod.client.fancymenu;

import com.warmod.company.CompanyEntities;
import com.warmod.company.NexusEntity;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pinta el nexo de una compañía tal cual se ve en el mundo, con su estandarte: el que lleva el objeto
 * de una casilla del menú de detrás, en su {@code custom_data} ({@code warmod_nexo_estandarte}). Lo
 * pone ahí el campamento del libro de la compañía.
 *
 * <p>Usa un nexo de mentira, fuera del mundo, y el renderer de verdad. Se balancea un poco de lado a
 * lado para que se vea en volumen; el estandarte ondea solo, como en el mundo.
 */
public class MenuSlotNexusElement extends AbstractElement {
   /** La clave de {@code custom_data} con el estandarte; la misma que {@code CompanyBook.NEXUS_BANNER}. */
   private static final String BANNER = "warmod_nexo_estandarte";
   /** Lo que mide el nexo de alto, en bloques, y un poco de aire. */
   private static final float HEIGHT_BLOCKS = 2.95F;
   private static final float WIDTH_BLOCKS = 1.4F;
   /** Cuánto se balancea, en grados, y cuánto tarda una vuelta, en milisegundos. */
   private static final float SWAY = 25.0F;
   private static final float SWAY_PERIOD = 6000.0F;

   private static NexusEntity dummy;
   private static ClientLevel dummyLevel;

   /** La casilla, con el mismo número que {@code /pantalla clic}. */
   public int slot;

   public MenuSlotNexusElement(ElementBuilder<?, ?> builder) {
      super(builder);
   }

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
      if (!this.shouldRender()) {
         return;
      }

      String banner = isEditor() ? "" : this.banner();
      if (banner == null) {
         return;
      }

      NexusEntity nexus = dummy();
      if (nexus == null) {
         return;
      }

      nexus.setCompany("", banner);
      float sway = SWAY * (float)Math.sin(net.minecraft.Util.getMillis() / SWAY_PERIOD * Math.PI * 2.0);
      // De frente: con 180 se veía por detrás, con el mástil delante de la tela.
      nexus.setYRot(sway);
      nexus.yRotO = nexus.getYRot();
      nexus.yBodyRot = nexus.getYRot();
      nexus.yBodyRotO = nexus.getYRot();

      int x = this.getAbsoluteX();
      int y = this.getAbsoluteY();
      int width = this.getAbsoluteWidth();
      int height = this.getAbsoluteHeight();
      float scale = Math.min(height / HEIGHT_BLOCKS, width / WIDTH_BLOCKS);
      // De pie en el centro de la caja.
      float feet = y + (height + 2.75F * scale) / 2.0F;
      Quaternionf pose = new Quaternionf().rotateZ((float)Math.PI);
      InventoryScreen.renderEntityInInventory(graphics, x + width / 2.0F, feet, scale, new Vector3f(), pose, null, nexus);
   }

   /** El estandarte en JSON; vacío es uno blanco liso, y null que la casilla no trae nexo. */
   private String banner() {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player == null) {
         return null;
      }

      AbstractContainerMenu menu = minecraft.player.containerMenu;
      if (this.slot < 0 || this.slot >= menu.slots.size()) {
         return null;
      }

      ItemStack stack = menu.getSlot(this.slot).getItem();
      CustomData data = stack.get(DataComponents.CUSTOM_DATA);
      if (data == null) {
         return null;
      }

      CompoundTag tag = data.copyTag();
      return tag.contains(BANNER, Tag.TAG_STRING) ? tag.getString(BANNER) : null;
   }

   private static NexusEntity dummy() {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level == null) {
         return null;
      }

      if (dummy == null || dummyLevel != minecraft.level) {
         dummy = CompanyEntities.NEXUS.get().create(minecraft.level);
         dummyLevel = minecraft.level;
      }

      return dummy;
   }
}
