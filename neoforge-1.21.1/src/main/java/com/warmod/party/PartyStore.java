package com.warmod.party;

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
 * Las parties en disco, en {@code data/warmod/parties.json}: sobreviven a reinicios y desconexiones.
 * Las invitaciones no se guardan; caducan en minutos y no tiene sentido rescatarlas.
 *
 * <p>Igual que el correo: si el fichero está roto se aparta con otro nombre y se empieza de cero.
 */
public final class PartyStore {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   private final Path file;

   public PartyStore(Path file) {
      this.file = file;
   }

   public void load(PartyBook book) {
      if (!Files.exists(this.file)) {
         book.loadFrom(List.of());
         return;
      }

      try {
         Data data = GSON.fromJson(Files.readString(this.file, StandardCharsets.UTF_8), Data.class);
         book.loadFrom(data == null || data.parties == null ? List.of() : data.parties);
      } catch (IOException | JsonParseException e) {
         Path aside = this.file.resolveSibling("parties.json.corrupt-" + System.currentTimeMillis());
         WarMod.LOGGER.error("El fichero de parties está roto; se aparta a {} y se empieza vacío", aside, e);
         try {
            Files.move(this.file, aside, StandardCopyOption.REPLACE_EXISTING);
         } catch (IOException moveError) {
            WarMod.LOGGER.error("No se pudo apartar el fichero de parties roto", moveError);
         }

         book.loadFrom(List.of());
      }
   }

   public synchronized void save(PartyBook book) {
      Data data = new Data();
      data.parties.addAll(book.all());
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
         WarMod.LOGGER.error("No se pudieron guardar las parties", e);
      }
   }

   static final class Data {
      int schemaVersion = 1;
      List<Party> parties = new ArrayList<>();
   }
}
