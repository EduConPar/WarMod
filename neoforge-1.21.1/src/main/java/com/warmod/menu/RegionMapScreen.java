package com.warmod.menu;

import com.warmod.domain.ChunkKey;
import com.warmod.domain.NationPermission;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.protection.Protection;
import com.warmod.state.WarState;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * El mapa de chunks de una región, para el libro que pinta el cliente: lo mismo que el mapa del chat
 * de {@link com.warmod.war.RegionMap}, pero como página.
 *
 * <p>Los chunks no caben uno por casilla, así que van todos en los datos del objeto de la casilla 4:
 * una letra por chunk, fila a fila, alrededor de donde está el jugador. El cliente manda el chunk que
 * se pulsa con {@code /pantalla texto <dx> <dz>}.
 */
public class RegionMapScreen extends ZoneScreen {
   public static final int RADIUS = 4;
   /** Clave de {@code custom_data} con el mapa: r de esta región, o de otra, n de la nación sin región, punto fuera. */
   public static final String MAP = "warmod_mapa";
   /** Clave de {@code custom_data} con el chunk del centro, {@code cx,cz}. */
   public static final String CENTER = "warmod_mapa_centro";
   private static final int INFO = 4;
   private static final int BACK = 45;
   private final String region;

   public RegionMapScreen(String region) {
      this.region = region;
   }

   @Override
   public void build(NationMenu menu, Zone zone) {
      for (int i = 0; i < NationMenu.SIZE; i++) {
         menu.container().setItem(i, Icons.filler());
      }

      WarState state = menu.state();
      ServerPlayer player = menu.player();
      int pcx = player.chunkPosition().x;
      int pcz = player.chunkPosition().z;
      Set<Long> own = zone.regions.getOrDefault(this.region, Set.of());
      StringBuilder map = new StringBuilder();
      for (int dz = -RADIUS; dz <= RADIUS; dz++) {
         for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            long key = ChunkKey.pack(pcx + dx, pcz + dz);
            map.append(!zone.chunks.contains(key) ? '.' : own.contains(key) ? 'r' : state.regionOfChunk(zone, key).isPresent() ? 'o' : 'n');
         }
      }

      ItemStack info = Icons.of(Items.FILLED_MAP, "§f" + this.region, "§7" + own.size() + Msg.raw("warmod.ui.list.21"));
      com.warmod.fancymenu.MenuMirror.withData(info, MAP, map.toString());
      com.warmod.fancymenu.MenuMirror.withData(info, CENTER, pcx + "," + pcz);
      menu.container().setItem(INFO, info);
      menu.container().setItem(BACK, Icons.back());
   }

   @Override
   public void onClick(NationMenu menu, Zone zone, int slot, int button, ClickType input, ServerPlayer player) {
      if (slot == BACK) {
         menu.show(new ListScreen(ListScreen.Kind.REGIONS));
      }
   }

   /** Un chunk pulsado en el mapa: entra en la región o sale de ella. */
   @Override
   public void onText(NationMenu menu, com.warmod.domain.Organization org, String text, ServerPlayer player) {
      if (!(org instanceof Zone zone) || !zone.regions.containsKey(this.region)) {
         return;
      }

      String[] parts = text.trim().split("\\s+");
      int dx;
      int dz;
      try {
         dx = Integer.parseInt(parts[0]);
         dz = Integer.parseInt(parts[1]);
      } catch (RuntimeException e) {
         return;
      }

      if (Math.abs(dx) > RADIUS || Math.abs(dz) > RADIUS) {
         return;
      }

      WarState state = menu.state();
      if (state.isAtWar(zone.id)) {
         player.sendSystemMessage(Msg.err("warmod.nation.err.at_war", zone.displayName));
         return;
      }

      if (!Protection.hasPermission(state, zone, player.getUUID(), NationPermission.REGIONS) || DemoMenu.blocked(state, player)) {
         return;
      }

      long key = ChunkKey.pack(player.chunkPosition().x + dx, player.chunkPosition().z + dz);
      if (zone.regions.get(this.region).contains(key)) {
         state.removeRegionChunk(zone, this.region, key);
      } else if (state.addRegionChunk(zone, this.region, key) == WarState.RegionResult.NOT_ZONE_CHUNK) {
         player.sendSystemMessage(Msg.err("warmod.nation.region.err.not_zone_chunk", zone.displayName));
      }

      menu.refresh();
   }
}
