package com.warmod.war;

import com.warmod.domain.ChunkKey;
import com.warmod.domain.War;
import com.warmod.domain.Zone;
import com.warmod.dynmap.DynmapBridge;
import com.warmod.i18n.Msg;
import com.warmod.protection.Protection;
import com.warmod.state.WarState;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Echa del territorio enemigo a quien no pinta nada allí mientras dura una guerra.
 *
 * <p>La frontera solo existe si la nación mantiene la protección en pie: sin depósito el territorio
 * es un dibujo en el mapa, y una guerra no cambia eso. Es la misma regla que decide quién puede
 * tocar bloques, y así mantener la protección vale para las dos cosas.
 *
 * <p><b>Las batallas son la excepción.</b> Una batalla se gana entrando en las regiones en disputa,
 * así que mientras hay una en marcha sus regiones quedan abiertas. Sin esto, la frontera dejaría el
 * sistema de batallas sin manera de pelearse.
 *
 * <p>No se teletransporta a nadie: se le empuja hacia el hueco libre más cercano. Un empujón deja
 * claro dónde está la frontera y se puede pelear contra él; una teleportación descoloca y no enseña
 * nada. Quien esté en espectador o en creativo pasa sin más, que para eso está.
 */
public final class EnemyBorders {
   /** Cada cuántos ticks se mira. Cinco veces por segundo llega para frenar a alguien corriendo. */
   private static final int PERIOD_TICKS = 4;
   /** Hasta dónde se busca un chunk libre al que empujar. */
   private static final int SEARCH_RADIUS_CHUNKS = 8;
   private static final double PUSH = 0.9;
   private static final double LIFT = 0.42;
   /** Para no repetir el aviso en cada empujón. */
   private static final long NOTICE_COOLDOWN_MS = 4000L;
   /** Cuánto se le enseña la frontera al que rebota, para que pueda bordearla. */
   private static final long BORDER_HINT_MS = 10000L;

   private final WarState state;
   private final WarTicker ticker;
   private final BorderRenderer borders;
   private final Map<UUID, Long> lastNotice = new HashMap<>();
   private int tickCounter;

   public EnemyBorders(WarState state, WarTicker ticker, BorderRenderer borders) {
      this.state = state;
      this.ticker = ticker;
      this.borders = borders;
   }

