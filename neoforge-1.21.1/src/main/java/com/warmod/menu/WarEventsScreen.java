package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.domain.WarRecord;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Lo que pasó en una guerra, día a día del calendario del servidor.
 *
 * <p>Se agrupa por día y no en una lista corrida porque una guerra se cuenta por jornadas: «el 2 del
 * 5 cayó la capital y esa misma tarde se firmó la paz» es una frase, y tres líneas sueltas con la
 * misma fecha delante no lo son.
 *
 * <p>Las batallas entran aquí como un suceso más, en su día. Verlas aparte de lo que provocaron
 * obliga a cruzar dos pantallas para entender una tarde.
 */
public class WarEventsScreen implements WarScreen {
   private static final int PER_PAGE = 28;
   private static final int FIRST = 10;
   private static final int PREV = 45;
   private static final int NEXT = 53;
   private static final int BACK = 49;

   private final String warId;
   private final int fromPage;
   private int page;

   public WarEventsScreen(String warId, int fromPage) {
      this(warId, fromPage, 0);
   }

   public WarEventsScreen(String warId, int fromPage, int page) {
      this.warId = warId;
      this.fromPage = fromPage;
      this.page = page;
   }

   @Override
   public void build(WarMenu menu) {
      for (int i = 0; i < WarMenu.SIZE; i++) {
         menu.container().setItem(i, Icons.filler());
      }

      WarRecord record = menu.state().historyOf(this.warId).orElse(null);
      if (record == null) {
         menu.show(new WarListScreen(this.fromPage));
         return;
      }

      List<Map.Entry<String, List<String>>> days = new ArrayList<>(byDay(record).entrySet());
      int pages = Math.max(1, (days.size() + PER_PAGE - 1) / PER_PAGE);
      this.page = Math.max(0, Math.min(this.page, pages - 1));

      int total = days.stream().mapToInt(e -> e.getValue().size()).sum();
      menu.container().setItem(4, Icons.of(Items.BOOKSHELF, Msg.raw("warmod.ui.war_events.1") + record.name,
         "§7" + total + Msg.raw("warmod.ui.war_events.2") + days.size() + Msg.raw("warmod.ui.war_events.3"),
         "",
         Msg.raw("warmod.ui.war_events.4")));

      int from = this.page * PER_PAGE;
      for (int i = from; i < days.size() && i - from < PER_PAGE; i++) {
         menu.container().setItem(slotFor(i - from), dayIcon(days.get(i).getKey(), days.get(i).getValue()));
      }

      if (days.isEmpty()) {
         menu.container().setItem(22, Icons.of(Items.BARRIER, Msg.raw("warmod.ui.war_events.5")));
      }

      if (pages > 1) {
         if (this.page > 0) {
            menu.container().setItem(PREV, Icons.of(Items.ARROW, Msg.raw("warmod.ui.war_events.6") + this.page));
         }

         if (this.page < pages - 1) {
            menu.container().setItem(NEXT, Icons.of(Items.ARROW, Msg.raw("warmod.ui.war_events.7") + (this.page + 2) + " →"));
         }
      }

      menu.container().setItem(BACK, Icons.back());
   }

   /**
    * Sucesos y batallas juntos, agrupados por la fecha del calendario del servidor y en el orden en
    * que ocurrieron. Los registros viejos sin fecha de calendario caen todos en un grupo aparte.
    */
   private static Map<String, List<String>> byDay(WarRecord record) {
      List<Object[]> all = new ArrayList<>();
      for (WarRecord.EventRecord event : record.events) {
         all.add(new Object[]{event.at, event.serverDate, "§7• " + event.message});
      }

      int number = 0;
      for (WarRecord.BattleRecord battle : record.battles) {
         number++;
         String name = battle.name != null && !battle.name.isBlank() ? battle.name : Msg.raw("warmod.ui.war_events.8") + number;
         all.add(new Object[]{battle.foughtAt, battle.foughtAtServerDate,
            "§c⚔ " + name + " §8— " + battle.deaths + Msg.raw("warmod.ui.war_events.9") + Math.max(1L, battle.durationMillis / 60000L) + " min"});
      }

      all.sort((a, b) -> Long.compare((Long)a[0], (Long)b[0]));

      Map<String, List<String>> days = new LinkedHashMap<>();
      for (Object[] entry : all) {
         String day = entry[1] == null ? Msg.raw("warmod.ui.war_events.10") : (String)entry[1];
         days.computeIfAbsent(day, k -> new ArrayList<>()).add((String)entry[2]);
      }

      return days;
   }

   private static int slotFor(int index) {
      return FIRST + (index / 7) * 9 + index % 7;
   }

   private static ItemStack dayIcon(String day, List<String> lines) {
      List<String> lore = new ArrayList<>();
      lore.add("§7" + lines.size() + (lines.size() == 1 ? Msg.raw("warmod.ui.war_events.11") : Msg.raw("warmod.ui.war_events.12")));
      lore.add("");
      lore.addAll(lines);
      return Icons.titled(Items.CLOCK, "§e" + day, lore);
   }

   @Override
   public void onClick(WarMenu menu, int slot, int button, ClickType input, ServerPlayer player) {
      if (slot == BACK) {
         menu.show(new WarDetailScreen(this.warId, this.fromPage));
      } else if (slot == PREV) {
         menu.show(new WarEventsScreen(this.warId, this.fromPage, this.page - 1));
      } else if (slot == NEXT) {
         menu.show(new WarEventsScreen(this.warId, this.fromPage, this.page + 1));
      }
   }
}
