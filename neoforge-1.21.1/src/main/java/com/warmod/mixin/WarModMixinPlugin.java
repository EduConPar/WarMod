package com.warmod.mixin;

import java.util.List;
import java.util.Set;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Serene Seasons es una dependencia opcional (ver "optional" en neoforge.mods.toml). Los mixins que
 * apuntan a sus clases no se pueden aplicar nunca si el mod no está instalado, porque la clase
 * objetivo no existiría. Esto lo decide con la lista de mods que FML ya ha descubierto, en vez de
 * depender del orden de carga de clases.
 *
 * <p>Se usa {@link LoadingModList} y no {@code ModList} a propósito: cuando se aplican los mixins la
 * carga todavía no ha terminado y {@code ModList} aún no existe.
 *
 * <p>Antes también gateaba los mixins de Camerapture; ese compat se eliminó al portar a 26.1, porque
 * su PictureItem ya no tiene el concepto de "copiado por" al que se enganchaba.
 */
public class WarModMixinPlugin implements IMixinConfigPlugin {
   @Override
   public void onLoad(String mixinPackage) {
   }

   @Override
   public String getRefMapperConfig() {
      return null;
   }

   @Override
   public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
      // Cosmetic Armor Reworked es opcional: su pantalla solo existe si está instalado.
      if (targetClassName.startsWith("lain.mods.cos.")) {
         return LoadingModList.get().getModFileById("cosmeticarmorreworkedforked") != null;
      }

      // Sable (Create Aeronautics) es opcional: sin él no hay naves a las que subir el nexo.
      if (targetClassName.startsWith("dev.ryanhcode.sable.")) {
         return LoadingModList.get().getModFileById("sable") != null;
      }

      // Streams Reflowing es opcional: el parche de rendimiento solo tiene sentido si está.
      if (targetClassName.startsWith("dev.streamsreflowing.")) {
         return LoadingModList.get().getModFileById("streamsreflowing") != null;
      }

      if (targetClassName.startsWith("sereneseasons.")) {
         return LoadingModList.get().getModFileById("sereneseasons") != null;
      }


      // La barra de maná es de Iron's Spellbooks, que tampoco es dependencia.
      if (mixinClassName.endsWith("ManaBarMixin")) {
         return LoadingModList.get().getModFileById("irons_spellbooks") != null;
      }

      // El HUD de combate de Epic Fight solo se puede tocar si Epic Fight está: su clase es el objetivo.
      if (mixinClassName.endsWith("SkillBookMixin")
         || mixinClassName.endsWith("PassiveSkillLimitMixin")
         || mixinClassName.endsWith("PassiveSkillStatsMixin")
         || mixinClassName.endsWith("PassiveContainerFilterMixin")
         || mixinClassName.endsWith("SkillBookScreenMixin")
         || mixinClassName.endsWith("AttackResultGuardMixin")) {
         return LoadingModList.get().getModFileById("epicfight") != null;
      }

      if (mixinClassName.endsWith("BattleModeGuiMixin") || mixinClassName.endsWith("ModeSwitchMessageMixin")
         || mixinClassName.endsWith("ClimbHotbarMixin")) {
         return LoadingModList.get().getModFileById("epicfight") != null;
      }

      return true;
   }

   @Override
   public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
   }

   @Override
   public List<String> getMixins() {
      return null;
   }

   @Override
   public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
   }

   @Override
   public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
   }
}
