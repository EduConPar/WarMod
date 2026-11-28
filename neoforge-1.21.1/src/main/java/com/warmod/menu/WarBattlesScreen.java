package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.domain.WarRecord;
import com.warmod.war.WarChronicle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Las batallas de una guerra, cada una con su espada.
 *
 * <p>La espada dice de un vistazo lo encarnizada que fue, y la medida es <b>muertos por hora de
 * pelea</b>, no muertos a secas: veinte bajas en una escaramuza de diez minutos son una carnicería,
 * y las mismas repartidas en dos horas de asedio son otra cosa. El total sigue contando, porque una
 * batalla corta y sangrienta con cuatro muertos tampoco es una masacre.
 */
public class WarBattlesScreen implements WarScreen {
   private static final int PER_PAGE = 28;
   private static final int FIRST = 10;
   private static final int PREV = 45;
   private static final int NEXT = 53;
   private static final int BACK = 49;

   /** De menos a más encarnizada: la espada sube con la intensidad. */
   private static final Item[] BLADES = {
      Items.WOODEN_SWORD, Items.STONE_SWORD, Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD
   };
   private static final String[] GRADES = {
      Msg.raw("warmod.ui.war_battles.1"), Msg.raw("warmod.ui.war_battles.2"), Msg.raw("warmod.ui.war_battles.3"), Msg.raw("warmod.ui.war_battles.4"), Msg.raw("warmod.ui.war_battles.5")
   };

   private final String warId;
   private final int fromPage;
   private int page;

   public WarBattlesScreen(String warId, int fromPage) {
      this(warId, fromPage, 0);
   }

   public WarBattlesScreen(String warId, int fromPage, int page) {
      this.warId = warId;
      this.fromPage = fromPage;
      this.page = page;
   }

   /**
    * De 0 a 4. Manda el ritmo de bajas, y el total sube o baja un escalón para que ni una escaramuza
    * sangrienta de dos muertos pase por masacre ni un asedio largo con cincuenta pase por refriega.
    */
   static int intensity(WarRecord.BattleRecord battle) {
      if (battle.deaths == 0) {
         return 0;
      }

      double rate = battle.deathsPerHour();
      int grade = rate >= 30.0 ? 4 : rate >= 15.0 ? 3 : rate >= 6.0 ? 2 : 1;
      if (battle.deaths >= 25) {
         grade = Math.min(4, grade + 1);
      } else if (battle.deaths <= 3) {
         // Un puñado de bajas no es una batalla dura por rápida que fuera: el ritmo engaña cuando
         // el total es minúsculo, y dos muertos en cinco minutos salían de carnicería.
         grade = Math.min(grade, 1);
      }

      return grade;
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

      // Las últimas primero: de una guerra larga se recuerda cómo acabó.
      List<WarRecord.BattleRecord> battles = new ArrayList<>(record.battles);
      java.util.Collections.reverse(battles);
      int pages = Math.max(1, (battles.size() + PER_PAGE - 1) / PER_PAGE);
      this.page = Math.max(0, Math.min(this.page, pages - 1));

      menu.container().setItem(4, Icons.of(Items.NETHERITE_SWORD, Msg.raw("warmod.ui.war_battles.6") + record.name,
         "§7" + record.battles.size() + Msg.raw("warmod.ui.war_battles.7"),
         "§7" + record.totalDeaths + Msg.raw("warmod.ui.war_battles.8"),
         "",
         Msg.raw("warmod.ui.war_battles.9"),
         Msg.raw("warmod.ui.war_battles.10")));

      int from = this.page * PER_PAGE;
      for (int i = from; i < battles.size() && i - from < PER_PAGE; i++) {
         int number = record.battles.size() - i;
         menu.container().setItem(slotFor(i - from), icon(battles.get(i), number));
      }

      if (battles.isEmpty()) {
         menu.container().setItem(22, Icons.of(Items.BARRIER, Msg.raw("warmod.ui.war_battles.11")));
      }

      if (pages > 1) {
         if (this.page > 0) {
            menu.container().setItem(PREV, Icons.of(Items.ARROW, Msg.raw("warmod.ui.war_battles.12") + this.page));
         }

         if (this.page < pages - 1) {
            menu.container().setItem(NEXT, Icons.of(Items.ARROW, Msg.raw("warmod.ui.war_battles.13") + (this.page + 2) + " →"));
         }
      }

      menu.container().setItem(BACK, Icons.back());
   }

   private static int slotFor(int index) {
      return FIRST + (index / 7) * 9 + index % 7;
   }

   private static ItemStack icon(WarRecord.BattleRecord battle, int number) {
      int grade = intensity(battle);
      long minutes = Math.max(1L, battle.durationMillis / 60000L);
      String name = battle.name != null && !battle.name.isBlank() ? battle.name : Msg.raw("warmod.ui.war_battles.14") + number;

      List<String> lore = new ArrayList<>();
      lore.add(GRADES[grade]);
      lore.add("§7" + WarChronicle.formatWhen(battle.foughtAtServerDate, battle.foughtAt));
      lore.add("");
      lore.add("§c" + battle.deaths + Msg.raw("warmod.ui.war_battles.15") + Math.round(battle.deathsPerHour()) + Msg.raw("warmod.ui.war_battles.16"));
      lore.add(Msg.raw("warmod.ui.war_battles.17") + minutes + Msg.raw("warmod.ui.war_battles.18") + battle.plannedMinutes() + " min");
      if (battle.forCapital) {
         lore.add(Msg.raw("warmod.ui.war_battles.19"));
      }

      if (!battle.highlights.isEmpty()) {
         lore.add("");
         lore.add(Msg.raw("warmod.ui.war_battles.20"));
         for (String h : battle.highlights) {
            lore.add("§7• " + h);
         }
      }

      if (!battle.participants.isEmpty()) {
         lore.add("");
         lore.add("§8" + String.join(", ", battle.participants));
      }

      return Icons.titled(BLADES[grade], "§f" + number + ". " + name, lore);
   }

   @Override
   public void onClick(WarMenu menu, int slot, int button, ClickType input, ServerPlayer player) {
      if (slot == BACK) {
         menu.show(new WarDetailScreen(this.warId, this.fromPage));
      } else if (slot == PREV) {
         menu.show(new WarBattlesScreen(this.warId, this.fromPage, this.page - 1));
      } else if (slot == NEXT) {
         menu.show(new WarBattlesScreen(this.warId, this.fromPage, this.page + 1));
      }
   }
}
