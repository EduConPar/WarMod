package com.warmod.menu;

import com.warmod.domain.WarRecord;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.war.WarChronicle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Una guerra por dentro: quién contra quién, por qué, qué batallas hubo y qué pasó.
 *
 * <p>Los dos bandos van arriba y enfrentados, cada uno con su estandarte y el atacante marcado: es
 * lo primero que se quiere saber de una guerra y no debería haber que leerlo en una lista. Debajo,
 * las batallas en fila —una por batalla, con sus muertos— y los eventos en el tooltip de la crónica.
 *
 * <p>El libro tiene su propio hueco porque es el único sitio del menú del que sale algo: si un
 * administrador subió una crónica escrita, se la lleva; si no, se lleva la plantilla generada para
 * escribirla y pedir que la suban.
 */
public class WarDetailScreen implements WarScreen {
   private static final int ATTACKER = 11;
   private static final int VERSUS = 13;
   private static final int DEFENDER = 15;
   private static final int CASUS = 22;
   private static final int BATTLES = 30;
   private static final int EVENTS = 32;
   private static final int BOOK = 40;
   private static final int BACK = 45;

   private final String warId;
   private final int fromPage;

   public WarDetailScreen(String warId, int fromPage) {
      this.warId = warId;
      this.fromPage = fromPage;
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

      RegistryAccess registries = menu.player().level().registryAccess();
      boolean ongoing = record.endedAt == 0L;

      menu.container().setItem(4, Icons.of(Items.WRITTEN_BOOK, (ongoing ? "§c" : "§6") + record.name,
         ongoing ? Msg.raw("warmod.ui.war_detail.1") : Msg.raw("warmod.ui.war_detail.2"),
         Msg.raw("warmod.ui.war_detail.3") + WarChronicle.formatWhen(record.startedAtServerDate, record.startedAt),
         ongoing ? "§8—" : Msg.raw("warmod.ui.war_detail.4") + WarChronicle.formatWhen(record.endedAtServerDate, record.endedAt),
         "",
         record.winner != null && !record.winner.isBlank() ? Msg.raw("warmod.ui.war_detail.5") + record.winner : Msg.raw("warmod.ui.war_detail.6"),
         "§7" + record.totalDeaths + Msg.raw("warmod.ui.war_detail.7")));

      menu.container().setItem(ATTACKER, side(menu, registries, record.attackerId, record.attackerName, true, record));
      menu.container().setItem(DEFENDER, side(menu, registries, record.defenderId, record.defenderName, false, record));
      menu.container().setItem(VERSUS, Icons.of(Items.IRON_SWORD, Msg.raw("warmod.ui.war_detail.8"),
         record.independence ? Msg.raw("warmod.ui.war_detail.9") : Msg.raw("warmod.ui.war_detail.10"),
         record.independence ? Msg.raw("warmod.ui.war_detail.11") : ""));

      menu.container().setItem(CASUS, Icons.titled(Items.PAPER, Msg.raw("warmod.ui.war_detail.12"), casusLore(record)));

      menu.container().setItem(BATTLES, battlesIcon(record));
      menu.container().setItem(EVENTS, eventsIcon(record));
      menu.container().setItem(BOOK, bookIcon(record));
      menu.container().setItem(BACK, Icons.back());
   }

   private static ItemStack battlesIcon(WarRecord record) {
      List<String> lore = new ArrayList<>();
      lore.add("§7" + record.battles.size() + (record.battles.size() == 1 ? Msg.raw("warmod.ui.war_detail.13") : Msg.raw("warmod.ui.war_detail.14")));
      lore.add("§c" + record.totalDeaths + Msg.raw("warmod.ui.war_detail.7"));
      if (!record.battles.isEmpty()) {
         WarRecord.BattleRecord worst = record.battles.stream()
            .max(java.util.Comparator.comparingInt(WarBattlesScreen::intensity))
            .orElse(null);
         if (worst != null) {
            lore.add("");
            lore.add(Msg.raw("warmod.ui.war_detail.15") + (worst.name == null || worst.name.isBlank() ? Msg.raw("warmod.ui.war_detail.16") : worst.name));
         }
      }

      lore.add("");
      lore.add(record.battles.isEmpty() ? Msg.raw("warmod.ui.war_detail.17") : Msg.raw("warmod.ui.war_detail.18"));
      return Icons.titled(Items.NETHERITE_SWORD, Msg.raw("warmod.ui.war_detail.19"), lore);
   }

   private static ItemStack eventsIcon(WarRecord record) {
      List<String> lore = new ArrayList<>();
      lore.add("§7" + record.events.size() + Msg.raw("warmod.ui.war_detail.20"));
      lore.add(Msg.raw("warmod.ui.war_detail.21") + record.battles.size() + Msg.raw("warmod.ui.war_detail.22"));
      lore.add("");
      lore.add(record.events.isEmpty() && record.battles.isEmpty()
         ? Msg.raw("warmod.ui.war_detail.23")
         : Msg.raw("warmod.ui.war_detail.24"));
      return Icons.titled(Items.BOOKSHELF, Msg.raw("warmod.ui.war_detail.25"), lore);
   }

