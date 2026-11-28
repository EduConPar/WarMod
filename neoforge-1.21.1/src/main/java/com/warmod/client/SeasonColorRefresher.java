package com.warmod.client;

import com.warmod.WarMod;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;

/**
 * Serene Seasons bakes grass/foliage/water colors into each chunk's mesh at build time,
 * so without a rebuild trigger the world would just keep showing whatever color was
 * baked in whenever a chunk was last built - the gradual blend in SeasonColorUtilMixin
 * would never actually become visible. SeasonHandlerClientMixin already removed Serene
 * Seasons' own trigger (a full, once-a-month LevelRenderer#reload() - the cause of the
 * visible flash). This replaces it with a small, steady trickle of lightweight
 * per-section rebuilds (the same scheduleRebuild(false) call the game already makes
 * constantly for ordinary block updates) spread across every loaded chunk over a few
 * minutes, so colors keep drifting smoothly with no single moment of mass rebuilding.
 */
public final class SeasonColorRefresher {
   private int ticksUntilRefresh;
   private int cursor;

   /** Lo llama {@link WarModClient} en cada tick de cliente. */
   void tick(Minecraft client) {
      if (!WarMod.sereneSeasonsLoaded || !WarMod.config.gradualSeasonColorRefresh) {
         return;
      }

      if (--this.ticksUntilRefresh > 0) {
         return;
      }

      this.ticksUntilRefresh = Math.max(1, WarMod.config.seasonColorRefreshIntervalTicks);
      refreshBatch(client);
   }

   private void refreshBatch(Minecraft client) {
      LevelRenderer worldRenderer = client.levelRenderer;
      if (client.level == null || worldRenderer == null) {
         this.cursor = 0;
         return;
      }

      ObjectArrayList<SectionRenderDispatcher.RenderSection> chunks = worldRenderer.visibleSections;
      int size = chunks.size();
      if (size == 0) {
         this.cursor = 0;
         return;
      }

      if (this.cursor >= size) {
         this.cursor = 0;
      }

      int count = Math.min(Math.max(1, WarMod.config.seasonColorRefreshBatchSize), size);

      for (int i = 0; i < count; i++) {
         chunks.get(this.cursor).setDirty(false);
         this.cursor++;
         if (this.cursor >= size) {
            this.cursor = 0;
         }
      }
   }
}
