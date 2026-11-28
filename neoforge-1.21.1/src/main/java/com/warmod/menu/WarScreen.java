package com.warmod.menu;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;

/** Una pantalla del menú de guerras. */
public interface WarScreen {
   void build(WarMenu menu);

   void onClick(WarMenu menu, int slot, int button, ClickType input, ServerPlayer player);
}
