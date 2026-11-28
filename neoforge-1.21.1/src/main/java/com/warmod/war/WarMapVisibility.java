package com.warmod.war;

import com.warmod.WarMod;
import com.warmod.domain.War;
import com.warmod.domain.Zone;
import com.warmod.dynmap.DynmapBridge;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.CommandEvent;
import org.dynmap.DynmapCommonAPI;

/**
 * Mientras una nación está en guerra, su gente se ve en el Dynmap aunque se haya ocultado.
 *
 * <p>No se toca la preferencia de nadie: Dynmap permite que un plugin <i>afirme</i> que un jugador es
 * visible, y esa afirmación manda sobre {@code /dynmap hide}. Al acabar la guerra se retira y cada uno
 * vuelve a estar como lo tenía. Por eso quien ya estaba oculto aparece solo al declararse la guerra, y
 * vuelve a ocultarse solo al firmar la paz.
 *
 * <p>Cuenta como «en guerra» cualquiera que viva en una nación con bando en una guerra de verdad —las
 * colonias arrastradas por su capital y las naciones de una facción incluidas— y los mercenarios con un
 * contrato de batalla en vigor. Los simulacros no cuentan.
 *
 * <p>{@code /dynmap hide} se corta con un aviso para que nadie crea que se ha ocultado.
 */
public final class WarMapVisibility {
   private static final String PLUGIN_ID = "warmod";
   private static final Pattern HIDE = Pattern.compile("^/?(?:dynmap|dmap)\\s+hide(?:\\s+(\\S+))?\\s*$", Pattern.CASE_INSENSITIVE);

   private final WarState state;
   private final DynmapBridge bridge;
   /** A quién tenemos afirmado como visible ahora mismo, por nombre, que es como lo lleva Dynmap. */
   private final Set<String> asserted = new HashSet<>();

   public WarMapVisibility(WarState state, DynmapBridge bridge) {
      this.state = state;
      this.bridge = bridge;
   }

   /** ¿Está este jugador metido en alguna guerra de verdad? */
   public boolean atWar(UUID player) {
      for (War war : this.state.wars()) {
         if (war.practice) {
            continue;
         }

         for (Zone zone : this.state.zonesOf(player)) {
            if (this.state.sideOfZone(war, zone) != null) {
               return true;
            }
         }

         com.warmod.contract.ContractService contracts = com.warmod.contract.ContractService.get();
         if (contracts != null && !contracts.battleNations(war, player).isEmpty()) {
            return true;
         }
      }

      return false;
   }

   /** Cada segundo: afirma a quien acaba de entrar en guerra y suelta a quien ya no lo está. */
   public void tick(MinecraftServer server) {
      if (server.getTickCount() % 20 != 0) {
         return;
      }

      DynmapCommonAPI api = this.bridge.api();
      if (api == null) {
         return;
      }

      Set<String> wanted = new HashSet<>();
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (!this.atWar(player.getUUID())) {
            continue;
         }

         String name = player.getGameProfile().getName();
         wanted.add(name.toLowerCase(Locale.ROOT));
         if (this.asserted.add(name.toLowerCase(Locale.ROOT))) {
            api.assertPlayerVisibility(name, true, PLUGIN_ID);
            player.sendSystemMessage(Msg.info("warmod.war.dynmap_forced_visible"));
         }
      }

      // Quien se desconecta sigue afirmado hasta que la guerra acaba: al volver no puede aparecer oculto.
      for (String name : Set.copyOf(this.asserted)) {
         if (!wanted.contains(name) && !this.stillAtWarOffline(server, name)) {
            api.assertPlayerVisibility(name, false, PLUGIN_ID);
            this.asserted.remove(name);
         }
      }
   }

   private boolean stillAtWarOffline(MinecraftServer server, String lowerName) {
      if (server.getPlayerList().getPlayerByName(lowerName) != null) {
         return false;
      }

      return server.getProfileCache() != null && server.getProfileCache().get(lowerName)
         .map(profile -> this.atWar(profile.getId()))
         .orElse(false);
   }

   /** Corta {@code /dynmap hide} para quien está en guerra. */
   public void onCommand(CommandEvent event) {
      String input = event.getParseResults().getReader().getString();
      Matcher matcher = HIDE.matcher(input.trim());
      if (!matcher.matches()) {
         return;
      }

      var source = event.getParseResults().getContext().getSource();
      MinecraftServer server = source.getServer();
      ServerPlayer target = matcher.group(1) != null ? server.getPlayerList().getPlayerByName(matcher.group(1)) : source.getPlayer();
      if (target == null || !this.atWar(target.getUUID())) {
         return;
      }

      event.setCanceled(true);
      source.sendFailure(Msg.err("warmod.war.dynmap_hide_blocked", target.getGameProfile().getName()));
   }

   /** Al parar el servidor se sueltan todas, para no dejar a nadie afirmado en Dynmap. */
   public void releaseAll() {
      DynmapCommonAPI api = this.bridge.api();
      if (api != null) {
         for (String name : this.asserted) {
            api.assertPlayerVisibility(name, false, PLUGIN_ID);
         }
      }

      this.asserted.clear();
      WarMod.LOGGER.debug("Visibilidad de guerra en Dynmap liberada");
   }
}
