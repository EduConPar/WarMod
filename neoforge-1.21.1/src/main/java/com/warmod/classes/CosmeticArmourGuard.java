package com.warmod.classes;

import com.warmod.compat.CosmeticArmorCompat;
import com.warmod.i18n.Msg;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * La armadura cosmética solo se viste en los huecos cosméticos, nunca en los de armadura de verdad.
 *
 * <p>El inventario ya no deja soltarla ahí (ver {@code CosmeticArmorSlotMixin}) y aquí se corta el
 * clic derecho con la pieza en la mano, que la equipa sin pasar por ningún hueco. Por si aún así llega
 * alguna —un dispensador, otro mod, o piezas que alguien ya llevaba puestas de antes—, una vez por
 * segundo se saca de la armadura: al hueco cosmético si está libre, si no al inventario, y si tampoco
 * cabe, al suelo a sus pies.
 */
public final class CosmeticArmourGuard {
   private CosmeticArmourGuard() {
   }

   public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
      if (ClassRules.isCosmeticArmour(event.getItemStack())) {
         event.setCanceled(true);
         event.setCancellationResult(InteractionResult.FAIL);
         if (event.getEntity() instanceof ServerPlayer player) {
            player.sendSystemMessage(Msg.err("warmod.class.cosmetic_slot_only"), true);
         }
      }
   }

   public static void tick(MinecraftServer server) {
      if (server.getTickCount() % 20 != 0) {
         return;
      }

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
               continue;
            }

            ItemStack worn = player.getItemBySlot(slot);
            if (!ClassRules.isCosmeticArmour(worn)) {
               continue;
            }

            ItemStack moved = worn.copy();
            player.setItemSlot(slot, ItemStack.EMPTY);
            if (CosmeticArmorCompat.worn(player, slot).isEmpty() && CosmeticArmorCompat.wear(player, slot, moved)) {
               player.sendSystemMessage(Msg.info("warmod.class.cosmetic_moved"), true);
               continue;
            }

            if (!player.getInventory().add(moved)) {
               player.drop(moved, false);
            }

            player.sendSystemMessage(Msg.err("warmod.class.cosmetic_slot_only"), true);
         }
      }
   }
}
