package com.warmod.protection;

import com.warmod.domain.ChunkKey;
import com.warmod.domain.Company;
import com.warmod.domain.NationPermission;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Impide tocar bloques ajenos dentro de un territorio protegido.
 *
 * <p>La regla corta es: si el chunk pertenece a una nación con la protección en pie y quien va a
 * tocarlo no es de los suyos, no se toca. Sin protección activa el territorio es un dibujo en el
 * mapa y no estorba a nadie, que es justo lo que hace que mantenerla tenga sentido.
 */
public final class BlockGuard {
   private BlockGuard() {
   }

   /** @return true si se le deja poner o romper ahí */
   public static boolean allows(WarState state, Level level, BlockPos pos, Player player) {
      return allows(state, level, pos, player, NationPermission.BUILD);
   }

   /** @return true si se le deja hacer eso ahí, con el permiso que corresponda */
   public static boolean allows(WarState state, Level level, BlockPos pos, Player player, NationPermission permission) {
      if (!(player instanceof ServerPlayer serverPlayer) || level.isClientSide()) {
         return true;
      }

      if (serverPlayer.hasPermissions(net.minecraft.commands.Commands.LEVEL_GAMEMASTERS)) {
         return true;
      }

      // Los bloques de una nave viven en su parcela, lejos de cualquier nación: la nave la protege su nexo.
      java.util.UUID ship = com.warmod.company.Ships.shipAt(level, pos);
      if (ship != null) {
         return allowsOnShip(state, level, ship, serverPlayer, permission);
      }

      Optional<Zone> owner = ownerOf(state, level, pos);
      if (owner.isEmpty()) {
         return allowsInCamp(state, level, pos, serverPlayer, permission);
      }

      Zone zone = owner.get();
      if (Protection.canUse(state, zone, serverPlayer.getUUID(), permission)) {
         return true;
      }

      serverPlayer.sendSystemMessage(Msg.err("warmod.protection.denied", zone.displayName));
      return false;
   }

   /**
    * Los campamentos de compañía se protegen siempre, sin depósito: el nexo es lo que se paga, con el
    * riesgo de que lo rompan. Los ids de construir y abrir contenedores son los mismos en los dos
    * catálogos de permisos.
    */
   private static boolean allowsInCamp(WarState state, Level level, BlockPos pos, ServerPlayer player, NationPermission permission) {
      String dimension = level.dimension().location().toString();
      Optional<Company> camp = state.companies().campAt(dimension, pos.getX() >> 4, pos.getZ() >> 4);
      if (camp.isEmpty() || Protection.hasPermission(state, camp.get(), player.getUUID(), permission.id())) {
         return true;
      }

      // Con el nexo encerrado el campamento no se protege: hay que poder abrirle paso.
      com.warmod.company.CompanyService service = com.warmod.company.CompanyService.get();
      if (service != null && service.enclosedExposed(camp.get())) {
         return true;
      }

      player.sendSystemMessage(Msg.err("warmod.company.camp.denied", camp.get().displayName));
      return false;
   }

   /**
    * Una nave con el nexo de una compañía a bordo se protege entera, igual que su campamento. Deja de
    * estarlo mientras navega por una nación con la que la compañía está en guerra o por una región
    * donde se libra una batalla: ahí se la puede asaltar. Y también, esté donde esté, mientras lleve
    * el nexo encerrado.
    */
   private static boolean allowsOnShip(WarState state, Level level, java.util.UUID ship, ServerPlayer player, NationPermission permission) {
      Optional<Company> owner = state.companies().onShip(level.dimension().location().toString(), ship.toString());
      if (owner.isEmpty() || Protection.hasPermission(state, owner.get(), player.getUUID(), permission.id())) {
         return true;
      }

      com.warmod.company.CompanyService service = com.warmod.company.CompanyService.get();
      if (service != null && (service.exposingZone(owner.get()).isPresent() || service.enclosedExposed(owner.get()))) {
         return true;
      }

      player.sendSystemMessage(Msg.err("warmod.company.ship.denied", owner.get().displayName));
      return false;
   }

   /** La nación dueña del chunk, si la hay y está en este mundo. */
   public static Optional<Zone> ownerOf(WarState state, Level level, BlockPos pos) {
      // zone.world guarda el nombre de Dynmap, que no es el id de dimensión: hay que emparejarlos
      // con worldMatches y no con equals, o el guardián no protegería nada.
      String dimension = level.dimension().location().toString();
      long key = ChunkKey.pack(pos.getX() >> 4, pos.getZ() >> 4);
      return state.zoneOwningChunk(key, z -> com.warmod.dynmap.DynmapBridge.worldMatches(z.world, dimension));
   }
}
