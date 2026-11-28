package com.warmod.mixin.client;

import com.warmod.classes.ClassClientState;
import com.warmod.classes.PlayerClass;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * La barra de maná está siempre puesta para el mago y solo cuando hace falta para los demás.
 *
 * <p>Iron's Spellbooks tiene un ajuste para esto, {@code manaBarDisplay}, pero es uno solo para todo
 * el mundo. La mitad del trabajo la hace ese ajuste puesto en {@code Contextual} —que es como se
 * comportan el guerrero y el ingeniero, la barra aparece solo al empuñar algo mágico o al no estar el
 * maná al máximo—, y esta clase añade la otra mitad: para el mago, siempre.
 *
 * <p>Va sobre {@code shouldShowManaBar}, que es público, estático y con nombre estable.
 *
 * <p>Solo decide si se pinta una barra, así que un cliente que mintiera sobre su clase no se saltaría
 * nada: las restricciones de verdad las resuelve el servidor.
 */
@Mixin(targets = "io.redspace.ironsspellbooks.gui.overlays.ManaBarOverlay", remap = false)
public class ManaBarMixin {
   @Inject(method = "shouldShowManaBar", at = @At("HEAD"), cancellable = true, remap = false)
   private static void warmod$alwaysForMages(Player player, CallbackInfoReturnable<Boolean> cir) {
      if (ClassClientState.is(PlayerClass.MAGE)) {
         cir.setReturnValue(true);
      }
   }
}
