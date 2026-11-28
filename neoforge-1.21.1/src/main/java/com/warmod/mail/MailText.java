package com.warmod.mail;

import java.util.ArrayList;
import java.util.List;

/**
 * Cuánto ocupa un texto con la fuente de Minecraft, para partirlo en líneas en el servidor, que no
 * tiene la fuente: así una pantalla de FancyMenu no tiene que volver a partirlas a su manera.
 *
 * <p>Los anchos son los de la fuente por defecto, con el píxel de separación incluido. Lo que no está
 * en la tabla cuenta como un carácter ancho, para que en la duda la línea salga corta y no se salga.
 * Los códigos {@code §x} no ocupan.
 */
public final class MailText {
   private MailText() {
   }

   /** Ancho en píxeles, sin negrita. */
   public static int width(String text) {
      int width = 0;
      for (int i = 0; i < text.length(); i++) {
         char c = text.charAt(i);
         if (c == '§' && i + 1 < text.length()) {
            i++;
            continue;
         }

         width += advance(c);
      }

      return width;
   }

   static int advance(char c) {
      return switch (c) {
         case 'i', '!', '.', ',', ':', ';', '|', '\'', '·' -> 2;
         case 'l', '`', 'í', 'ì', 'ï', 'î' -> 3;
         case ' ', 'I', 't', '[', ']', '(', ')', '{', '}', '"', '*' -> 4;
         case 'f', 'k', '<', '>' -> 5;
         case '@', '~' -> 7;
         default -> c < 128 || "áéóúñüÁÉÍÓÚÑÜàèòùç¿¡".indexOf(c) >= 0 ? 6 : 9;
      };
   }

   /** El texto entero si cabe en {@code maxWidth} píxeles; si no, cortado y con «…» al final. */
   public static String ellipsize(String text, int maxWidth) {
      if (width(text) <= maxWidth) {
         return text;
      }

      int room = maxWidth - width("…");
      int end = text.length();
      while (end > 0 && width(text.substring(0, end)) > room) {
         end--;
      }

      return text.substring(0, end).stripTrailing() + "…";
   }

   /** Parte el texto por palabras en líneas de como mucho {@code maxWidth} píxeles. Una palabra que no cabe se corta. */
   public static List<String> wrap(String text, int maxWidth) {
      List<String> out = new ArrayList<>();
      StringBuilder line = new StringBuilder();
      for (String word : text.trim().split(" +")) {
         if (word.isEmpty()) {
            continue;
         }

         String candidate = line.isEmpty() ? word : line + " " + word;
         if (width(candidate) <= maxWidth) {
            line.setLength(0);
            line.append(candidate);
            continue;
         }

         if (!line.isEmpty()) {
            out.add(line.toString());
            line.setLength(0);
         }

         // La palabra sola tampoco cabe: a trozos.
         while (width(word) > maxWidth) {
            int cut = 1;
            while (cut < word.length() && width(word.substring(0, cut + 1)) <= maxWidth) {
               cut++;
            }

            out.add(word.substring(0, cut));
            word = word.substring(cut);
         }

         line.append(word);
      }

      if (!line.isEmpty()) {
         out.add(line.toString());
      }

      return out;
   }
}
