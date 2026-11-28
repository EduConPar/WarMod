package com.warmod.mixin;

import com.warmod.classes.ClassManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * La restricción de crafteo por clase: solo el ingeniero saca de la mesa objetos de Create.
 *
 * <p>El punto de corte es {@code clicked} y no {@code Slot#mayPickup}, que sería lo evidente, porque
 * {@code mayPickup} no cubre todas las formas de vaciar la casilla de resultado: el shift+clic va por
 * el {@code quickMoveStack} de cada menú, que no lo consulta, y lo mismo pasa con el intercambio por
 * tecla numérica. {@code clicked} es por donde pasan todas: es el único método que recibe cualquier
 * clic del jugador sobre cualquier contenedor, con el tipo de clic incluido.
 *
 * <p>Solo se mira {@link ResultSlot}, que es la casilla de resultado tanto de la mesa de crafteo como
 * de la cuadrícula 2×2 del inventario. Las máquinas automáticas de Create no pasan por aquí —no hay
 * jugador que haga clic—, así que una fábrica montada por el ingeniero sigue produciendo para todos.
 * Es una decisión, no un descuido: el crafteo a mano es lo que tiene dueño.
 */
@Mixin(AbstractContainerMenu.class)
public abstract class ClassCraftingMixin {
   @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
   private void warmod$classCraftGuard(int slotId, int button, ClickType clickType, Player player, CallbackInfo ci) {
      // Solo el servidor decide: el cliente no conoce las clases, y dejarle creer que puede coger el
      // objeto es lo normal — el servidor le devuelve el contenedor tal cual estaba.
      if (!(player instanceof ServerPlayer serverPlayer)) {
         return;
      }

      AbstractContainerMenu menu = (AbstractContainerMenu)(Object)this;
      if (slotId < 0 || slotId >= menu.slots.size()) {
         return;
      }

      Slot slot = menu.slots.get(slotId);
      if (!(slot instanceof ResultSlot) || slot.getItem().isEmpty()) {
         return;
      }

      if (!ClassManager.canCraft(serverPlayer, slot.getItem())) {
         // El contenedor se reenvía entero porque el cliente ya había pintado el clic como hecho.
         menu.sendAllDataToRemote();
         ci.cancel();
      }
   }
}
