package com.warmod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.utils.AttackResult;

/**
 * Tapa un fallo de Epic Fight que tumba el servidor entero: un golpe sin resultado.
 *
 * <p>{@code LivingEntityPatch.attack} no calcula el resultado del golpe, lo <i>recupera</i> del último
 * daño que registró. Si el objetivo es el mismo pero ese daño nunca llegó a apuntarse —porque el
 * objetivo murió en el golpe anterior de la misma animación—, devuelve un {@code AttackResult} con el
 * tipo a {@code null}, y {@code AttackAnimation.hurtCollidingEntities} lo usa sin mirar:
 * {@code NullPointerException} en el tick de la entidad, y el servidor se cae.
 *
 * <p>Se vio con un vindicator rematando a un jugador a mitad de combo: dos mensajes de muerte seguidos
 * y el crash seis milisegundos después. No tiene que ver con warMod ni con las armas de Epic Knights;
 * lo lanza el propio parche de mob de Epic Fight.
 *
 * <p>Un golpe contra un objetivo que ya no está es, a todos los efectos, un golpe fallado, así que eso
 * es lo que se devuelve. No se toca ningún caso en el que el resultado sí exista.
 */
@Mixin(targets = "yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch", remap = false)
public abstract class AttackResultGuardMixin {
   @Inject(method = "attack", at = @At("RETURN"), cancellable = true, remap = false)
   private void warmod$missInsteadOfNull(CallbackInfoReturnable<AttackResult> cir) {
      AttackResult result = cir.getReturnValue();
      if (result != null && result.resultType == null) {
         cir.setReturnValue(AttackResult.missed(0.0F));
      }
   }
}
