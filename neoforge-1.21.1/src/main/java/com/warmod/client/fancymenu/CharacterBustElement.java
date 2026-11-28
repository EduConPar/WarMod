package com.warmod.client.fancymenu;

import com.warmod.api.CharacterPreview;
import com.warmod.client.CharacterSlotsClient;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Busto de un personaje: la skin del jugador, de pecho para arriba, con lo que llevaba ese personaje.
 *
 * <p>Dibuja una copia del jugador que no está en el mundo, para poder vestirla con lo de cada hueco
 * sin tocar al jugador de verdad, y la recorta a la caja del elemento: el tamaño se calcula para que
 * la cabeza y el pecho la llenen.
 */
public class CharacterBustElement extends AbstractElement {
   /**
    * Tamaño: la altura de la caja equivale a estos bloques. Más grande, figura más pequeña. El hueco que
    * sobra queda encima de la cabeza.
    */
   private static final float BOX_BLOCKS = 2.0F;
   /**
    * Cuánto cuerpo se ve, de la coronilla hacia abajo, en bloques: el borde de abajo de la caja corta
    * siempre por aquí, pegado al borde del papel, sea cual sea el tamaño.
    */
   private static final float BODY_SHOWN = 1.38F;
   /** Giro hacia un lado, en grados, para que no salga totalmente de frente. */
   private static final float TURN = 20.0F;
   /** Inclinación de toda la figura hacia delante o atrás, en grados (la «vertical tilt» de FancyMenu). */
   private static final float TILT = -6.0F;
   /** Cuánto puede girar la cabeza siguiendo al ratón, en grados, a los lados y arriba o abajo. */
   private static final float MAX_HEAD_YAW = 40.0F;
   private static final float MAX_HEAD_PITCH = 25.0F;
   /** Rapidez con la que la cabeza alcanza su objetivo: fracción del camino por segundo, más o menos. */
   private static final float HEAD_SPEED = 10.0F;

   private static com.warmod.client.BustMannequin dummy;
   private static ClientLevel dummyLevel;

   private final int slot;
   /** Hacia dónde mira la cabeza ahora, para moverla suave y no a saltos. */
   private float headYaw;
   private float headPitch;
   private long lastFrame;

   public CharacterBustElement(ElementBuilder<?, ?> builder, int slot) {
      super(builder);
      this.slot = slot;
   }

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
      if (!this.shouldRender()) {
         return;
      }

      CharacterPreview preview = CharacterSlotsClient.get(this.slot);
      boolean taken = preview != null && CharacterPreview.TAKEN.equals(preview.state());
      // En el editor se dibuja igual, sin nada puesto, para poder colocarlo.
      if (!taken && !isEditor()) {
         return;
      }

      RemotePlayer body = dummy();
      if (body == null) {
         return;
      }

      dress(body, taken ? preview : null);
      int x = this.getAbsoluteX();
      int y = this.getAbsoluteY();
      int width = this.getAbsoluteWidth();
      int height = this.getAbsoluteHeight();
      float scale = height / BOX_BLOCKS;
      // La coronilla, para que el corte de abajo caiga siempre en el mismo sitio del cuerpo. Los pies quedan
      // fuera de la caja por abajo y se recortan.
      float headTop = y + height - scale * BODY_SHOWN;
      float feet = headTop + scale * body.getBbHeight();

      this.followMouse(x + width / 2.0F, headTop + scale * 0.25F, mouseX, mouseY,
         mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height);

      // Idle: Minecraft balancea los brazos con la edad de la entidad, y esta, fuera del mundo, no envejece.
      // Cada hueco va desfasado para que no se muevan todos a la vez.
      body.tickCount = (int)(net.minecraft.Util.getMillis() / 50L) + this.slot * 37;

