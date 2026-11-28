package com.warmod.mail;

import java.util.HashMap;
import java.util.Map;

/** Un mensaje dentro de un hilo. */
public class MailMessage {
   /** Dirección en nombre de la cual se escribió, como {@link MailAddress#key()}. */
   public String from;
   /** Quién lo escribió de verdad: un líder que escribe como su nación sigue firmando con su nombre. */
   public String author;
   public String authorName;
   public String text;
   public long sentAt;
   /** Cuándo lo vio por primera vez alguien de cada dirección destinataria. */
   public Map<String, Long> seen = new HashMap<>();

   public MailMessage() {
   }

   public MailMessage(String from, String author, String authorName, String text, long sentAt) {
      this.from = from;
      this.author = author;
      this.authorName = authorName;
      this.text = text;
      this.sentAt = sentAt;
   }

   void normalize() {
      if (this.seen == null) {
         this.seen = new HashMap<>();
      }
   }
}
