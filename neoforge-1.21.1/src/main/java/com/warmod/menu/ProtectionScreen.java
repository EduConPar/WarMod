package com.warmod.menu;

import com.warmod.domain.NationPermission;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.protection.Protection;
import com.warmod.protection.ProtectionCosts;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * El apartado que mantiene viva la protección.
 *
 * <p>Funciona como el armario de Rust: hay una casilla donde se dejan materiales, y lo que se deje
 * ahí se convierte en tiempo. El precio no es un número fijo, sale del territorio que hay que cubrir,
 * y sube de material en cuanto la cantidad pasaría de un stack.
 */
public class ProtectionScreen extends ZoneScreen {
   /**
    * Las tres casillas donde se sueltan los materiales, centradas en el cofre. Son las únicas del
    * menú que admiten objetos.
    */
   private static final int DEPOSIT_FIRST = 30;
   private static final int DEPOSIT_LAST = 32;
   private static final int STATUS = 4;
   private static final int HOPPER = 22;
   private static final int HOW = 8;
   private static final int TABLE = 53;
   private static final int FRAME_LEFT = DEPOSIT_FIRST - 1;
   private static final int FRAME_RIGHT = DEPOSIT_LAST + 1;
   private static final int BACK = 45;

   @Override
   public boolean isDepositSlot(int slot) {
      return slot >= DEPOSIT_FIRST && slot <= DEPOSIT_LAST;
   }

   @Override
   public void build(NationMenu menu, Zone zone) {
      for (int i = 0; i < NationMenu.SIZE; i++) {
         if (!this.isDepositSlot(i)) {
            menu.container().setItem(i, Icons.filler());
         }
      }

      boolean capital = Protection.hasCapital(zone);
      boolean guarded = Protection.isProtected(zone);
      double days = Protection.daysLeft(zone);
      List<String> lore = new ArrayList<>();
      lore.add(Msg.raw("warmod.ui.protection.1") + zone.chunks.size() + Msg.raw("warmod.ui.protection.2"));
      lore.add(Msg.raw("warmod.ui.protection.3") + String.format("%.1f", ProtectionCosts.drainPerDay(zone.chunks.size())) + Msg.raw("warmod.ui.protection.4"));
      lore.add("");
      lore.add(guarded ? Msg.raw("warmod.ui.protection.5") + ProtectionCosts.formatDays(days) : Msg.raw("warmod.ui.protection.6"));

      if (!capital) {
         lore.add("");
         lore.add(Msg.raw("warmod.ui.protection.7"));
         lore.add(Msg.raw("warmod.ui.protection.8"));
         lore.add(Msg.raw("warmod.ui.protection.9"));
      } else {
         lore.add("");
         lore.add(Msg.raw("warmod.ui.protection.10"));
         lore.add(Msg.raw("warmod.ui.protection.11"));
      }

      Item statusItem = !capital ? Items.BARRIER : (guarded ? Items.NETHERITE_BLOCK : Items.CRACKED_STONE_BRICKS);
      String statusName = !capital ? Msg.raw("warmod.ui.protection.12") : (guarded ? Msg.raw("warmod.ui.protection.13") : Msg.raw("warmod.ui.protection.6"));
      menu.container().setItem(STATUS, Icons.titled(statusItem, statusName, lore));

      menu.container().setItem(HOW, Icons.infoHead(Msg.raw("warmod.ui.protection.14"), howLore()));
      menu.container().setItem(TABLE, Icons.infoHead(Msg.raw("warmod.ui.protection.15"), tableLore(zone)));

      // El marco de las casillas de depósito cambia de color con el estado, para que se vea de un
      // vistazo si lo que se deja ahí está manteniendo algo vivo o encendiéndolo por primera vez.
      ItemStack frame = Icons.of(guarded ? Items.LIME_STAINED_GLASS_PANE : Items.RED_STAINED_GLASS_PANE, " ");
      menu.container().setItem(FRAME_LEFT, frame);
      menu.container().setItem(FRAME_RIGHT, frame.copy());

      menu.container()
         .setItem(HOPPER, Icons.of(Items.HOPPER, capital ? Msg.raw("warmod.ui.protection.16") : Msg.raw("warmod.ui.protection.17"),
            Msg.raw("warmod.ui.protection.18"),
            Msg.raw("warmod.ui.protection.19"),
            Msg.raw("warmod.ui.protection.20"),
            "", Msg.raw("warmod.ui.protection.21")));

      menu.container().setItem(BACK, Icons.back());
   }

