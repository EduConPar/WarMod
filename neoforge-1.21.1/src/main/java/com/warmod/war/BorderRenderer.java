package com.warmod.war;

import com.warmod.domain.ChunkKey;
import com.warmod.domain.Zone;
import com.warmod.dynmap.DynmapBridge;
import com.warmod.state.WarState;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

public final class BorderRenderer {
   private static final int VIEW_RADIUS_CHUNKS = 5;
   private final WarState state;
   private final Map<UUID, BorderRenderer.View> views = new HashMap<>();
   private int tickCounter;

   public BorderRenderer(WarState state) {
      this.state = state;
   }

   public void show(ServerPlayer player, Zone zone, String region) {
      this.views.put(player.getUUID(), new BorderRenderer.View(zone.id, region, 0L));
   }

   /**
    * Enseña la frontera un rato y la quita sola.
    *
    * <p>La usa el empujón de las guerras: de nada sirve rebotar contra algo que no se ve, y así se
    * puede bordear. No pisa una vista que el jugador haya pedido a mano con {@code /nation border}:
    * esa la puso él y solo él la quita.
    */
   public void showFor(ServerPlayer player, Zone zone, String region, long millis) {
      BorderRenderer.View current = this.views.get(player.getUUID());
      if (current != null && current.expiresAt() == 0L) {
         return;
      }

      this.views.put(player.getUUID(), new BorderRenderer.View(zone.id, region, System.currentTimeMillis() + millis));
   }

   public boolean cancel(ServerPlayer player) {
      return this.views.remove(player.getUUID()) != null;
   }

   public void tick(MinecraftServer server) {
      if (++this.tickCounter >= 10) {
         this.tickCounter = 0;
         Iterator<Entry<UUID, BorderRenderer.View>> it = this.views.entrySet().iterator();

         long now = System.currentTimeMillis();

         while (it.hasNext()) {
            Entry<UUID, BorderRenderer.View> entry = it.next();
            if (entry.getValue().expiresAt() != 0L && now > entry.getValue().expiresAt()) {
               it.remove();
               continue;
            }

            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
               Zone zone = this.state.zone(entry.getValue().zoneId()).orElse(null);
               Set<Long> chunks = zone == null ? null : (entry.getValue().region() == null ? zone.chunks : zone.regions.get(entry.getValue().region()));
               if (chunks != null && !chunks.isEmpty()) {
                  if (DynmapBridge.worldMatches(zone.world, player.level().dimension().location().toString())) {
                     this.drawBorder(player, chunks, entry.getValue().region() != null);
                  }
               } else {
                  it.remove();
               }
            }
         }
      }
   }

   private void drawBorder(ServerPlayer player, Set<Long> chunks, boolean region) {
      Level world = player.level();
      if (world instanceof ServerLevel level) {
         ParticleOptions particle = region ? ParticleTypes.FLAME : ParticleTypes.END_ROD;
         int pcx = player.chunkPosition().x;
         int pcz = player.chunkPosition().z;
         double y = player.getY();

         for (long key : chunks) {
            int cx = ChunkKey.x(key);
            int cz = ChunkKey.z(key);
            if (Math.abs(cx - pcx) <= 5 && Math.abs(cz - pcz) <= 5) {
               int bx = cx << 4;
               int bz = cz << 4;
               boolean north = !chunks.contains(ChunkKey.pack(cx, cz - 1));
               boolean south = !chunks.contains(ChunkKey.pack(cx, cz + 1));
               boolean west = !chunks.contains(ChunkKey.pack(cx - 1, cz));
               boolean east = !chunks.contains(ChunkKey.pack(cx + 1, cz));

               for (int i = 0; i <= 16; i += 2) {
                  if (north) {
                     this.column(level, player, particle, bx + i, y, bz);
                  }

                  if (south) {
                     this.column(level, player, particle, bx + i, y, bz + 16);
                  }

                  if (west) {
                     this.column(level, player, particle, bx, y, bz + i);
                  }

                  if (east) {
                     this.column(level, player, particle, bx + 16, y, bz + i);
                  }
               }
            }
         }
      }
   }

   private void column(ServerLevel level, ServerPlayer player, ParticleOptions particle, double x, double y, double z) {
      for (double dy = 0.5; dy <= 3.5; dy++) {
         level.sendParticles(player, particle, true, x, y + dy, z, 1, 0.0, 0.0, 0.0, 0.0);
      }
   }

   /** @param expiresAt cuándo se quita sola, o 0 si la pidió el jugador y se queda hasta que la quite */
   private record View(String zoneId, String region, long expiresAt) {
   }
}
