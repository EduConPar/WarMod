package com.warmod.mixin;

import com.warmod.war.WarTicker;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Última barrera del estandarte de captura: nadie le quita el bloque mientras la bandera esté plantada.
 *
 * <p>Las protecciones anteriores tapaban cada vía por separado —romperlo a mano, las explosiones de
 * vanilla, las del mod de explosiones— y aun así se colaban mecánicas nuevas: el mod de fuego, por
 * ejemplo, tiene los estandartes en su lista de bloques que arden y los borra con {@code breakBlock}.
 * Cerrar aquí cubre de golpe cualquier mod que quite el bloque por la vía normal, sin tener que ir
 * persiguiéndolos uno a uno.
 *
 * <p>El coste es nulo mientras no haya captura en marcha: {@link WarTicker#isProtectedBannerBlock}
 * sale a la primera comprobación.
 */
@Mixin(Level.class)
public abstract class WorldMixin {
   @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z", at = @At("HEAD"), cancellable = true)
   private void warmod$keepCaptureBanner(BlockPos pos, boolean drop, Entity breaker, int maxUpdateDepth, CallbackInfoReturnable<Boolean> cir) {
      if (this.warmod$isProtected(pos)) {
         cir.setReturnValue(false);
      }
   }

   @Inject(method = "removeBlock", at = @At("HEAD"), cancellable = true)
   private void warmod$keepCaptureBannerOnRemove(BlockPos pos, boolean move, CallbackInfoReturnable<Boolean> cir) {
      if (this.warmod$isProtected(pos)) {
         cir.setReturnValue(false);
      }
   }

   private boolean warmod$isProtected(BlockPos pos) {
      return (Object)this instanceof ServerLevel level && WarTicker.isProtectedBannerBlock(level, pos);
   }
}
