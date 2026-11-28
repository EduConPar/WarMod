package com.warmod.war;

import com.warmod.domain.ChunkKey;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class RegionPainter {
   private final WarState state;
   private final Map<UUID, RegionPainter.Session> sessions = new HashMap<>();
   private final Map<UUID, Long> lastChunk = new HashMap<>();

   public RegionPainter(WarState state) {
      this.state = state;
   }

   public void start(ServerPlayer player, String zoneId, String regionName, boolean erase) {
      this.sessions.put(player.getUUID(), new RegionPainter.Session(zoneId, regionName, erase));
      this.lastChunk.remove(player.getUUID());
   }

   public boolean stop(UUID player) {
      this.lastChunk.remove(player);
      return this.sessions.remove(player) != null;
   }

   public boolean isPainting(UUID player) {
      return this.sessions.containsKey(player);
   }

   public void tick(MinecraftServer server) {
      if (!this.sessions.isEmpty()) {
         for (Entry<UUID, RegionPainter.Session> entry : Map.copyOf(this.sessions).entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
               long key = ChunkKey.pack(player.chunkPosition().x, player.chunkPosition().z);
               Long previous = this.lastChunk.put(entry.getKey(), key);
               if (previous == null || previous != key) {
                  RegionPainter.Session session = entry.getValue();
                  Optional<Zone> zone = this.state.zone(session.zoneId());
                  if (zone.isEmpty()) {
                     this.stop(entry.getKey());
                  } else if (session.erase()) {
                     if (this.state.removeRegionChunk(zone.get(), session.regionName(), key)) {
                        this.actionbar(player, "warmod.nation.region.paint.erased", session, zone.get());
                     }
                  } else {
                     WarState.RegionResult result = this.state.addRegionChunk(zone.get(), session.regionName(), key);
                     if (result == WarState.RegionResult.OK) {
                        this.actionbar(player, "warmod.nation.region.paint.added", session, zone.get());
                     } else {
                        player.sendSystemMessage(Msg.t("warmod.nation.region.paint.outside", zone.get().displayName), true);
                     }
                  }
               }
            }
         }
      }
   }

   private void actionbar(ServerPlayer player, String key, RegionPainter.Session session, Zone zone) {
      int size = zone.regions.getOrDefault(session.regionName(), Set.of()).size();
      player.sendSystemMessage(Msg.t(key, session.regionName(), String.valueOf(size)), true);
   }

   private record Session(String zoneId, String regionName, boolean erase) {
   }
}
