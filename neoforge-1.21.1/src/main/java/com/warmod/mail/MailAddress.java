package com.warmod.mail;

import java.util.Locale;
import java.util.Optional;

/**
 * A quién va o de quién viene un mensaje: una persona, una nación, una facción o una compañía.
 *
 * <p>Se guarda como texto ({@code nacion:castilla}, {@code jugador:<uuid>}) para que el fichero de correo
 * se lea a ojo y no dependa del orden de ningún enum.
 */
public record MailAddress(Kind kind, String id) {
   public enum Kind {
      PLAYER("jugador"),
      NATION("nacion"),
      FACTION("faccion"),
      COMPANY("compania");

      private final String word;

      Kind(String word) {
         this.word = word;
      }

      /** La palabra con la que se escribe en los comandos. */
      public String word() {
         return this.word;
      }

      public static Optional<Kind> byWord(String word) {
         for (Kind kind : values()) {
            if (kind.word.equals(word.toLowerCase(Locale.ROOT))) {
               return Optional.of(kind);
            }
         }

         return Optional.empty();
      }
   }

   public static MailAddress player(java.util.UUID id) {
      return new MailAddress(Kind.PLAYER, id.toString());
   }

   public static MailAddress nation(String id) {
      return new MailAddress(Kind.NATION, id);
   }

   public static MailAddress faction(String id) {
      return new MailAddress(Kind.FACTION, id);
   }

   public static MailAddress company(String id) {
      return new MailAddress(Kind.COMPANY, id);
   }

   public String key() {
      return this.kind.word + ":" + this.id;
   }

   public static Optional<MailAddress> parse(String key) {
      if (key == null) {
         return Optional.empty();
      }

      int colon = key.indexOf(':');
      if (colon <= 0 || colon == key.length() - 1) {
         return Optional.empty();
      }

      return Kind.byWord(key.substring(0, colon)).map(kind -> new MailAddress(kind, key.substring(colon + 1)));
   }

   @Override
   public String toString() {
      return this.key();
   }
}
