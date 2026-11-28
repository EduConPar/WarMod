package com.warmod.mixin.client;

import com.warmod.WarMod;
import com.warmod.i18n.Msg;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.client.gui.screen.SkillBookScreen;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.skill.SkillCategories;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.SkillSlot;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.skill.PlayerSkills;
import yesman.epicfight.world.gamerule.EpicFightGameRules;

/**
 * Impide aprender una pasiva de más desde el libro, en el momento en que se pulsa «Learn».
 *
 * <p>Es el punto que hacía falta, y costó dar con él. Rechazar el paquete en el servidor no bastaba
 * porque {@code acquireSkillTo} hace las cosas en este orden:
 *
 * <pre>
 *   container.setSkill(skill);   // se la pone en LOCAL
 *   ...
 *   CPChangeSkill                // y después avisa al servidor
 * </pre>
 *
 * <p>Así que cancelar el paquete impedía que cuajara de verdad, pero no deshacía lo que el cliente ya
 * se había aplicado: salía el aviso y la habilidad se quedaba puesta igual. Cortando aquí, en la
 * cabecera, no llega a pasar ninguna de las dos cosas.
 *
 * <p>Solo se frena <b>ocupar un hueco vacío</b> estando ya en el tope; sustituir una pasiva por otra
 * no sube la cuenta y se deja pasar.
 *
 * <p>Sigue estando la comprobación del servidor, que es la que manda de verdad: esto es la interfaz.
 */
@Mixin(value = SkillBookScreen.class, remap = false)
public abstract class SkillBookScreenMixin {
   @Inject(method = "acquireSkillTo", at = @At("HEAD"), cancellable = true, remap = false)
   private void warmod$passiveLimit(SkillContainer container, CallbackInfo ci) {
      // Con las habilidades solo en el árbol, el libro es de consulta: en creativo se abre, pero no enseña.
      if (com.warmod.skills.SkillBookLoot.enabled()) {
         Minecraft client = Minecraft.getInstance();
         if (client.player != null) {
            client.player.displayClientMessage(Msg.err("warmod.skills.err.book_disabled"), true);
         }

         ci.cancel();
         return;
      }

      if (WarMod.config == null || !WarMod.config.epicFightEnforcePassiveLimit || container == null) {
         return;
      }

      SkillSlot target = container.getSlot();
      if (target == null || target.category() != SkillCategories.PASSIVE || !(target instanceof SkillSlots)) {
         return;
      }

      Minecraft client = Minecraft.getInstance();
      if (client.player == null || client.level == null) {
         return;
      }

      LocalPlayerPatch patch = EpicFightCapabilities.getEntityPatch(client.player, LocalPlayerPatch.class);
      if (patch == null) {
         return;
      }

      PlayerSkills skills = patch.getPlayerSkills();
      if (skills == null || !skills.getSkillContainerFor(target).isEmpty()) {
         return;
      }

      int limit = EpicFightGameRules.MAX_PASSIVE_SKILLS.getRuleValue(client.level);
      int equipped = 0;
      for (SkillSlot slot : SkillSlot.ENUM_MANAGER.universalValues()) {
         if (slot.category() == SkillCategories.PASSIVE && slot instanceof SkillSlots
            && !skills.getSkillContainerFor(slot).isEmpty()) {
            equipped++;
         }
      }

      if (equipped >= limit) {
         client.player.displayClientMessage(Msg.err("warmod.class.passive_limit", limit), false);
         ci.cancel();
      }
   }
}