   /** Lo que hay que entender del sistema antes de dejar nada. */
   private static List<String> howLore() {
      return List.of(
         Msg.raw("warmod.ui.protection.22"),
         Msg.raw("warmod.ui.protection.23"),
         Msg.raw("warmod.ui.protection.24"),
         Msg.raw("warmod.ui.protection.25"),
         "",
         Msg.raw("warmod.ui.protection.26"),
         Msg.raw("warmod.ui.protection.27"),
         Msg.raw("warmod.ui.protection.28"),
         Msg.raw("warmod.ui.protection.29"),
         "",
         Msg.raw("warmod.ui.protection.30"),
         Msg.raw("warmod.ui.protection.31"),
         Msg.raw("warmod.ui.protection.32"),
         Msg.raw("warmod.ui.protection.33"),
         "",
         Msg.raw("warmod.ui.protection.34")
      );
   }

   /** Cuánto tiempo compra cada material con el territorio que la nación tiene ahora mismo. */
   private static List<String> tableLore(Zone zone) {
      int chunks = zone.chunks.size();
      double drain = ProtectionCosts.drainPerDay(chunks);
      List<String> lore = new ArrayList<>();
      lore.add(Msg.raw("warmod.ui.protection.1") + chunks + Msg.raw("warmod.ui.protection.2"));
      lore.add(Msg.raw("warmod.ui.protection.3") + String.format("%.1f", drain) + Msg.raw("warmod.ui.protection.4"));
      lore.add("");
      lore.add(Msg.raw("warmod.ui.protection.35"));

      for (ProtectionCosts.Tier tier : ProtectionCosts.TIERS) {
         if (drain <= 0.0) {
            lore.add("§f" + tier.name() + Msg.raw("warmod.ui.protection.36"));
            continue;
         }

         String one = ProtectionCosts.formatDays(tier.value() / drain);
         String stack = ProtectionCosts.formatDays(tier.value() * 64.0 / drain);
         lore.add("§f" + tier.name() + " §8→ §a" + one + Msg.raw("warmod.ui.protection.37") + stack);
      }

      lore.add("");
      lore.add(Msg.raw("warmod.ui.protection.38") + ProtectionCosts.TIER_RATIO + Msg.raw("warmod.ui.protection.39"));
      return lore;
   }

   /**
    * Convierte en tiempo lo que se haya dejado en la casilla. Se hace al soltar y no con un botón de
    * confirmar para que el jugador vea subir el contador según deposita.
    */
   @Override
   public void onDeposit(NationMenu menu, int slot) {
      if (!this.isDepositSlot(slot)) {
         return;
      }

      Zone zone = menu.zone();
      ItemStack stack = menu.container().getItem(slot);
      if (zone == null || stack.isEmpty()) {
         return;
      }

      ProtectionCosts.Tier tier = ProtectionCosts.tierOf(stack.getItem());
      if (tier == null) {
         return;
      }

      if (!Protection.hasPermission(menu.state(), zone, menu.player().getUUID(), NationPermission.PROTECTION)) {
         menu.player().sendSystemMessage(Msg.err("warmod.protection.no_permission"));
         return;
      }

      if (!Protection.hasCapital(zone)) {
         menu.player().sendSystemMessage(Msg.err("warmod.protection.no_capital"));
         return;
      }

      int amount = stack.getCount();
      double added = (double)amount * tier.value();
      menu.container().setItem(slot, ItemStack.EMPTY);
      Protection.addFuel(menu.state(), zone, added);
      menu.player()
         .sendSystemMessage(
            Msg.ok(
               "warmod.protection.added",
               String.valueOf(amount),
               tier.name().toLowerCase(),
               ProtectionCosts.formatDays(Protection.daysLeft(zone))
            )
         );
      menu.refresh();
   }

   @Override
   public void onClick(NationMenu menu, Zone zone, int slot, int button, ClickType input, ServerPlayer player) {
      if (slot == BACK) {
         menu.show(new MainScreen());
      }
   }
}
