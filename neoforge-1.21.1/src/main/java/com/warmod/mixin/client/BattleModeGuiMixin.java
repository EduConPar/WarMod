package com.warmod.mixin.client;

import com.warmod.WarMod;
import com.warmod.classes.ClassClientState;
import com.warmod.classes.PlayerClass;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lo que warMod le quita al HUD de combate de Epic Fight.
 *
 * <p>Dos cosas, y las dos por el mismo motivo: enseñar algo que no se puede usar o que ya dibuja otro
 * es peor que no enseñar nada.
 *
 * <ul>
 *   <li>La <b>barra de stamina</b>, porque la sustituye la rueda de {@code StaminaWheel}.</li>
 *   <li>El <b>icono de la habilidad especial del arma</b>, para quien no es guerrero: esa habilidad
 *       se le cancela al lanzarla, así que dejarle el indicador de carga puesto solo sirve para que
 *       la intente y no entienda por qué no sale.</li>
 * </ul>
 *
 * <p>Los dos son métodos públicos de Epic Fight, con nombre estable, así que basta con cancelarlos.
 * Es la diferencia con el intento de quitar la animación de «cansado» de Stamina Interactions
 * Reworked, que era un manejador renombrado por Mixin y no tenía a qué apuntar.
 */
@Mixin(targets = "yesman.epicfight.client.gui.BattleModeGui", remap = false)
public class BattleModeGuiMixin {
   @Inject(method = "renderStaminaBar", at = @At("HEAD"), cancellable = true, remap = false)
   private void warmod$hideVanillaStaminaBar(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
      if (WarMod.config != null && WarMod.config.staminaWheel) {
         ci.cancel();
      }
   }

   @Inject(method = "renderWeaponInnateSkill", at = @At("HEAD"), cancellable = true, remap = false)
   private void warmod$hideInnateSkillWhenForbidden(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
      if (WarMod.config != null
         && WarMod.config.epicFightWarriorOnlyWeaponSkills
         && !com.warmod.skills.SkillClientState.hasAccess(PlayerClass.WARRIOR)) {
         ci.cancel();
      }
   }
}
