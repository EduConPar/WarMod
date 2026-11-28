package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;

/**
 * El cofre virtual de la crónica de guerras.
 *
 * <p>Es hermano de {@link NationMenu} pero no cuelga de ninguna nación: la crónica es del servidor
 * entero y se mira igual desde dentro y desde fuera de una nación. Por eso no comparte pantalla con
 * él en vez de retorcer aquel para que su zona pueda faltar.
 *
 * <p>Aquí no se guarda nada: ningún clic mueve objetos, y lo único que sale del menú son libros, que
 * se entregan al inventario del jugador.
 */
public class WarMenu extends ChestMenu {
   public static final int ROWS = 6;
   public static final int SIZE = ROWS * 9;

   private final WarState state;
   private final ServerPlayer player;
   private final SimpleContainer container;
   private WarScreen screen;

   public static void open(WarState state, ServerPlayer player, WarScreen screen) {
      SimpleContainer container = new SimpleContainer(SIZE);
      player.openMenu(
         new SimpleMenuProvider(
            (id, inv, p) -> new WarMenu(id, inv, container, state, (ServerPlayer)p, screen),
            Component.literal(Msg.raw("warmod.ui.war_menu.1"))
         )
      );
   }

   private WarMenu(int id, Inventory inventory, SimpleContainer container, WarState state, ServerPlayer player, WarScreen screen) {
      super(net.minecraft.world.inventory.MenuType.GENERIC_9x6, id, inventory, container, ROWS);
      this.state = state;
      this.player = player;
      this.container = container;
      this.show(screen);
   }

   public WarState state() {
      return this.state;
   }

   public ServerPlayer player() {
      return this.player;
   }

   public SimpleContainer container() {
      return this.container;
   }

   /** Para {@code fancyMenuScreens}: una clave por pantalla, {@code warmod:guerra/WarListScreen}. */
   public String fancyMenuKey() {
      return "warmod:guerra/" + (this.screen == null ? "" : this.screen.getClass().getSimpleName());
   }

   public void show(WarScreen next) {
      this.screen = next;
      this.refresh();
   }

   public void refresh() {
      for (int i = 0; i < SIZE; i++) {
         this.container.setItem(i, ItemStack.EMPTY);
      }

      this.screen.build(this);
      this.broadcastChanges();
   }

   @Override
   public void clicked(int slot, int button, ClickType input, Player who) {
      if (slot >= 0 && slot < SIZE) {
         if (who instanceof ServerPlayer clicker) {
            this.screen.onClick(this, slot, button, input, clicker);
         }

         this.broadcastChanges();
         return;
      }

      // Fuera del cofre está el inventario del jugador: que lo mueva a su gusto, pero nada entra.
      super.clicked(slot, button, input, who);
   }

   /** Ningún objeto del menú se deja arrastrar: son botones, no cosas. */
   @Override
   public ItemStack quickMoveStack(Player who, int index) {
      return ItemStack.EMPTY;
   }

   @Override
   public boolean stillValid(Player who) {
      return who == this.player;
   }
}
