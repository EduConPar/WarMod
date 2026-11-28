package com.warmod.mail;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Todo el correo del servidor y sus reglas, sin nada de Minecraft para poder probarlo aparte.
 *
 * <p>Escribir a alguien con quien ya se tiene un hilo a dos sigue ese hilo: así una negociación queda
 * junta aunque se retome días después con {@code escribir} en vez de {@code responder}.
 *
 * <p>Un mensaje se borra cuando todos sus destinatarios lo han visto y han pasado los días fijados desde
 * la última de esas vistas. Las direcciones que ya no existen —una nación disuelta— no cuentan como
 * destinatario pendiente, y un hilo sin mensajes desaparece.
 */
public final class MailBook {
   public static final int MAX_TEXT = 512;
   public static final int MAX_MESSAGES_PER_THREAD = 200;

   private final Map<String, MailThread> threads = new LinkedHashMap<>();
   private long nextId = 1;
   private Runnable onChange = () -> {
   };

   public void setOnChange(Runnable onChange) {
      this.onChange = onChange;
   }

   private void changed() {
      this.onChange.run();
   }

   public Collection<MailThread> all() {
      return this.threads.values();
   }

   public Optional<MailThread> thread(String id) {
      return Optional.ofNullable(this.threads.get(id));
   }

   /** Los hilos en los que está alguna de esas direcciones, lo último primero. */
   public List<MailThread> threadsFor(Set<String> addressKeys) {
      return this.threads.values().stream()
         .filter(t -> t.participants.stream().anyMatch(addressKeys::contains))
         .sorted(Comparator.comparingLong((MailThread t) -> t.updatedAt).reversed())
         .toList();
   }

   /** Limpia el texto: sin códigos de formato y con un largo máximo. */
   public static String clean(String text) {
      String plain = text == null ? "" : text.replace('§', ' ').strip();
      return plain.length() > MAX_TEXT ? plain.substring(0, MAX_TEXT) : plain;
   }

   /** Escribe de una dirección a otra, siguiendo el hilo a dos que ya tengan si lo hay. */
   public Optional<Posted> send(MailAddress from, MailAddress to, String author, String authorName, String text, long now) {
      String body = clean(text);
      if (body.isEmpty() || from.equals(to)) {
         return Optional.empty();
      }

      MailThread thread = this.threads.values().stream()
         .filter(t -> t.participants.size() == 2 && t.involves(from.key()) && t.involves(to.key()))
         .findFirst()
         .orElse(null);
      if (thread == null) {
         thread = new MailThread("h" + this.nextId++, List.of(from.key(), to.key()), now);
         this.threads.put(thread.id, thread);
      }

      return Optional.of(this.append(thread, from, author, authorName, body, now));
   }

   /** Contesta en un hilo. Solo puede hacerlo quien participa en él. */
   public Optional<Posted> reply(MailThread thread, MailAddress from, String author, String authorName, String text, long now) {
      String body = clean(text);
      if (body.isEmpty() || !thread.involves(from.key())) {
         return Optional.empty();
      }

      return Optional.of(this.append(thread, from, author, authorName, body, now));
   }

   private Posted append(MailThread thread, MailAddress from, String author, String authorName, String body, long now) {
      MailMessage message = new MailMessage(from.key(), author, authorName, body, now);
      thread.messages.add(message);
      while (thread.messages.size() > MAX_MESSAGES_PER_THREAD) {
         thread.messages.remove(0);
      }

      thread.updatedAt = now;
      this.changed();
      return new Posted(thread, message);
   }

   /** Esa dirección ha visto el hilo entero. @return si había algo sin ver */
   public boolean markSeen(MailThread thread, String addressKey, long now) {
      boolean changed = false;
      for (MailMessage message : thread.messages) {
         if (this.markSeen(message, addressKey, now)) {
            changed = true;
         }
      }

      if (changed) {
         this.changed();
      }

      return changed;
   }

   /** Solo ese mensaje. No avisa del cambio: quien llama agrupa varios. */
   public boolean markSeen(MailMessage message, String addressKey, long now) {
      if (message.from.equals(addressKey) || message.seen.containsKey(addressKey)) {
         return false;
      }

      message.seen.put(addressKey, now);
      return true;
   }

   public void flush() {
      this.changed();
   }

   /**
    * Borra lo caducado.
    *
    * @param seenTtl  cuánto se guarda un mensaje desde que lo vio el último de sus destinatarios
    * @param maxAge   cuánto se guarda como mucho aunque nadie lo lea; 0 para no poner límite
    * @param exists   si una dirección sigue existiendo
    * @return cuántos mensajes se han borrado
    */
   public int sweep(long now, long seenTtl, long maxAge, Predicate<String> exists) {
      int removed = 0;
      Iterator<MailThread> threadIt = this.threads.values().iterator();
      while (threadIt.hasNext()) {
         MailThread thread = threadIt.next();
         Iterator<MailMessage> it = thread.messages.iterator();
         while (it.hasNext()) {
            MailMessage message = it.next();
            if (expired(thread, message, now, seenTtl, maxAge, exists)) {
               it.remove();
               removed++;
            }
         }

         if (thread.messages.isEmpty()) {
            threadIt.remove();
         }
      }

      if (removed > 0) {
         this.changed();
      }

      return removed;
   }

   private static boolean expired(MailThread thread, MailMessage message, long now, long seenTtl, long maxAge, Predicate<String> exists) {
      if (maxAge > 0 && now - message.sentAt >= maxAge) {
         return true;
      }

      long lastSeen = message.sentAt;
      for (String participant : thread.participants) {
         if (participant.equals(message.from) || !exists.test(participant)) {
            continue;
         }

         Long seenAt = message.seen.get(participant);
         if (seenAt == null) {
            return false;
         }

         lastSeen = Math.max(lastSeen, seenAt);
      }

      return now - lastSeen >= seenTtl;
   }

   public void loadFrom(Collection<MailThread> loaded, long loadedNextId) {
      this.threads.clear();
      long highest = 0;
      for (MailThread thread : loaded) {
         thread.normalize();
         this.threads.put(thread.id, thread);
         try {
            highest = Math.max(highest, Long.parseLong(thread.id.substring(1)));
         } catch (RuntimeException ignored) {
            // Un id raro no rompe nada; solo no cuenta para el siguiente.
         }
      }

      this.nextId = Math.max(loadedNextId, highest + 1);
   }

   public long nextId() {
      return this.nextId;
   }

   /** El mensaje recién escrito y el hilo en el que ha quedado. */
   public record Posted(MailThread thread, MailMessage message) {
   }
}
