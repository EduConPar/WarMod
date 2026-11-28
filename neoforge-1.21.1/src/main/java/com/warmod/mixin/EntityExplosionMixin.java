package com.warmod.mixin;

import com.warmod.war.WarTicker;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Explosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * La parte de {@link ItemEntityMixin} que en 1.21.1 no cabe en {@code ItemEntity}: el estandarte de
 * guerra tirado tampoco lo mueve ni lo destruye una explosión.
 *
 * <p>El objetivo es {@link Entity} porque es quien declara {@code ignoreExplosion}: en 1.21.1
 * {@code ItemEntity} no lo sobrescribe, y un mixin solo puede inyectar en métodos que su clase
 * objetivo declare. La comprobación de tipo va dentro, en la cabecera, y es lo bastante barata para
 * un método que solo se consulta al explotar algo.
 */
@Mixin(Entity.class)
public abstract class EntityExplosionMixin {
   @Inject(method = "ignoreExplosion", at = @At("HEAD"), cancellable = true)
   private void warmod$warBannerIgnoresBlast(Explosion explosion, CallbackInfoReturnable<Boolean> cir) {
      if ((Object)this instanceof ItemEntity item && WarTicker.isWarBannerItem(item.getItem())) {
         cir.setReturnValue(true);
      }
   }
}
