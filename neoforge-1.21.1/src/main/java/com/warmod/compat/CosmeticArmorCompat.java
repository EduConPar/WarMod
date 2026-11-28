package com.warmod.compat;

import com.warmod.WarMod;
import java.lang.reflect.Method;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * Vestir el hueco cosmético de Cosmetic Armor Reworked.
 *
 * <p>Ese mod no usa Curios pese a lo que se lee por ahí: lleva su propio inventario de cuatro huecos
 * y lo expone en {@code lain.mods.cos.api.CosArmorAPI}. Escribir ahí dispara su propio aviso de
 * cambio, que es quien sincroniza con el cliente, así que no hay que mandar ningún paquete.
 *
 * <p>Va por reflexión y no por dependencia de compilación a propósito: son dos llamadas contra una
 * API de dos métodos, y atar el build de warMod a un fork que se mueve por dos llamadas sale caro
 * para lo que se gana. Si algún día hiciera falta más de esto, el cambio es meterlo en {@code libs/}
 * como Epic Fight y borrar toda la reflexión de aquí.
 *
 * <p>Sin el mod instalado, {@link #available()} devuelve false y quien llama reparte al inventario.
 */
public final class CosmeticArmorCompat {
   private static final String MOD_ID = "cosmeticarmorreworkedforked";

   private static boolean resolved;
   private static Method getCAStacks;
   private static Method setStackInSlot;
   private static Method getStackInSlot;

   private CosmeticArmorCompat() {
   }

   /** ¿Se puede vestir el hueco cosmético en este servidor? */
   public static synchronized boolean available() {
      if (!resolved) {
         resolved = true;
         resolve();
      }

      return getCAStacks != null && setStackInSlot != null;
   }

   private static void resolve() {
      if (!net.neoforged.fml.ModList.get().isLoaded(MOD_ID)) {
         return;
      }

      try {
         Class<?> api = Class.forName("lain.mods.cos.api.CosArmorAPI");
         Class<?> stacks = Class.forName("lain.mods.cos.api.inventory.CAStacksBase");
         getCAStacks = api.getMethod("getCAStacks", java.util.UUID.class);
         setStackInSlot = stacks.getMethod("setStackInSlot", int.class, ItemStack.class);
         getStackInSlot = stacks.getMethod("getStackInSlot", int.class);
      } catch (Throwable t) {
         getCAStacks = null;
         setStackInSlot = null;
         WarMod.LOGGER.warn(
            "Cosmetic Armor Reworked está instalado pero su API no es la esperada; el equipo cosmético irá al inventario",
            t
         );
      }
   }

   /** Lo que lleva ahora en ese hueco cosmético; vacío si no se puede saber. */
   public static ItemStack worn(ServerPlayer player, EquipmentSlot slot) {
      if (!available() || getStackInSlot == null || slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
         return ItemStack.EMPTY;
      }

      try {
         Object stacks = getCAStacks.invoke(null, player.getUUID());
         return stacks == null ? ItemStack.EMPTY : (ItemStack)getStackInSlot.invoke(stacks, slot.getIndex());
      } catch (Throwable t) {
         return ItemStack.EMPTY;
      }
   }

   /**
    * Pone la pieza en el hueco cosmético que le toca.
    *
    * <p>El índice es el mismo que usa el inventario de armadura de vanilla —botas 0, grebas 1, peto 2,
    * casco 3—, que es justo la correspondencia que hace ese mod al dibujar.
    *
    * @return false si no se pudo, para que quien llama se lo dé al inventario en vez de perderlo.
    */
   public static boolean wear(ServerPlayer player, EquipmentSlot slot, ItemStack stack) {
      if (!available() || slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
         return false;
      }

      try {
         Object stacks = getCAStacks.invoke(null, player.getUUID());
         if (stacks == null) {
            return false;
         }

         setStackInSlot.invoke(stacks, slot.getIndex(), stack);
         return true;
      } catch (Throwable t) {
         WarMod.LOGGER.error("No se pudo vestir el hueco cosmético de {}", player.getGameProfile().getName(), t);
         return false;
      }
   }
}
