package com.warmod.classes;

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
import java.util.Optional;
import java.util.UUID;

/**
 * Qué clase tiene cada jugador, en {@code data/warmod/classes.json}.
 *
 * <p>Va aparte de {@code state.json} a propósito: ese fichero guarda la política —naciones,
 * facciones, guerras— y se reescribe entero cada vez que algo cambia ahí. La clase de un jugador se
 * elige una vez y no se vuelve a tocar, así que mezclarlos solo serviría para que un fichero
 * corrupto se llevara por delante al otro.
 *
 * <p>Se guarda el id de texto de la clase y no su {@code ordinal()}: reordenar el enum no puede
 * convertir a todos los magos en guerreros.
 */
public final class ClassStore {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final Type MAP_TYPE = new TypeToken<LinkedHashMap<String, String>>() {
   }.getType();

   private static Path file;
   private static final Map<UUID, PlayerClass> CLASSES = new HashMap<>();

   private ClassStore() {
   }

   /** Se llama al arrancar el servidor, igual que {@code CalendarDays.load}. */
   public static void load(Path stateFile) {
      file = stateFile;
      CLASSES.clear();
      if (!Files.exists(stateFile)) {
         return;
      }

      try {
         Map<String, String> raw = GSON.fromJson(Files.readString(stateFile, StandardCharsets.UTF_8), MAP_TYPE);
         if (raw == null) {
            return;
         }

         raw.forEach((uuid, classId) -> {
            try {
               PlayerClass.byId(classId)
                  .ifPresentOrElse(
                     playerClass -> CLASSES.put(UUID.fromString(uuid), playerClass),
                     () -> WarMod.LOGGER.warn("Clase desconocida '{}' para {}; ese jugador volverá a elegir", classId, uuid)
                  );
            } catch (IllegalArgumentException e) {
               WarMod.LOGGER.warn("UUID inválido '{}' en {}; se ignora esa línea", uuid, stateFile);
            }
         });
      } catch (IOException | RuntimeException e) {
         // Sin clases cargadas todo el mundo vuelve a elegir, que es molesto pero no rompe nada; lo
         // que no se hace es sobrescribir el fichero, para no perder lo que hubiera dentro.
         file = null;
         WarMod.LOGGER.error("No se pudo leer {}; las clases NO se guardarán esta sesión", stateFile, e);
      }
   }

   public static Optional<PlayerClass> get(UUID player) {
      return Optional.ofNullable(CLASSES.get(player));
   }

   public static boolean has(UUID player) {
      return CLASSES.containsKey(player);
   }

   public static void set(UUID player, PlayerClass playerClass) {
      CLASSES.put(player, playerClass);
      save();
   }

   /** Deja al jugador sin clase: la próxima vez que entre volverá a ver el menú. */
   public static void clear(UUID player) {
      if (CLASSES.remove(player) != null) {
         save();
      }
   }

   private static void save() {
      if (file == null) {
         return;
      }

      Map<String, String> raw = new LinkedHashMap<>();
      CLASSES.forEach((uuid, playerClass) -> raw.put(uuid.toString(), playerClass.id));

      try {
         Files.createDirectories(file.getParent());
         Files.writeString(file, GSON.toJson(raw), StandardCharsets.UTF_8);
      } catch (IOException e) {
         WarMod.LOGGER.error("No se pudo guardar {}", file, e);
      }
   }
}
