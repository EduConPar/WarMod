package com.warmod.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MailBookTest {
   private static final long DAY = 24L * 60 * 60 * 1000;
   private static final long NOW = 1_000_000_000L;

   private final MailBook book = new MailBook();
   private final MailAddress lobos = MailAddress.company("lobos");
   private final MailAddress castilla = MailAddress.nation("castilla");
   private final MailAddress pepe = MailAddress.player(UUID.randomUUID());

   @Test
   void addressRoundTrip() {
      assertEquals(this.castilla, MailAddress.parse("nacion:castilla").orElseThrow());
      assertEquals(this.pepe, MailAddress.parse(this.pepe.key()).orElseThrow());
      assertTrue(MailAddress.parse("reino:x").isEmpty());
      assertTrue(MailAddress.parse("nacion:").isEmpty());
   }

   @Test
   void writingAgainFollowsTheSameThread() {
      MailThread first = this.book.send(this.lobos, this.castilla, "a", "A", "¿Guerra?", NOW).orElseThrow().thread();
      MailThread second = this.book.send(this.castilla, this.lobos, "b", "B", "Hablemos", NOW + 1).orElseThrow().thread();
      assertSame(first, second);
      assertEquals(2, first.messages.size());
      MailThread other = this.book.send(this.lobos, this.pepe, "a", "A", "Hola", NOW + 2).orElseThrow().thread();
      assertFalse(other == first);
      assertEquals(other, this.book.threadsFor(Set.of(this.lobos.key())).get(0), "lo último primero");
   }

   @Test
   void onlyParticipantsReplyAndTextIsCleaned() {
      MailThread thread = this.book.send(this.lobos, this.castilla, "a", "A", "hola", NOW).orElseThrow().thread();
      assertTrue(this.book.reply(thread, this.pepe, "p", "P", "me cuelo", NOW).isEmpty());
      assertTrue(this.book.send(this.lobos, this.castilla, "a", "A", "   ", NOW).isEmpty());
      String text = this.book.reply(thread, this.castilla, "b", "B", "§ckolor", NOW).orElseThrow().message().text;
      assertFalse(text.contains("§"));
   }

   @Test
   void unreadAndSeen() {
      MailThread thread = this.book.send(this.lobos, this.castilla, "a", "A", "hola", NOW).orElseThrow().thread();
      assertTrue(thread.unreadFor(this.castilla.key()));
      assertFalse(thread.unreadFor(this.lobos.key()), "lo propio no cuenta como sin leer");
      assertTrue(this.book.markSeen(thread, this.castilla.key(), NOW + 5));
      assertFalse(this.book.markSeen(thread, this.castilla.key(), NOW + 6));
      assertFalse(thread.unreadFor(this.castilla.key()));
   }

   @Test
   void deletedSevenDaysAfterBeingSeen() {
      MailThread thread = this.book.send(this.lobos, this.castilla, "a", "A", "hola", NOW).orElseThrow().thread();
      assertEquals(0, this.book.sweep(NOW + 30 * DAY, 7 * DAY, 0, a -> true), "sin ver no caduca");
      this.book.markSeen(thread, this.castilla.key(), NOW + 30 * DAY);
      assertEquals(0, this.book.sweep(NOW + 36 * DAY, 7 * DAY, 0, a -> true));
      assertEquals(1, this.book.sweep(NOW + 37 * DAY, 7 * DAY, 0, a -> true));
      assertTrue(this.book.thread(thread.id).isEmpty(), "el hilo vacío desaparece");
   }

   @Test
   void goneRecipientsAndMaxAge() {
      this.book.send(this.lobos, this.castilla, "a", "A", "hola", NOW);
      // Castilla ya no existe: nadie queda por leerlo, así que cuenta desde que se envió.
      assertEquals(1, this.book.sweep(NOW + 7 * DAY, 7 * DAY, 0, a -> !a.equals(this.castilla.key())));

      this.book.send(this.lobos, this.castilla, "a", "A", "hola", NOW);
      assertEquals(1, this.book.sweep(NOW + 61 * DAY, 7 * DAY, 60 * DAY, a -> true));
   }

   @Test
   void idsKeepGrowingAfterLoad() {
      MailThread thread = this.book.send(this.lobos, this.castilla, "a", "A", "hola", NOW).orElseThrow().thread();
      MailBook reloaded = new MailBook();
      reloaded.loadFrom(this.book.all(), 0);
      MailThread next = reloaded.send(this.lobos, this.pepe, "a", "A", "hola", NOW).orElseThrow().thread();
      assertFalse(next.id.equals(thread.id));
   }
}
