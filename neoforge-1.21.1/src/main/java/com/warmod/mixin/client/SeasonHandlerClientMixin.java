package com.warmod.mixin.client;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import sereneseasons.season.SeasonHandlerClient;

/**
 * Serene Seasons calls LevelRenderer#reload() - a full rebuild of every loaded chunk,
 * the actual cause of the visible "flash" - the instant its client-side SubSeason
 * tracking crosses a boundary. Now that colors are blended continuously
 * (SeasonColorUtilMixin) and refreshed gradually in the background
 * (com.warmod.client.SeasonColorRefresher), that full reload no longer corrects any
 * real discontinuity, so it's dropped entirely instead of firing on every boundary.
 */
@Mixin(SeasonHandlerClient.class)
public class SeasonHandlerClientMixin {

   @Redirect(method = "onClientTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;allChanged()V"))
   private static void warmod$skipFullReload(LevelRenderer worldRenderer) {
   }
}
