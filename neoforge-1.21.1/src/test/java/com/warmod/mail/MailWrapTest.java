package com.warmod.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class MailWrapTest {
   @Test
   void measuresWithTheMinecraftFont() {
      // h,o,a = 6; l = 3; espacio = 4; i = 2
      assertEquals(21, MailText.width("hola"));
      assertEquals(21 + 4 + 2, MailText.width("hola i"));
      assertEquals(21, MailText.width("§6hola§r"));
   }

   @Test
   void wrapsByWordsWithinTheWidth() {
      // «hay que abolir» = 73; con « el» serían 86
      List<String> lines = MailText.wrap("hay que abolir el capitalismo ya mismo", 80);
      assertEquals(List.of("hay que abolir", "el capitalismo", "ya mismo"), lines);
      lines.forEach(line -> assertTrue(MailText.width(line) <= 80, line));
   }

   @Test
   void cutsWordsLongerThanALine() {
      // seis «a» son 36 píxeles justos; «aaaa cd» serían 40
      List<String> lines = MailText.wrap("ab aaaaaaaaaa cd", 36);
      assertEquals(List.of("ab", "aaaaaa", "aaaa", "cd"), lines);
   }

   @Test
   void ellipsizesWhatDoesNotFit() {
      assertEquals("hola", MailText.ellipsize("hola", 21));
      // «…» cuenta como ancho (9): en 30 píxeles caben «hola» (21) y los puntos
      assertEquals("hola…", MailText.ellipsize("hola mundo", 30));
   }

   @Test
   void collapsesRepeatedSpaces() {
      assertEquals(List.of("a b"), MailText.wrap("  a   b ", 100));
   }
}
