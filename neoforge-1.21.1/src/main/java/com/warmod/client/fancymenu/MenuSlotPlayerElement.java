package com.warmod.client.fancymenu;

import com.warmod.client.MemberMannequin;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Un jugador de cuerpo entero: la cabeza de la casilla {@code menu_slot} dice quién es (de ahí sale su
 * skin) y las seis siguientes lo que lleva puesto (cabeza, pecho, piernas, pies, mano y mano izquierda).
 * La cabeza sigue al ratón, como en el inventario. Lo usa el apartado de miembros del libro.
 */
public class MenuSlotPlayerElement extends AbstractElement {
   private static final EquipmentSlot[] EQUIPMENT = {
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
   };
   /** Cuánto mide la caja en bloques: el jugador (1,8) y un poco de aire. */
   private static final float BOX_BLOCKS = 2.05F;
   private static final float TURN = 20.0F;

   private static MemberMannequin dummy;
   private static ClientLevel dummyLevel;
   private static java.util.UUID dummyFor;

   /** La casilla de la cabeza, con el mismo número que {@code /pantalla clic}. */
   public int slot;
   private float headYaw;
   private float headPitch;

   public MenuSlotPlayerElement(ElementBuilder<?, ?> builder) {
      super(builder);
   }

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
      if (!this.shouldRender()) {
         return;
      }

      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player == null || minecraft.level == null) {
         return;
      }

      AbstractContainerMenu menu = minecraft.player.containerMenu;
      ResolvableProfile profile = null;
      if (!isEditor()) {
         if (this.slot < 0 || this.slot + EQUIPMENT.length >= menu.slots.size()) {
            return;
         }

         profile = menu.getSlot(this.slot).getItem().get(DataComponents.PROFILE);
         if (profile == null) {
            return;
         }
      }

      java.util.UUID who = profile == null ? minecraft.player.getUUID() : profile.id().orElse(minecraft.player.getUUID());
      MemberMannequin body = dummy(minecraft.level, who);
      if (profile != null) {
         body.setProfile(profile);
      }

      for (int i = 0; i < EQUIPMENT.length; i++) {
         ItemStack worn = isEditor() ? ItemStack.EMPTY : menu.getSlot(this.slot + 1 + i).getItem();
         body.setItemSlot(EQUIPMENT[i], worn.copy());
      }

      int x = this.getAbsoluteX();
      int y = this.getAbsoluteY();
      int width = this.getAbsoluteWidth();
      int height = this.getAbsoluteHeight();
      float scale = height / BOX_BLOCKS;
      float feet = y + height - scale * 0.1F;
      this.followMouse(x + width / 2.0F, feet - scale * 1.6F, mouseX, mouseY);
      body.tickCount = (int)(net.minecraft.Util.getMillis() / 50L);
      body.yBodyRot = 180.0F + TURN;
      body.yBodyRotO = body.yBodyRot;
      body.setYRot(body.yBodyRot + this.headYaw);
      body.yRotO = body.getYRot();
      body.setXRot(this.headPitch);
      body.xRotO = this.headPitch;
      body.yHeadRot = body.getYRot();
      body.yHeadRotO = body.yHeadRot;

      graphics.enableScissor(x, y, x + width, y + height);
      try {
         InventoryScreen.renderEntityInInventory(graphics, x + width / 2.0F, feet, scale, new Vector3f(),
            new Quaternionf().rotateZ((float)Math.PI), null, body);
      } finally {
         graphics.disableScissor();
      }
   }

   /** La cabeza mira hacia el ratón, como en el inventario. */
   private void followMouse(float headX, float headY, int mouseX, int mouseY) {
      this.headYaw = net.minecraft.util.Mth.clamp((float)Math.toDegrees(Math.atan((headX - mouseX) / 40.0F)) * 1.2F, -40.0F, 40.0F);
      this.headPitch = net.minecraft.util.Mth.clamp((float)-Math.toDegrees(Math.atan((headY - mouseY) / 40.0F)) * 0.6F, -25.0F, 25.0F);
   }

   private static MemberMannequin dummy(ClientLevel level, java.util.UUID who) {
      if (dummy == null || dummyLevel != level || !who.equals(dummyFor)) {
         com.mojang.authlib.GameProfile profile = new com.mojang.authlib.GameProfile(
            java.util.UUID.nameUUIDFromBytes(("warmod-miembro:" + who).getBytes(java.nio.charset.StandardCharsets.UTF_8)), "");
         dummy = new MemberMannequin(level, profile);
         dummyLevel = level;
         dummyFor = who;
      }

      return dummy;
   }
}