   public void tick(MinecraftServer server) {
      if (++this.tickCounter < PERIOD_TICKS) {
         return;
      }

      this.tickCounter = 0;

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (player.isSpectator() || player.isCreative()) {
            continue;
         }

         String dimension = player.level().dimension().location().toString();
         long chunk = ChunkKey.pack(player.chunkPosition().x, player.chunkPosition().z);
         Optional<Zone> owner = this.state.zoneOwningChunk(chunk, z -> DynmapBridge.worldMatches(z.world, dimension));
         if (owner.isEmpty()) {
            continue;
         }

         Zone zone = owner.get();
         if (!Protection.isProtected(zone) || zone.isInhabitant(player.getUUID()) || this.state.canGovern(player.getUUID(), zone)) {
            continue;
         }

         War war = this.warAgainst(zone, player.getUUID());
         if (war == null || this.battleOpens(war, zone, chunk)) {
            continue;
         }

         this.pushOut(player, zone, dimension);
      }
   }

   /** La guerra que enfrenta a este jugador con esta nación, si la hay. */
   private War warAgainst(Zone zone, UUID player) {
      for (War war : this.state.wars()) {
         if (war.practice || this.state.hasSeceded(war, zone.id)) {
            continue;
         }

         Boolean defenderSide = this.sideOf(war, zone);
         if (defenderSide == null) {
            continue;
         }

         // Se mira por naciones y no por el jugador suelto: quien no está en ninguna nación no está
         // en guerra con nadie, y andar por ahí no debería costarle nada. Tampoco cuentan las naciones
         // en las que se está como mercenario: a un mercenario se le paga justo para entrar donde los
         // de la nación no pueden, igual que al que va con un contrato de batalla.
         for (Zone own : this.state.zonesOf(player)) {
            if (WarState.isMercenary(own, player)) {
               continue;
            }

            Boolean mine = this.sideOf(war, own);
            if (mine != null && !mine.equals(defenderSide)) {
               return war;
            }
         }
      }

      return null;
   }

   /**
    * De qué lado está esta nación en esta guerra, o null si no está metida.
    *
    * <p>Una colonia casi nunca figura en la guerra por su nombre: entra por arrastre de su capital,
    * igual que sus miembros pelean en el bando de esta. Preguntarle solo a {@code sideOfParticipant}
    * dejaba el territorio de las colonias abierto a cualquiera y a sus miembros pasearse por el del
    * enemigo.
    */
   private Boolean sideOf(War war, Zone zone) {
      if (this.state.hasSeceded(war, zone.id)) {
         return null;
      }

      Boolean own = this.state.sideOfParticipant(war, zone.id);
      if (own != null) {
         return own;
      }

      if (zone.isColony()) {
         Zone capital = this.state.zone(zone.parentZoneId).orElse(null);
         if (capital != null && !this.state.hasSeceded(war, capital.id)) {
            return this.state.sideOfParticipant(war, capital.id);
         }
      }

      return null;
   }

   /** ¿Está este chunk en una región que se esté peleando ahora mismo? */
   private boolean battleOpens(War war, Zone zone, long chunk) {
      if (war.battle == null || !war.battle.started) {
         return false;
      }

      for (String ref : war.battle.regions) {
         Optional<WarTicker.RegionTarget> target = this.ticker.resolveRegion(ref);
         if (target.isPresent()
            && target.get().zone().id.equals(zone.id)
            && zone.regions.getOrDefault(target.get().region(), java.util.Set.of()).contains(chunk)) {
            return true;
         }
      }

      return false;
   }

   private void pushOut(ServerPlayer player, Zone zone, String dimension) {
      int cx = player.chunkPosition().x;
      int cz = player.chunkPosition().z;
      long target = this.nearestFreeChunk(zone, cx, cz, dimension);
      double dx = (ChunkKey.x(target) * 16 + 8) - player.getX();
      double dz = (ChunkKey.z(target) * 16 + 8) - player.getZ();
      double length = Math.sqrt(dx * dx + dz * dz);
      if (length < 1.0E-4) {
         return;
      }

      // Rebotar contra algo invisible no enseña nada: se le dibuja la frontera un rato.
      this.borders.showFor(player, zone, null, BORDER_HINT_MS);
      player.setDeltaMovement(dx / length * PUSH, LIFT, dz / length * PUSH);
      // Sin esto el cliente sigue con su propia velocidad y el empujón no se nota hasta el siguiente
      // paquete de posición: hurtMarked es lo que fuerza a mandarla ya.
      player.hurtMarked = true;
      player.fallDistance = 0.0F;

      long now = System.currentTimeMillis();
      Long last = this.lastNotice.get(player.getUUID());
      if (last == null || now - last > NOTICE_COOLDOWN_MS) {
         this.lastNotice.put(player.getUUID(), now);
         player.sendSystemMessage(Msg.err("warmod.war.border.pushed", zone.displayName), true);
      }
   }

   /**
    * El chunk libre más cercano, buscando en anillos hacia fuera. Se busca en vez de tirar hacia el
    * centro de la nación porque un territorio no tiene por qué ser convexo: empujar «hacia fuera» a
    * ojo puede meter a alguien más adentro por el otro lado.
    */
   private long nearestFreeChunk(Zone zone, int cx, int cz, String dimension) {
      for (int radius = 1; radius <= SEARCH_RADIUS_CHUNKS; radius++) {
         long best = 0L;
         int bestDistance = Integer.MAX_VALUE;

         for (int x = cx - radius; x <= cx + radius; x++) {
            for (int z = cz - radius; z <= cz + radius; z++) {
               if (Math.max(Math.abs(x - cx), Math.abs(z - cz)) != radius) {
                  continue;
               }

               long key = ChunkKey.pack(x, z);
               if (zone.chunks.contains(key)) {
                  continue;
               }

               // Vale cualquier chunk que no sea de esta nación, incluido el de otra: lo que se
               // impide es estar dentro de la suya, no cruzar a la de al lado.
               int distance = (x - cx) * (x - cx) + (z - cz) * (z - cz);
               if (distance < bestDistance) {
                  bestDistance = distance;
                  best = key;
               }
            }
         }

         if (bestDistance != Integer.MAX_VALUE) {
            return best;
         }
      }

      // Territorio enorme y el jugador en el centro: se le empuja al menos hacia algún lado.
      return ChunkKey.pack(cx + SEARCH_RADIUS_CHUNKS, cz);
   }
}
