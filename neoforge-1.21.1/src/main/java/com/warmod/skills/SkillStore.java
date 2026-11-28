package com.warmod.skills;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.warmod.WarMod;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * El progreso de cada jugador en los árboles, en {@code data/warmod/skills.json}.
 *
 * <p>Aparte de {@code classes.json} por lo mismo que ese va aparte de {@code state.json}: la clase se
 * elige una vez y esto cambia a menudo, y un fichero roto no debe llevarse el otro por delante.
 */
public final class SkillStore {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final Type MAP_TYPE = new TypeToken<LinkedHashMap<String, SkillProgress>>() {
   }.getType();

   private static Path file;
   private static final Map<UUID, SkillProgress> PROGRESS = new HashMap<>();

   private SkillStore() {
   }

   public static void load(Path stateFile) {
      file = stateFile;
      PROGRESS.clear();
      if (!Files.exists(stateFile)) {
         return;
      }

      try {
         Map<String, SkillProgress> raw = GSON.fromJson(Files.readString(stateFile, StandardCharsets.UTF_8), MAP_TYPE);
         if (raw == null) {
            return;
         }

         raw.forEach((uuid, progress) -> {
            try {
               if (progress != null) {
                  PROGRESS.put(UUID.fromString(uuid), progress);
               }
            } catch (IllegalArgumentException e) {
               WarMod.LOGGER.warn("UUID inválido '{}' en {}; se ignora esa línea", uuid, stateFile);
            }
         });
      } catch (IOException | RuntimeException e) {
         // Igual que ClassStore: sin datos todo el mundo empieza de cero, pero el fichero no se pisa.
         file = null;
         WarMod.LOGGER.error("No se pudo leer {}; los árboles de habilidades NO se guardarán esta sesión", stateFile, e);
      }
   }

   /** El progreso del jugador. Si no tenía, se le crea uno vacío (sin guardarlo todavía). */
   public static SkillProgress get(UUID player) {
      return PROGRESS.computeIfAbsent(player, uuid -> new SkillProgress());
   }

   /** El progreso de un jugador como JSON, para que otro mod pueda guardarlo por su cuenta. */
   public static String exportJson(UUID player) {
      return GSON.toJson(get(player));
   }

   /** Lee un progreso exportado sin ponérselo a nadie, para mirar uno guardado. Vacío o roto: a cero. */
   public static SkillProgress parse(String json) {
      if (json != null && !json.isBlank()) {
         try {
            SkillProgress progress = GSON.fromJson(json, SkillProgress.class);
            if (progress != null) {
               return progress;
            }
         } catch (RuntimeException e) {
            WarMod.LOGGER.warn("Progreso de habilidades ilegible", e);
         }
      }

      return new SkillProgress();
   }

   /** Le pone a un jugador un progreso guardado antes. Un JSON vacío o roto lo deja a cero. */
   public static void importJson(UUID player, String json) {
      SkillProgress progress = null;
      if (json != null && !json.isBlank()) {
         try {
            progress = GSON.fromJson(json, SkillProgress.class);
         } catch (RuntimeException e) {
            WarMod.LOGGER.warn("Progreso de habilidades ilegible para {}", player, e);
         }
      }

      PROGRESS.put(player, progress == null ? new SkillProgress() : progress);
   }

   /** Olvida el progreso de un jugador: lo usa quien borra un personaje. */
   public static void clear(UUID player) {
      PROGRESS.remove(player);
   }

   public static void save() {
      if (file == null) {
         return;
      }

      Map<String, SkillProgress> raw = new LinkedHashMap<>();
      PROGRESS.forEach((uuid, progress) -> raw.put(uuid.toString(), progress));

      try {
         Files.createDirectories(file.getParent());
         Path temp = file.resolveSibling(file.getFileName() + ".tmp");
         Files.writeString(temp, GSON.toJson(raw), StandardCharsets.UTF_8);
         Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
      } catch (IOException e) {
         WarMod.LOGGER.error("No se pudo guardar {}", file, e);
      }
   }
}
