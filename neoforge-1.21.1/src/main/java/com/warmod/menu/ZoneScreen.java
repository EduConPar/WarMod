package com.warmod.menu;

import com.warmod.domain.Organization;
import com.warmod.domain.Zone;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;

/**
 * Una pantalla que solo existe para naciones: protección, colonias, regiones, colores del mapa.
 *
 * <p>Hace de puente con {@link MenuScreen}, que ahora recibe cualquier organización, para que esas
 * pantallas sigan trabajando con su {@link Zone} sin comprobar el tipo en cada método. Si por error se
 * abriera con una compañía, no pinta nada en vez de reventar.
 */
public abstract class ZoneScreen implements MenuScreen {
   public abstract void build(NationMenu menu, Zone zone);

   public abstract void onClick(NationMenu menu, Zone zone, int slot, int button, ClickType input, ServerPlayer player);

   @Override
   public final void build(NationMenu menu, Organization org) {
      if (org instanceof Zone zone) {
         this.build(menu, zone);
      }
   }

   @Override
   public final void onClick(NationMenu menu, Organization org, int slot, int button, ClickType input, ServerPlayer player) {
      if (org instanceof Zone zone) {
         this.onClick(menu, zone, slot, button, input, player);
      }
   }
}
