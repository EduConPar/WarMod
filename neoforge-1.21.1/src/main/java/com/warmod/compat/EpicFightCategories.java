package com.warmod.compat;

import java.util.Locale;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCapability;
import yesman.epicfight.world.capabilities.item.WeaponCategory;

/**
 * La categoría de arma de verdad, corrigiendo un olvido de Epic Fight.
 *
 * <p>En Epic Fight 21.17 el preset {@code epicfight:axe} monta el moveset de hacha, el colisionador y la
 * etiqueta {@code epicfight:axe}, pero <b>nunca llama a {@code category(...)}</b>. Todo lo que use ese
 * tipo —las hachas de vanilla, y las mazas, morgensterns y manguales de Epic Knights— sale con la
 * categoría por defecto, {@code fist}. Epic Fight lo lleva bien porque anima por moveset; warMod no,
 * porque el modo de combate y el coste de stamina van por categoría. Con {@code fist} esas armas ni
 * encendían el combate ni costaban nada.
 *
 * <p>La etiqueta sí es fiable, así que cuando la categoría dice {@code fist} se mira la etiqueta. El
 * pico y la pala <i>heredan</i> del preset de hacha y llevan también su etiqueta, así que las de
 * herramienta se miran primero: si no, un pico encendería el modo de combate.
 */
public final class EpicFightCategories {
   private static final String[] TOOLS = {"pickaxe", "shovel", "hoe"};

   private EpicFightCategories() {
   }

   /** La categoría efectiva, o {@code null} si el objeto no tiene capacidad. */
   public static WeaponCategory of(CapabilityItem capability) {
      if (capability == null) {
         return null;
      }

      WeaponCategory declared = capability.getWeaponCategory();
      if (declared != CapabilityItem.WeaponCategories.FIST || !(capability instanceof WeaponCapability weapon)) {
         return declared;
      }

      Set<ResourceLocation> tags = weapon.getTags();
      if (tags == null || tags.isEmpty()) {
         return declared;
      }

      for (String tool : TOOLS) {
         if (tags.contains(ResourceLocation.fromNamespaceAndPath("epicfight", tool))) {
            return byName(tool, declared);
         }
      }

      for (ResourceLocation tag : tags) {
         WeaponCategory fromTag = byName(tag.getPath(), null);
         if (fromTag != null && fromTag != CapabilityItem.WeaponCategories.FIST) {
            return fromTag;
         }
      }

      return declared;
   }

   /** Igual, en minúsculas y como texto: es como se escriben en la config. */
   public static String nameOf(CapabilityItem capability) {
      WeaponCategory category = of(capability);
      return category == null ? null : category.toString().toLowerCase(Locale.ROOT);
   }

   private static WeaponCategory byName(String name, WeaponCategory fallback) {
      try {
         WeaponCategory found = WeaponCategory.ENUM_MANAGER.get(name.toUpperCase(Locale.ROOT));
         return found == null ? fallback : found;
      } catch (RuntimeException e) {
         return fallback;
      }
   }
}
