package com.warmod.mixin.client;

import com.warmod.compat.season.SeasonColorBlend;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import sereneseasons.api.season.ISeasonColorProvider;
import sereneseasons.util.SeasonColorUtil;

/**
 * Serene Seasons only ever hands its grass/foliage/water colouring math a single,
 * constant-color SubSeason (or TropicalSeason) instance, which is why the world's
 * colors jump instantly the moment a SubSeason boundary is crossed. This swaps that
 * fixed provider for a continuous blend of the current and the next one, so the color
 * fades in over the course of the whole SubSeason instead of snapping at its end.
 *
 * Only ever applied when Serene Seasons is actually installed, see WarModMixinPlugin.
 */
@Mixin(SeasonColorUtil.class)
public class SeasonColorUtilMixin {

   @ModifyVariable(method = "applySeasonalGrassColouring", at = @At("HEAD"), argsOnly = true)
   private static ISeasonColorProvider warmod$blendGrass(ISeasonColorProvider provider) {
      return SeasonColorBlend.blend(provider, Minecraft.getInstance().level);
   }

   @ModifyVariable(method = "applySeasonalFoliageColouring", at = @At("HEAD"), argsOnly = true)
   private static ISeasonColorProvider warmod$blendFoliage(ISeasonColorProvider provider) {
      return SeasonColorBlend.blend(provider, Minecraft.getInstance().level);
   }

   // El coloreado del agua solo existe en el fork de Serene Seasons; con el jar oficial lo hace el
   // mod «estaciones», asi que aqui no hay metodo donde entrar y la inyeccion se salta sin fallar.
   @ModifyVariable(method = "applySeasonalWaterColouring", at = @At("HEAD"), argsOnly = true, require = 0)
   private static ISeasonColorProvider warmod$blendWater(ISeasonColorProvider provider) {
      return SeasonColorBlend.blend(provider, Minecraft.getInstance().level);
   }

}
