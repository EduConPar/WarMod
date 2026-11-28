package com.warmod.menu;

import com.warmod.domain.Organization;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;

/**
 * Una pantalla del menú: pinta casillas y responde a los clics.
 *
 * <p>Recibe la organización —nación o compañía— porque las pantallas de miembros y roles sirven a las
 * dos. Las que solo tienen sentido en una nación heredan de {@link ZoneScreen}.
 */
public interface MenuScreen {
   void build(NationMenu menu, Organization org);

   /** La parte de la clave de FancyMenu que pone esta pantalla, tras {@code warmod:nacion/} o {@code warmod:compania/}. */
   default String fancyMenuKey() {
      return this.getClass().getSimpleName();
   }

   /**
    * @param button 0 es el clic izquierdo y 1 el derecho
    * @param input  el tipo de clic; {@code QUICK_MOVE} es con mayúsculas pulsadas
    */
   void onClick(NationMenu menu, Organization org, int slot, int button, ClickType input, ServerPlayer player);

   /** Casillas donde sí se dejan soltar objetos. Solo la de protección usa esto. */
   default boolean isDepositSlot(int slot) {
      return false;
   }

   /** Se llama después de que el jugador haya movido algo en una casilla de depósito. */
   default void onDeposit(NationMenu menu, int slot) {
   }

   /** Texto que manda una pantalla de FancyMenu con {@code /pantalla texto}. Por defecto no se usa. */
   default void onText(NationMenu menu, Organization org, String text, ServerPlayer player) {
   }

   /** Lo que hay escrito en el buscador de una pantalla de FancyMenu ({@code /pantalla buscar}). Por defecto no se usa. */
   default void onSearch(NationMenu menu, Organization org, String text, ServerPlayer player) {
   }
}