      body.yBodyRot = 180.0F + TURN;
      body.yBodyRotO = body.yBodyRot;
      body.setYRot(body.yBodyRot + this.headYaw);
      body.yRotO = body.getYRot();
      body.setXRot(this.headPitch);
      body.xRotO = this.headPitch;
      body.yHeadRot = body.getYRot();
      body.yHeadRotO = body.yHeadRot;
      if (com.warmod.WarMod.epicFightLoaded) {
         try {
            com.warmod.compat.EpicFightCompat.alignRenderYaw(body, body.getYRot());
         } catch (Throwable t) {
            // Sin el giro de Epic Fight el busto sale de espaldas, pero sale.
         }
      }

      graphics.enableScissor(x, y, x + width, y + height);
      try {
         Quaternionf tilt = new Quaternionf().rotateX(TILT * (float)(Math.PI / 180.0));
         Quaternionf pose = new Quaternionf().rotateZ((float)Math.PI).mul(tilt);
         InventoryScreen.renderEntityInInventory(graphics, x + width / 2.0F, feet, scale, new Vector3f(), pose, tilt, body);
      } finally {
         graphics.disableScissor();
      }
   }

   /**
    * Con el ratón encima, la cabeza mira hacia él (la misma cuenta que el inventario de Minecraft); si
    * no, vuelve al frente. En los dos casos se acerca poco a poco, según el tiempo entre fotogramas.
    */
   private void followMouse(float headX, float headY, int mouseX, int mouseY, boolean hovered) {
      float targetYaw = 0.0F;
      float targetPitch = 0.0F;
      if (hovered) {
         targetYaw = net.minecraft.util.Mth.clamp((float)Math.toDegrees(Math.atan((headX - mouseX) / 40.0F)) * 1.2F, -MAX_HEAD_YAW, MAX_HEAD_YAW);
         targetPitch = net.minecraft.util.Mth.clamp((float)-Math.toDegrees(Math.atan((headY - mouseY) / 40.0F)) * 0.6F, -MAX_HEAD_PITCH, MAX_HEAD_PITCH);
      }

      long now = net.minecraft.Util.getMillis();
      float seconds = this.lastFrame == 0L ? 1.0F : Math.min((now - this.lastFrame) / 1000.0F, 0.25F);
      this.lastFrame = now;
      float step = Math.min(1.0F, seconds * HEAD_SPEED);
      this.headYaw += (targetYaw - this.headYaw) * step;
      this.headPitch += (targetPitch - this.headPitch) * step;
   }

   /** Una copia del jugador fuera del mundo, con su skin. Se rehace al cambiar de mundo. */
   private static com.warmod.client.BustMannequin dummy() {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.level == null || minecraft.player == null) {
         return null;
      }

      if (dummy == null || dummyLevel != minecraft.level) {
         // UUID propio y no el del jugador: Cosmetic Armor busca el disfraz por UUID, y con el del jugador
         // todos los bustos llevarían el disfraz del personaje que está jugando. La skin se toma aparte.
         com.mojang.authlib.GameProfile profile = new com.mojang.authlib.GameProfile(
            java.util.UUID.nameUUIDFromBytes(("warmod-busto:" + minecraft.player.getUUID()).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
            minecraft.player.getGameProfile().getName()
         );
         dummy = new com.warmod.client.BustMannequin(minecraft.level, profile);
         dummyLevel = minecraft.level;
      }

      dummy.copyLayersFrom(minecraft.player);

      return dummy;
   }

   private static void dress(RemotePlayer body, CharacterPreview preview) {
      body.setItemSlot(EquipmentSlot.HEAD, preview == null ? ItemStack.EMPTY : preview.head().copy());
      body.setItemSlot(EquipmentSlot.CHEST, preview == null ? ItemStack.EMPTY : preview.chest().copy());
      body.setItemSlot(EquipmentSlot.LEGS, preview == null ? ItemStack.EMPTY : preview.legs().copy());
      body.setItemSlot(EquipmentSlot.FEET, preview == null ? ItemStack.EMPTY : preview.feet().copy());
      body.setItemSlot(EquipmentSlot.MAINHAND, preview == null ? ItemStack.EMPTY : preview.mainHand().copy());
      body.setItemSlot(EquipmentSlot.OFFHAND, preview == null ? ItemStack.EMPTY : preview.offHand().copy());
   }
}
