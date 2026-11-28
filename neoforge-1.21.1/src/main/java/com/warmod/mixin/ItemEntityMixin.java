package com.warmod.mixin;

import com.warmod.war.WarTicker;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vuelve indestructible el estandarte de guerra tirado en el suelo. Todo lo que destruye un objeto
 * —fuego, lava, cactus, explosiones— pasa por {@code hurt}, así que cortarlo ahí lo cubre de una
 * vez; lo demás evita que llegue a prenderse siquiera.
 *
 * <p>En 26.1 el método era {@code hurtServer(ServerLevel, DamageSource, float)}; en 1.21.1 todavía
 * es {@code hurt(DamageSource, float)}. El tercer gancho del original, {@code ignoreExplosion}, vive
 * en {@link net.minecraft.world.entity.Entity} y no en {@code ItemEntity}, así que se ha separado a
 * {@link EntityExplosionMixin}: un mixin no puede inyectar en un método que su objetivo hereda sin
 * sobrescribir.
 */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {
   @Shadow
   public abstract ItemStack getItem();

   @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
   private void warmod$warBannerTakesNoDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
      if (WarTicker.isWarBannerItem(this.getItem())) {
         cir.setReturnValue(false);
      }
   }

   @Inject(method = "fireImmune", at = @At("HEAD"), cancellable = true)
   private void warmod$warBannerDoesNotBurn(CallbackInfoReturnable<Boolean> cir) {
      if (WarTicker.isWarBannerItem(this.getItem())) {
         cir.setReturnValue(true);
      }
   }
}
