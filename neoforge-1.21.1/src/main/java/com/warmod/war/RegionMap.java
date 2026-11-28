package com.warmod.war;

import com.warmod.domain.ChunkKey;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

/**
 * El mapa de chunks de una región, dibujado en el chat alrededor de quien lo pide.
 *
 * <p>Vive fuera del comando porque lo enseñan dos sitios: {@code /nation region map} y la pantalla
 * de regiones del menú, que lo manda al seleccionar una región.
 */
public final class RegionMap {
   private static final int RADIUS = 4;

   private RegionMap() {
   }

   public static void send(WarState state, ServerPlayer player, Zone zone, String region) {
      int pcx = player.chunkPosition().x;
      int pcz = player.chunkPosition().z;
      Set<Long> regionChunks = zone.regions.getOrDefault(region, Set.of());
      player.sendSystemMessage(Msg.info("warmod.nation.region.map.header", region, zone.displayName));

      for (int dz = -RADIUS; dz <= RADIUS; dz++) {
         MutableComponent row = Component.empty();

         for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            row.append(square(state, zone, region, regionChunks, pcx + dx, pcz + dz, dx == 0 && dz == 0));
         }

         player.sendSystemMessage(row);
      }

      player.sendSystemMessage(Msg.info("warmod.nation.region.map.legend", region));
   }

   /** Los nombres con espacios tienen que ir entre comillas para que el comando del clic parsee. */
   private static String quoteIfNeeded(String id) {
      return id.matches("[0-9A-Za-z_\\-.+]+") ? id : "\"" + id.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
   }

   private static Component square(WarState state, Zone zone, String region, Set<Long> regionChunks, int cx, int cz, boolean here) {
      long key = ChunkKey.pack(cx, cz);
      if (!zone.chunks.contains(key)) {
         return Component.literal(here ? "▣" : "■").withStyle(ChatFormatting.DARK_GRAY);
      }

      String coords = cx + ", " + cz;
      boolean inRegion = regionChunks.contains(key);
      Optional<String> otherRegion = inRegion ? Optional.empty() : state.regionOfChunk(zone, key);
      String command = "/nation region toggleat " + zone.id + " " + quoteIfNeeded(region) + " " + cx + " " + cz;
      Component hover = otherRegion.<Component>map(name -> Msg.t("warmod.nation.region.map.hover_other", coords, name))
         .orElse(Msg.t(inRegion ? "warmod.nation.region.map.hover_remove" : "warmod.nation.region.map.hover_add", coords));
      return Component.literal(here ? "▣" : (inRegion ? "■" : "□"))
         .withStyle(
            style -> style.withColor(inRegion ? ChatFormatting.AQUA : (otherRegion.isPresent() ? ChatFormatting.YELLOW : ChatFormatting.GREEN))
               .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
               .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover))
         );
   }
}
