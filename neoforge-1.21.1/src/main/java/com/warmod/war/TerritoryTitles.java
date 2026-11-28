package com.warmod.war;

import com.warmod.domain.ChunkKey;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Anuncia con un título en pantalla en qué nación acabas de entrar, y «Naturaleza» al salir a
 * territorio sin reclamar.
 *
 * <p>Solo se comprueba cuando el jugador cambia de chunk, no cada tick: cruzar una frontera es un
 * suceso raro comparado con moverse, y así el coste es una comparación de dos números por jugador.
 *
 * <p>Al entrar al servidor la posición se anota en silencio. Anunciar nada más conectarse llenaría
 * la pantalla de «Naturaleza» a casi todo el mundo, y el sitio donde uno se desconectó ya lo sabe.
 */
public final class TerritoryTitles {
   /** Marca para «está en territorio sin reclamar», que no es lo mismo que «todavía no lo sé». */
   private static final String WILDERNESS = "";

   private final WarState state;
   private final Map<UUID, Long> lastChunk = new HashMap<>();
   private final Map<UUID, String> lastZone = new HashMap<>();

   public TerritoryTitles(WarState state) {
      this.state = state;
   }

   public void tick(MinecraftServer server) {
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         UUID id = player.getUUID();
         long chunk = ChunkKey.pack(player.chunkPosition().x, player.chunkPosition().z);
         Long previousChunk = this.lastChunk.put(id, chunk);
         if (previousChunk != null && previousChunk == chunk) {
            continue;
         }

         String dimension = player.level().dimension().location().toString();
         Optional<Zone> zone = this.state.zoneOwningChunk(chunk, z -> com.warmod.dynmap.DynmapBridge.worldMatches(z.world, dimension));
         String now = zone.map(z -> z.id).orElse(WILDERNESS);
         String before = this.lastZone.put(id, now);

         // La primera lectura de un jugador solo sirve para tomar la referencia.
         if (before != null && !before.equals(now)) {
            this.announce(player, zone.orElse(null));
         }
      }
   }

   public void forget(ServerPlayer player) {
      this.lastChunk.remove(player.getUUID());
      this.lastZone.remove(player.getUUID());
   }

   private void announce(ServerPlayer player, Zone zone) {
      Component title;
      Component subtitle;
      if (zone == null) {
         title = Msg.t("warmod.territory.wilderness").withStyle(ChatFormatting.GRAY);
         subtitle = Component.empty();
      } else {
         // El color de relleno, que es el que se ve en el mapa; el borde solo si no tiene relleno.
         Integer color = zone.fillColor != null ? zone.fillColor : zone.color;
         title = Component.literal(zone.displayName).withStyle(style -> color == null ? style : style.withColor(color));
         subtitle = this.subtitleFor(zone);
      }

      player.connection.send(new ClientboundSetTitlesAnimationPacket(5, 30, 10));
      player.connection.send(new ClientboundSetTitleTextPacket(title));
      player.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
   }

   /** Debajo del nombre solo se dice una cosa, y solo cuando la hay: de qué nación es colonia. */
   private Component subtitleFor(Zone zone) {
      if (zone.isColony()) {
         Optional<Zone> capital = this.state.zone(zone.parentZoneId);
         if (capital.isPresent()) {
            return Msg.t("warmod.territory.colony_of", capital.get().displayName).withStyle(ChatFormatting.GRAY);
         }
      }

      return Component.empty();
   }
}
