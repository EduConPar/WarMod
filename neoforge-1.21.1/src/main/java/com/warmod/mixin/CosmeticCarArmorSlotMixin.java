package com.warmod.mixin;

import com.warmod.classes.ClassRules;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lo mismo que {@link CosmeticArmorSlotMixin}, pero en la pantalla de Cosmetic Armor Reworked.
 *
 * <p>Esa pantalla dibuja otra vez los cuatro huecos de armadura de verdad con su propia clase anónima
 * ({@code ContainerCosArmor$1}: la que avisa del equipo y respeta la maldición de ligadura), así que el
 * mixin de vanilla no la alcanza. Los huecos cosméticos son otra clase ({@code $3}) y no se tocan.
 */
@Mixin(targets = "lain.mods.cos.impl.inventory.ContainerCosArmor$1", remap = false)
public abstract class CosmeticCarArmorSlotMixin {
   @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true, remap = false)
   private void warmod$noCosmeticInArmorSlot(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
      if (ClassRules.isCosmeticArmour(stack)) {
         cir.setReturnValue(false);
      }
   }
}
