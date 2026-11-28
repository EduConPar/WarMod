package com.warmod.mail;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.warmod.WarMod;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * El correo en disco, en {@code data/warmod/mail.json}.
 *
 * <p>Va en un fichero aparte del estado político porque crece y caduca a otro ritmo: guardar un «visto»
 * no debería reescribir todas las naciones. Si el fichero está roto se aparta con otro nombre y se
 * empieza de cero; perder el correo es malo, pero pisar el fichero roto sería peor.
 */
public final class MailStore {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   private final Path file;

   public MailStore(Path file) {
      this.file = file;
   }

   public void load(MailBook book) {
      if (!Files.exists(this.file)) {
         book.loadFrom(List.of(), 1);
         return;
      }

      try {
         Data data = GSON.fromJson(Files.readString(this.file, StandardCharsets.UTF_8), Data.class);
         book.loadFrom(data == null || data.threads == null ? List.of() : data.threads, data == null ? 1 : data.nextId);
      } catch (IOException | JsonParseException e) {
         Path aside = this.file.resolveSibling("mail.json.corrupt-" + System.currentTimeMillis());
         WarMod.LOGGER.error("El fichero de correo está roto; se aparta a {} y se empieza vacío", aside, e);
         try {
            Files.move(this.file, aside, StandardCopyOption.REPLACE_EXISTING);
         } catch (IOException moveError) {
            WarMod.LOGGER.error("No se pudo apartar el fichero de correo roto", moveError);
         }

         book.loadFrom(List.of(), 1);
      }
   }

   public synchronized void save(MailBook book) {
      Data data = new Data();
      data.nextId = book.nextId();
      data.threads.addAll(book.all());
      try {
         Files.createDirectories(this.file.getParent());
         Path tmp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
         Files.writeString(tmp, GSON.toJson(data), StandardCharsets.UTF_8);
         try {
            Files.move(tmp, this.file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
         } catch (IOException atomicUnsupported) {
            Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (IOException e) {
         WarMod.LOGGER.error("No se pudo guardar el correo", e);
      }
   }

   static final class Data {
      int schemaVersion = 1;
      long nextId = 1;
      List<MailThread> threads = new ArrayList<>();
   }
}
