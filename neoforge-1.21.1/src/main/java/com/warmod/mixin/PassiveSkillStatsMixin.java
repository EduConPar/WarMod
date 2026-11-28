package com.warmod.mixin;

import com.warmod.WarMod;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.SkillCategories;

/**
 * Las pasivas de Epic Fight se quedan en su habilidad: nada de vida, stamina ni otras estadísticas de regalo
 * por llevarlas equipadas.
 *
 * <p>Cada habilidad guarda un mapa de modificadores de atributo que {@code Skill.onInitiate} le aplica al
 * jugador al equiparla y {@code onRemoved} le quita. Salen de {@code attribute_modifiers} en
 * {@code data/epicfight/skill_parameters/<habilidad>.json}: Endurance da +2 de vida y +4 de stamina,
 * Berserker +6 de stamina, Adaptive Skin +6 de vida… Vaciando ese mapa la habilidad sigue haciendo lo suyo
 * —la resistencia de Adaptive Skin, el daño de Berserker— y deja de tocar las estadísticas.
 *
 * <p>Se vacía en dos sitios: al construir la habilidad, por si sus modificadores vienen del código, y al leer
 * sus parámetros, que es de donde salen de verdad y se vuelven a leer con cada {@code /reload}. Esto no es un
 * datapack que pise esos ficheros a propósito: así los demás valores siguen siendo los de Epic Fight, tal y
 * como los deje cada versión.
 *
 * <p>Solo las pasivas. Las activas, las esquivas y las de arma se quedan como están.
 */
@Mixin(value = Skill.class, remap = false)
public abstract class PassiveSkillStatsMixin {
   @Shadow
   @Final
   private Map<Holder<Attribute>, AttributeModifier> attributes;

   @Inject(method = "<init>", at = @At("TAIL"), require = 0)
   private void warmod$stripOnBuild(CallbackInfo ci) {
      this.warmod$strip();
   }

   @Inject(method = "loadDatapackParameters", at = @At("TAIL"), require = 0)
   private void warmod$stripOnLoad(CompoundTag parameters, CallbackInfo ci) {
      this.warmod$strip();
   }

   private void warmod$strip() {
      if (WarMod.config != null && !WarMod.config.epicFightPassivesNoBonusStats) {
         return;
      }

      Skill self = (Skill)(Object)this;
      if (self.getCategory() != SkillCategories.PASSIVE || this.attributes.isEmpty()) {
         return;
      }

      // Al arrancar todavía no hay config leída para las primeras habilidades; el caso normal es que sí.
      WarMod.LOGGER.debug("Epic Fight: la pasiva {} pierde sus {} modificadores de atributo", self.getRegistryName(), this.attributes.size());
      this.attributes.clear();
   }
}
