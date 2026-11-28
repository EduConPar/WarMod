package com.warmod.mixin;

import com.warmod.classes.ClassRules;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * La armadura cosmética no entra en los huecos de armadura de verdad del inventario.
 *
 * <p>{@code ArmorSlot} es de paquete, por eso va por nombre. Cortar aquí cubre a la vez el clic, el
 * arrastre y el shift+clic, porque vanilla pregunta a {@code mayPlace} antes de soltar nada en un hueco.
 */
@Mixin(targets = "net.minecraft.world.inventory.ArmorSlot")
public abstract class CosmeticArmorSlotMixin {
   @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
   private void warmod$noCosmeticInArmorSlot(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
      if (ClassRules.isCosmeticArmour(stack)) {
         cir.setReturnValue(false);
      }
   }
}
