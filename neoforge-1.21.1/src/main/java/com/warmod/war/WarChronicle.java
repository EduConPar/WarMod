package com.warmod.war;

import com.warmod.domain.WarRecord;
import com.warmod.i18n.Msg;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.server.network.Filterable;

/**
 * La cronica de una guerra: el resumen en texto y los libros que salen de el.
 *
 * <p>Vive fuera del comando porque lo enseñan dos sitios: {@code /war history} y el menu de guerras,
 * y el resumen tiene que ser exactamente el mismo en los dos.
 */
public final class WarChronicle {
   /** El mismo formato que usa el comando, para que la crónica se lea igual en los dos sitios. */
   private static final java.text.SimpleDateFormat DATE = new java.text.SimpleDateFormat("dd/MM/yyyy");

   private WarChronicle() {
   }

   public static List<String> renderHistory(WarRecord record) {
      List<String> lines = new ArrayList<>();
      lines.add("=== " + record.name + " ===");
      lines.add(Msg.raw("warmod.war.history.participants", String.join(", ", record.participants)));
      lines.add(
         Msg.raw(
            "warmod.war.history.dates",
            formatWhen(record.startedAtServerDate, record.startedAt),
            record.endedAt == 0L ? Msg.raw("warmod.war.history.ongoing") : formatWhen(record.endedAtServerDate, record.endedAt)
         )
      );
      if (record.winner != null && !record.winner.isBlank()) {
         lines.add(Msg.raw("warmod.war.history.winner", record.winner));
      }

      lines.add(Msg.raw("warmod.war.history.deaths", String.valueOf(record.totalDeaths)));
      if (!record.battles.isEmpty()) {
         lines.add(Msg.raw("warmod.war.history.battles_header", String.valueOf(record.battles.size())));
         int number = 1;

         for (WarRecord.BattleRecord battle : record.battles) {
            String name = battle.name != null && !battle.name.isBlank() ? battle.name : Msg.raw("warmod.war.history.battle_default", String.valueOf(number));
            lines.add(
               " "
                  + number
                  + ". "
                  + name
                  + " — "
                  + formatWhen(battle.foughtAtServerDate, battle.foughtAt)
                  + " — "
                  + Msg.raw(
                     "warmod.war.history.battle_line",
                     String.valueOf(battle.durationMillis / 60000L),
                     String.valueOf(battle.deaths),
                     String.join(", ", battle.participants)
                  )
            );
            number++;
         }
      }

      if (!record.events.isEmpty()) {
         lines.add(Msg.raw("warmod.war.history.events_header"));

         for (WarRecord.EventRecord event : record.events) {
            lines.add(" [" + formatWhen(event.serverDate, event.at) + "] " + event.message);
         }
      }

      return lines;
   }

   public static String formatWhen(String serverDate, long timestampMillis) {
      String real = DATE.format(new Date(timestampMillis));
      return serverDate == null ? real : serverDate + " (" + real + ")";
   }

   public static ItemStack writtenBook(WarRecord.BookRecord book) {
      List<Filterable<Component>> pages = new ArrayList<>();

      for (String page : book.pages) {
         pages.add(Filterable.passThrough(Component.literal(page)));
      }

      ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
      String title = book.title == null || book.title.isBlank() ? "?" : book.title;
      stack.set(
         DataComponents.WRITTEN_BOOK_CONTENT,
         new WrittenBookContent(Filterable.passThrough(title), book.author == null ? "?" : book.author, 0, pages, true)
      );
      return stack;
   }

   public static void giveOrDrop(ServerPlayer player, ItemStack stack) {
      if (!player.getInventory().add(stack)) {
         player.drop(stack, true, false);
      }
   }

   public static void giveHistoryBook(ServerPlayer player, WarRecord record, List<String> lines) {
      List<Filterable<String>> pages = new ArrayList<>();
      StringBuilder page = new StringBuilder();
      int linesUsed = 0;

      for (String line : lines) {
         List<String> pieces = new ArrayList<>();
         int maxChunk = 252;

         for (int start = 0; start < line.length() || pieces.isEmpty(); start += maxChunk) {
            pieces.add(line.substring(start, Math.min(line.length(), start + maxChunk)));
         }

         for (String piece : pieces) {
            int needed = Math.max(1, (piece.length() + 18 - 1) / 18);
            if (linesUsed > 0 && linesUsed + needed > 14) {
               pages.add(Filterable.passThrough(page.toString()));
               page.setLength(0);
               linesUsed = 0;
            }

            if (page.length() > 0) {
               page.append('\n');
            }

            page.append(piece);
            linesUsed += needed;
         }
      }

      if (page.length() > 0) {
         pages.add(Filterable.passThrough(page.toString()));
      }

      ItemStack book = new ItemStack(Items.WRITABLE_BOOK);
      book.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(pages));
      book.set(DataComponents.CUSTOM_NAME, Component.literal(record.name));
      if (!player.getInventory().add(book)) {
         player.drop(book, true, false);
      }
   }
}
