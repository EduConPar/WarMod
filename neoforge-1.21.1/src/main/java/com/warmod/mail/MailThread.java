package com.warmod.mail;

import java.util.ArrayList;
import java.util.List;

/** Una conversación entre direcciones. Todo el correo va en hilos, aunque sea de un solo mensaje. */
public class MailThread {
   public String id;
   /** Las direcciones que participan, como {@link MailAddress#key()}. La primera es quien lo abrió. */
   public List<String> participants = new ArrayList<>();
   public List<MailMessage> messages = new ArrayList<>();
   public long createdAt;
   public long updatedAt;

   public MailThread() {
   }

   MailThread(String id, List<String> participants, long now) {
      this.id = id;
      this.participants = new ArrayList<>(participants);
      this.createdAt = now;
      this.updatedAt = now;
   }

   public boolean involves(String addressKey) {
      return this.participants.contains(addressKey);
   }

   /** ¿Hay algo que esa dirección no haya visto? */
   public boolean unreadFor(String addressKey) {
      return this.messages.stream().anyMatch(m -> !m.from.equals(addressKey) && !m.seen.containsKey(addressKey));
   }

   public long unreadCount(String addressKey) {
      return this.messages.stream().filter(m -> !m.from.equals(addressKey) && !m.seen.containsKey(addressKey)).count();
   }

   void normalize() {
      if (this.participants == null) {
         this.participants = new ArrayList<>();
      }

      if (this.messages == null) {
         this.messages = new ArrayList<>();
      }

      this.messages.forEach(MailMessage::normalize);
   }
}
