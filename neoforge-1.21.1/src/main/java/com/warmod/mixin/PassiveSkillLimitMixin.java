package com.warmod.mixin;

import com.warmod.WarMod;
import com.warmod.i18n.Msg;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.network.client.CPChangeSkill;
import yesman.epicfight.skill.SkillCategories;
import yesman.epicfight.skill.SkillSlot;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.skill.PlayerSkills;
import yesman.epicfight.world.gamerule.EpicFightGameRules;

/**
 * Hace cumplir de verdad el límite de habilidades pasivas.
 *
 * <p>Epic Fight tiene la regla de juego {@code maxPassiveSkills}, pero <b>solo la comprueba en una de
 * las tres vías</b> por las que su pantalla equipa una habilidad: la mira {@code equipPassive}, el
 * botón que reparte sola, y no la miran ni el clic sobre un hueco concreto ni
 * {@code EquipSkillButton}. Como además el servidor acepta el paquete sin validar nada, la regla se
 * podía dejar en 3 y seguir llenando los dieciséis huecos.
 *
 * <p>Por eso esto va en el servidor y no en la pantalla: da igual cuántas vías tenga el cliente, o si
 * alguien se salta la pantalla entera, porque todas acaban mandando el mismo paquete.
 *
 * <p>El mixin es una <b>interfaz</b> y no una clase porque su objetivo lo es: Mixin exige que
 * coincidan, y con una clase el arranque se cae con «@Mixin target type mismatch».
 *
 * <p>Solo se rechaza <b>ocupar un hueco que estaba vacío</b> estando ya en el límite. Cambiar la
 * habilidad de un hueco que ya estaba lleno no sube la cuenta, así que se deja pasar: si no, quien
 * llegara al tope no podría volver a tocar lo que tiene.
 */
@Mixin(targets = "yesman.epicfight.network.EpicFightServerBoundPayloadHandler", remap = false)
public interface PassiveSkillLimitMixin {
   @Inject(method = "handleChangeSkill", at = @At("HEAD"), cancellable = true, remap = false)
   private static void warmod$enforcePassiveLimit(CPChangeSkill packet, IPayloadContext context, CallbackInfo ci) {
      if (WarMod.config == null || !WarMod.config.epicFightEnforcePassiveLimit) {
         return;
      }

      if (!(context.player() instanceof ServerPlayer player)) {
         return;
      }

      SkillSlot target = packet.skillSlot();
      if (target == null || target.category() != SkillCategories.PASSIVE || !(target instanceof SkillSlots)) {
         return;
      }

      ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
      if (patch == null) {
         return;
      }

      PlayerSkills skills = patch.getPlayerSkills();
      if (skills == null || !skills.getSkillContainerFor(target).isEmpty()) {
         // El hueco ya estaba ocupado: sustituir no sube la cuenta.
         return;
      }

      int limit = EpicFightGameRules.MAX_PASSIVE_SKILLS.getRuleValue(player.level());
      int equipped = 0;
      for (SkillSlot slot : SkillSlot.ENUM_MANAGER.universalValues()) {
         if (slot.category() == SkillCategories.PASSIVE && slot instanceof SkillSlots
            && !skills.getSkillContainerFor(slot).isEmpty()) {
            equipped++;
         }
      }

      if (equipped >= limit) {
         player.sendSystemMessage(Msg.err("warmod.class.passive_limit", limit));
         ci.cancel();
      }
   }
}
