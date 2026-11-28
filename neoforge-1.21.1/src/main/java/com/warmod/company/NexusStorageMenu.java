package com.warmod.company;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;

/**
 * El almacén del nexo abierto: un cofre doble de verdad, con objetos de verdad.
 *
 * <p>Se abre desde el menú de la compañía, desde donde sea. Lo único que añade a un cofre es saber de
 * qué compañía es, para que {@link CompanyService} pueda cerrarlo a todo el que lo tenga abierto antes
 * de soltar el contenido al suelo, o cuando atacan el nexo. Sin eso, alguien con el almacén abierto
 * mientras rompen el nexo sacaría los objetos y a la vez caerían al suelo.
 */
public class NexusStorageMenu extends ChestMenu {
   private final String companyId;

   NexusStorageMenu(int id, Inventory inventory, SimpleContainer container, String companyId) {
      super(MenuType.GENERIC_9x6, id, inventory, container, 6);
      this.companyId = companyId;
   }

   public String companyId() {
      return this.companyId;
   }

   /** Vale mientras la compañía tenga el nexo plantado y no lo estén atacando; la distancia no cuenta. */
   @Override
   public boolean stillValid(Player player) {
      CompanyService service = CompanyService.get();
      return service != null && service.storageStillValid(this.companyId);
   }

   @Override
   public void removed(Player player) {
      super.removed(player);
      CompanyService service = CompanyService.get();
      if (service != null) {
         service.onStorageClosed(player, this.companyId);
      }
   }
}
