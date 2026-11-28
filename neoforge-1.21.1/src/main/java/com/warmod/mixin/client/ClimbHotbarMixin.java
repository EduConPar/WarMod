package com.warmod.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * En una escalera se puede cambiar de objeto con la rueda y tirarlo con la Q.
 *
 * <p>Epic Fight pone la animación de escalar ({@code biped/living/climb}) en estado {@code INACTION} todo
 * el rato, como si fuera un ataque, y con ese estado bloquea el cambio de hueco y la tecla de soltar
 * ({@code ControlEngine.isHotbarCyclingDisabled} e {@code isSwitchOrDropBlocked}). Escalar no es una
 * acción que se pueda estropear cambiando de objeto —la propia animación ya sabe guardarse las
 * herramientas a la espalda al cambiar—, así que mientras se está en algo trepable se levanta el bloqueo.
 * El que pone una habilidad al lanzarse ({@code hotbarLocked}) se respeta.
 */
@Mixin(targets = "yesman.epicfight.client.events.engine.ControlEngine", remap = false)
public abstract class ClimbHotbarMixin {
   @Shadow(remap = false)
   private boolean hotbarLocked;

   private static boolean warmod$climbing() {
      LocalPlayer player = Minecraft.getInstance().player;
      return player != null && player.onClimbable() && !player.onGround();
   }

   @Inject(method = "isHotbarCyclingDisabled", at = @At("HEAD"), cancellable = true, remap = false)
   private static void warmod$scrollOnLadders(CallbackInfoReturnable<Boolean> cir) {
      if (warmod$climbing()) {
         cir.setReturnValue(false);
      }
   }

   @Inject(method = "isSwitchOrDropBlocked", at = @At("HEAD"), cancellable = true, remap = false)
   private void warmod$dropOnLadders(CallbackInfoReturnable<Boolean> cir) {
      if (!this.hotbarLocked && warmod$climbing()) {
         cir.setReturnValue(false);
      }
   }
}