   private static ItemStack side(WarMenu menu, RegistryAccess registries, String id, String name, boolean attacker, WarRecord record) {
      Zone zone = id == null ? null : menu.state().zone(id).orElse(null);
      List<String> lore = new ArrayList<>();
      lore.add(attacker ? Msg.raw("warmod.ui.war_detail.26") : Msg.raw("warmod.ui.war_detail.27"));
      lore.add(attacker ? Msg.raw("warmod.ui.war_detail.28") : Msg.raw("warmod.ui.war_detail.29"));
      if (zone == null) {
         lore.add("");
         lore.add(Msg.raw("warmod.ui.war_detail.30"));
      } else {
         lore.add("");
         lore.add("§7" + zone.chunks.size() + Msg.raw("warmod.ui.war_detail.31") + zone.members.size() + Msg.raw("warmod.ui.war_detail.32"));
      }

      if (!record.participants.isEmpty()) {
         lore.add("");
         lore.add(Msg.raw("warmod.ui.war_detail.33") + String.join(", ", record.participants));
      }

      String title = (attacker ? "§c" : "§a") + (name == null ? "?" : name);
      return zone != null
         ? Icons.banner(zone.banner, registries, title, lore)
         : Icons.titled(attacker ? Items.RED_BANNER : Items.GREEN_BANNER, title, lore);
   }

   private static List<String> casusLore(WarRecord record) {
      List<String> lore = new ArrayList<>();
      if (record.casusBelli == null || record.casusBelli.isBlank()) {
         lore.add(Msg.raw("warmod.ui.war_detail.34"));
         return lore;
      }

      lore.add(Msg.raw("warmod.ui.war_detail.35"));
      lore.add("");
      // El motivo lo escribe quien declara y puede ser largo: se parte para que quepa en el tooltip.
      for (String piece : wrap(record.casusBelli, 42)) {
         lore.add("§f" + piece);
      }

      return lore;
   }





   private static ItemStack bookIcon(WarRecord record) {
      if (record.book != null) {
         return Icons.of(Items.WRITTEN_BOOK, "§6« " + record.book.title + " »",
            Msg.raw("warmod.ui.war_detail.36") + record.book.author,
            "§7" + record.book.pages.size() + Msg.raw("warmod.ui.war_detail.37"),
            "",
            Msg.raw("warmod.ui.war_detail.38"));
      }

      return Icons.of(Items.WRITABLE_BOOK, Msg.raw("warmod.ui.war_detail.39"),
         Msg.raw("warmod.ui.war_detail.40"),
         Msg.raw("warmod.ui.war_detail.41"),
         "",
         Msg.raw("warmod.ui.war_detail.42"),
         Msg.raw("warmod.ui.war_detail.43"),
         Msg.raw("warmod.ui.war_detail.44"),
         Msg.raw("warmod.ui.war_detail.45") + record.warId + Msg.raw("warmod.ui.war_detail.46"));
   }

   /** Parte un texto largo por palabras, para que quepa en las líneas del tooltip. */
   private static List<String> wrap(String text, int width) {
      List<String> out = new ArrayList<>();
      StringBuilder line = new StringBuilder();
      for (String word : text.split("\\s+")) {
         if (line.length() > 0 && line.length() + 1 + word.length() > width) {
            out.add(line.toString());
            line.setLength(0);
         }

         if (line.length() > 0) {
            line.append(' ');
         }

         line.append(word);
      }

      if (line.length() > 0) {
         out.add(line.toString());
      }

      return out;
   }

   @Override
   public void onClick(WarMenu menu, int slot, int button, ClickType input, ServerPlayer player) {
      if (slot == BACK) {
         menu.show(new WarListScreen(this.fromPage));
         return;
      }

      if (slot == BATTLES) {
         menu.show(new WarBattlesScreen(this.warId, this.fromPage));
         return;
      }

      if (slot == EVENTS) {
         menu.show(new WarEventsScreen(this.warId, this.fromPage));
         return;
      }

      if (slot != BOOK) {
         return;
      }

      WarRecord record = menu.state().historyOf(this.warId).orElse(null);
      if (record == null) {
         menu.show(new WarListScreen(this.fromPage));
         return;
      }

      if (record.book != null) {
         WarChronicle.giveOrDrop(player, WarChronicle.writtenBook(record.book));
         player.sendSystemMessage(Msg.ok("warmod.war.history.book.taken", record.book.title));
         return;
      }

      WarChronicle.giveHistoryBook(player, record, WarChronicle.renderHistory(record));
      player.sendSystemMessage(Msg.ok("warmod.war.history.printed", record.name));
      player.sendSystemMessage(Msg.info("warmod.war.history.book.ask_admin", record.warId));
   }
}
