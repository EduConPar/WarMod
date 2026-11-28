package com.warmod.classes;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.warmod.WarMod;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/**
 * Los hechizos entre los que elige el mago, distintos para cada jugador.
 *
 * <p>La lista no se guarda: sale de una semilla hecha con el UUID del jugador, la del mundo y su número
 * de tirada, así que se puede recalcular al confirmar y comprobar que lo elegido estaba de verdad en
 * ella. Lo único que se guarda es ese número (en {@code data/warmod/class_offers.json}), que sube cada
 * vez que el jugador estrena clase: cada personaje nuevo tiene su propia lista, y salir y volver a
 * entrar no da otra.
 */
public final class ClassOffer {
   private static final Gson GSON = new Gson();
   private static final Map<UUID, Integer> ROLLS = new HashMap<>();
   private static Path file;

   private ClassOffer() {
   }

   /** Se llama al arrancar el servidor, junto a {@link ClassStore#load}. */
   public static void load(Path rollsFile) {
      file = rollsFile;
      ROLLS.clear();
      if (!Files.exists(rollsFile)) {
         return;
      }

      try {
         Map<String, Integer> raw = GSON.fromJson(
            Files.readString(rollsFile, StandardCharsets.UTF_8), new TypeToken<LinkedHashMap<String, Integer>>() {
            }.getType()
         );
         if (raw != null) {
            raw.forEach((uuid, roll) -> {
               try {
                  ROLLS.put(UUID.fromString(uuid), roll);
               } catch (IllegalArgumentException e) {
                  WarMod.LOGGER.warn("UUID inválido '{}' en {}; se ignora esa línea", uuid, rollsFile);
               }
            });
         }
      } catch (IOException | RuntimeException e) {
         // Sin el fichero cada uno vuelve a su primera lista, que no rompe nada; no se sobrescribe.
         file = null;
         WarMod.LOGGER.error("No se pudo leer {}; las tiradas de hechizos NO se guardarán esta sesión", rollsFile, e);
      }
   }

   /** Una lista nueva para la próxima vez que elija clase. Se le manda ya, para que la pantalla no enseñe la vieja. */
   public static void reroll(ServerPlayer player) {
      ROLLS.merge(player.getUUID(), 1, Integer::sum);
      save();
      send(player);
   }

   private static void save() {
      if (file == null) {
         return;
      }

      Map<String, Integer> raw = new LinkedHashMap<>();
      ROLLS.forEach((uuid, roll) -> raw.put(uuid.toString(), roll));
      try {
         Files.createDirectories(file.getParent());
         Files.writeString(file, GSON.toJson(raw), StandardCharsets.UTF_8);
      } catch (IOException e) {
         WarMod.LOGGER.error("No se pudo guardar {}", file, e);
      }
   }

   /** Vacía si Iron's Spellbooks no está o el mago no elige hechizos. */
   public static List<String> spells(ServerPlayer player) {
      int count = WarMod.config.mageSpellOffer;
      if (!WarMod.ironsSpellbooksLoaded || count <= 0 || WarMod.config.mageStartingSpells <= 0) {
         return List.of();
      }

      UUID id = player.getUUID();
      long roll = ROLLS.getOrDefault(id, 0);
      long seed = id.getMostSignificantBits() ^ id.getLeastSignificantBits() ^ player.serverLevel().getServer().overworld().getSeed()
         ^ roll * 0x9E3779B97F4A7C15L;
      try {
         return com.warmod.compat.SpellbookCompat.offer(seed, count);
      } catch (Throwable t) {
         WarMod.LOGGER.error("Clases: no se pudo preparar la lista de hechizos del mago", t);
         return List.of();
      }
   }

   /** Cuántos tiene que elegir: los que da la config, sin pasar de los que se le ofrecen. */
   public static int spellsToPick(List<String> offer) {
      return Math.min(WarMod.config.mageStartingSpells, offer.size());
   }

   /** Se la manda a su cliente, para la pantalla de FancyMenu. Sin el mod en el cliente no hace nada. */
   public static void send(ServerPlayer player) {
      if (!net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(player.connection, ClassOfferPayload.TYPE.id())) {
         return;
      }

      net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new ClassOfferPayload(spells(player)));
   }
}
