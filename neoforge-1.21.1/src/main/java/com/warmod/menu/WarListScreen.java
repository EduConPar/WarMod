package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.domain.WarRecord;
import com.warmod.domain.Zone;
import com.warmod.war.WarChronicle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Todas las guerras que ha habido, de la más reciente a la más vieja.
 *
 * <p>Cada una se pinta con el estandarte de quien atacó, que es lo que la gente recuerda de una
 * guerra: quién la empezó. Las que siguen abiertas van marcadas y las primeras de la lista.
 */
public class WarListScreen implements WarScreen {
   private static final int PER_PAGE = 28;
   private static final int FIRST = 10;
   private static final int PREV = 45;
   private static final int NEXT = 53;
   private static final int INFO = 49;

   private final List<String> shown = new ArrayList<>();
   private int page;

   public WarListScreen() {
      this(0);
   }

   public WarListScreen(int page) {
      this.page = page;
   }

   @Override
   public void build(WarMenu menu) {
      for (int i = 0; i < WarMenu.SIZE; i++) {
         menu.container().setItem(i, Icons.filler());
      }

      this.shown.clear();
      List<WarRecord> all = new ArrayList<>(menu.state().history());
      // Las abiertas arriba, y dentro de cada grupo lo más reciente primero.
      all.sort((a, b) -> {
         boolean oa = a.endedAt == 0L;
         boolean ob = b.endedAt == 0L;
         return oa != ob ? Boolean.compare(ob, oa) : Long.compare(b.startedAt, a.startedAt);
      });

      int pages = Math.max(1, (all.size() + PER_PAGE - 1) / PER_PAGE);
      this.page = Math.max(0, Math.min(this.page, pages - 1));

      menu.container().setItem(4, Icons.of(Items.WRITTEN_BOOK, Msg.raw("warmod.ui.war_list.1"),
         "§7" + all.size() + Msg.raw("warmod.ui.war_list.2"),
         "§7" + all.stream().filter(r -> r.endedAt == 0L).count() + Msg.raw("warmod.ui.war_list.3"),
         "", Msg.raw("warmod.ui.war_list.4")));

      var registries = menu.player().level().registryAccess();
      int from = this.page * PER_PAGE;
      for (int i = from; i < all.size() && i - from < PER_PAGE; i++) {
         WarRecord record = all.get(i);
         this.shown.add(record.warId);
         menu.container().setItem(slotFor(i - from), card(menu, record, registries));
      }

      if (all.isEmpty()) {
         menu.container().setItem(22, Icons.of(Items.BARRIER, Msg.raw("warmod.ui.war_list.5"),
            Msg.raw("warmod.ui.war_list.6")));
      }

      if (pages > 1) {
         menu.container().setItem(INFO, Icons.of(Items.PAPER, Msg.raw("warmod.ui.war_list.7") + (this.page + 1) + Msg.raw("warmod.ui.war_list.8") + pages,
            "§7" + all.size() + Msg.raw("warmod.ui.war_list.9")));
         if (this.page > 0) {
            menu.container().setItem(PREV, Icons.of(Items.ARROW, Msg.raw("warmod.ui.war_list.10")));
         }

         if (this.page < pages - 1) {
            menu.container().setItem(NEXT, Icons.of(Items.ARROW, Msg.raw("warmod.ui.war_list.11")));
         }
      }
   }

   /** Cuatro filas de siete, dejando libres las columnas de los bordes. */
   private static int slotFor(int index) {
      return FIRST + (index / 7) * 9 + index % 7;
   }

   private static ItemStack card(WarMenu menu, WarRecord record, net.minecraft.core.RegistryAccess registries) {
      boolean ongoing = record.endedAt == 0L;
      List<String> lore = new ArrayList<>();
      lore.add(ongoing ? Msg.raw("warmod.ui.war_list.12") : Msg.raw("warmod.ui.war_list.13"));
      lore.add(Msg.raw("warmod.ui.war_list.14") + WarChronicle.formatWhen(record.startedAtServerDate, record.startedAt));
      if (!ongoing) {
         lore.add(Msg.raw("warmod.ui.war_list.15") + WarChronicle.formatWhen(record.endedAtServerDate, record.endedAt));
      }

      if (record.independence) {
         lore.add(Msg.raw("warmod.ui.war_list.16"));
      }

      lore.add("");
      lore.add(Msg.raw("warmod.ui.war_list.17") + (record.attackerName == null ? "?" : record.attackerName));
      lore.add(Msg.raw("warmod.ui.war_list.18") + (record.defenderName == null ? "?" : record.defenderName));
      if (record.winner != null && !record.winner.isBlank()) {
         lore.add(Msg.raw("warmod.ui.war_list.19") + record.winner);
      }

      lore.add("");
      lore.add("§7" + record.battles.size() + Msg.raw("warmod.ui.war_list.20") + record.totalDeaths + Msg.raw("warmod.ui.war_list.21"));
      lore.add(record.book != null ? Msg.raw("warmod.ui.war_list.22") : Msg.raw("warmod.ui.war_list.23"));
      lore.add("");
      lore.add(Msg.raw("warmod.ui.war_list.24"));

      Zone attacker = record.attackerId == null ? null : menu.state().zone(record.attackerId).orElse(null);
      String title = (ongoing ? "§c" : "§f") + record.name;
      return attacker != null
         ? Icons.banner(attacker.banner, registries, title, lore)
         : Icons.titled(Items.IRON_SWORD, title, lore);
   }

   @Override
   public void onClick(WarMenu menu, int slot, int button, ClickType input, ServerPlayer player) {
      if (slot == PREV) {
         menu.show(new WarListScreen(this.page - 1));
         return;
      }

      if (slot == NEXT) {
         menu.show(new WarListScreen(this.page + 1));
         return;
      }

      for (int i = 0; i < this.shown.size(); i++) {
         if (slotFor(i) == slot) {
            menu.show(new WarDetailScreen(this.shown.get(i), this.page));
            return;
         }
      }
   }
}
