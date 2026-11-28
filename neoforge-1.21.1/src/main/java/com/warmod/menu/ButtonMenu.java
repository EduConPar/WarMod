package com.warmod.menu;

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
 * Un cofre de seis filas hecho de botones, para los menús que no cuelgan de una organización.
 *
 * <p>Ningún clic dentro del cofre mueve objetos: cada subclase decide qué hace. Fuera, el inventario del
 * jugador se usa con normalidad, salvo el shift+clic, que metería cosas en los botones.
 */
public abstract class ButtonMenu extends ChestMenu {
   public static final int SIZE = 54;

   protected final ServerPlayer player;
   protected final SimpleContainer container;

   protected ButtonMenu(int id, Inventory inventory, SimpleContainer container, ServerPlayer player) {
      super(net.minecraft.world.inventory.MenuType.GENERIC_9x6, id, inventory, container, 6);
      this.player = player;
      this.container = container;
   }

   @FunctionalInterface
   protected interface Factory {
      ButtonMenu create(int id, Inventory inventory, SimpleContainer container, ServerPlayer player);
   }

   protected static void open(ServerPlayer player, String title, Factory factory) {
      SimpleContainer container = new SimpleContainer(SIZE);
      player.openMenu(new SimpleMenuProvider((id, inv, p) -> {
         ButtonMenu menu = factory.create(id, inv, container, (ServerPlayer)p);
         menu.refresh();
         return menu;
      }, Component.literal(title)));
   }

   /** Vuelve a pintar el menú entero. */
   public final void refresh() {
      for (int i = 0; i < SIZE; i++) {
         this.container.setItem(i, Icons.filler());
      }

      this.build();
      this.broadcastChanges();
   }

   protected void set(int slot, ItemStack stack) {
      this.container.setItem(slot, stack);
   }

   protected void clear(int from, int to) {
      for (int i = from; i < to; i++) {
         this.container.setItem(i, ItemStack.EMPTY);
      }
   }

   protected abstract void build();

   protected abstract void onClick(int slot, int button, ClickType type);

   @Override
   public void clicked(int slot, int button, ClickType type, Player who) {
      if (slot >= 0 && slot < SIZE) {
         if (who == this.player) {
            this.onClick(slot, button, type);
         }

         // El cliente ya ha dado por hecho el clic: se le vuelve a mandar todo para que no se quede
         // con un objeto fantasma en el cursor.
         this.sendAllDataToRemote();
         return;
      }

      if (type == ClickType.QUICK_MOVE) {
         return;
      }

      super.clicked(slot, button, type, who);
   }

   @Override
   public ItemStack quickMoveStack(Player who, int index) {
      return ItemStack.EMPTY;
   }

   @Override
   public boolean stillValid(Player who) {
      return who == this.player;
   }
}
