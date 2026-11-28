package com.warmod.skills;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.warmod.WarMod;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Editar los árboles desde el juego y guardarlos.
 *
 * <p>Los árboles viven en JSON, así que editarlos es tocar ese JSON: aquí se guarda una copia en memoria
 * del de cada árbol, cada cambio la modifica y la vuelve a interpretar —si el resultado no es un árbol
 * válido, el cambio no entra—, y al guardar se escriben todos en un datapack dentro del mundo,
 * {@code <mundo>/datapacks/warmod_arboles}, que pisa a los que trae el mod.
 *
 * <p>Se escriben como datapack y no dentro del jar por lo evidente —un jar no se puede tocar en marcha— y
 * porque así el árbol viaja con el mundo, se puede copiar a otro servidor y se lee con cualquier editor de
 * texto. Es lo mismo que hace el mod de mazmorras con sus tablas de botín.
 */
public final class SkillTreeEditor {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   public static final String PACK_ID = "warmod_arboles";
   /** El formato de datapack de 1.21.1. */
   private static final int PACK_FORMAT = 48;

   /** El JSON vivo de cada árbol. Se llena la primera vez que se toca algo. */
   private static final Map<String, JsonObject> EDITED = new LinkedHashMap<>();
   private static boolean dirty;

   private SkillTreeEditor() {
   }

   /** Lo que se está editando ahora mismo, partiendo de lo que hay cargado. */
   private static JsonObject tree(String treeId) {
      return EDITED.computeIfAbsent(treeId, id -> {
         JsonObject all = JsonParser.parseString(SkillTrees.json()).getAsJsonObject();
         if (!all.has(id)) {
            throw new EditException("No hay ningún árbol que se llame " + id);
         }

         return all.getAsJsonObject(id).deepCopy();
      });
   }

   private static JsonArray nodes(JsonObject tree) {
      return tree.getAsJsonArray("nodes");
   }

   private static Optional<JsonObject> node(JsonObject tree, String nodeId) {
      for (JsonElement element : nodes(tree)) {
         JsonObject node = element.getAsJsonObject();
         if (node.get("id").getAsString().equals(nodeId)) {
            return Optional.of(node);
         }
      }

      return Optional.empty();
   }

   private static JsonObject require(JsonObject tree, String nodeId) {
      return node(tree, nodeId).orElseThrow(() -> new EditException("No hay ninguna habilidad que se llame " + nodeId));
   }

   /** Se lanza cuando el cambio no se puede hacer; el comando lo enseña tal cual. */
   public static class EditException extends RuntimeException {
      public EditException(String message) {
         super(message);
      }
   }

   // --- cambios ------------------------------------------------------------------------------------

   public static void move(String treeId, String nodeId, double x, double y) {
      JsonObject tree = tree(treeId);
      JsonObject node = require(tree, nodeId);
      node.addProperty("x", Math.round(x * 100.0) / 100.0);
      node.addProperty("y", Math.round(y * 100.0) / 100.0);
      apply(treeId, tree);
   }

   /** Un punto de estadística. El nombre sale de lo que da, como los demás. */
   public static void addStat(String treeId, String nodeId, String parent, String stat, int amount) {
      JsonObject tree = tree(treeId);
      if (node(tree, nodeId).isPresent()) {
         throw new EditException("Ya hay una habilidad con el id " + nodeId);
      }

      require(tree, parent);
      if (SkillStat.of(stat).isEmpty()) {
         throw new EditException("No existe la estadística " + stat);
      }

      JsonObject node = new JsonObject();
      node.addProperty("id", nodeId);
      node.addProperty("requires", parent);
      node.addProperty("cost", 1);
      node.addProperty("title", statTitle(stat, amount));
      node.addProperty("description", "");
      node.addProperty("icon", "minecraft:book");
      JsonObject stats = new JsonObject();
      stats.addProperty(stat.toLowerCase(Locale.ROOT), amount);
      node.add("stats", stats);
      placeNear(tree, node, parent);
      nodes(tree).add(node);
      apply(treeId, tree);
   }

   /** Una habilidad de Epic Fight. */
   public static void addSkill(String treeId, String nodeId, String parent, String skill, String title) {
      JsonObject tree = tree(treeId);
      if (node(tree, nodeId).isPresent()) {
         throw new EditException("Ya hay una habilidad con el id " + nodeId);
      }

      require(tree, parent);
      JsonObject node = new JsonObject();
      node.addProperty("id", nodeId);
      node.addProperty("requires", parent);
      node.addProperty("cost", 1);
      node.addProperty("title", title);
      node.addProperty("description", "");
      node.addProperty("icon", "minecraft:iron_sword");
      node.addProperty("epicfight_skill", skill);
      skillTexture(node, skill);

      placeNear(tree, node, parent);
      nodes(tree).add(node);
      apply(treeId, tree);
   }

   /** Al crear algo se pone justo debajo de su padre; moverlo luego es un arrastre. */
   private static void placeNear(JsonObject tree, JsonObject node, String parent) {
      JsonObject above = require(tree, parent);
      node.addProperty("x", above.has("x") ? above.get("x").getAsDouble() : 0.0);
      node.addProperty("y", (above.has("y") ? above.get("y").getAsDouble() : 0.0) + 1.0);
   }

   public static void remove(String treeId, String nodeId) {
      JsonObject tree = tree(treeId);
      JsonObject node = require(tree, nodeId);
      if (node.has("root") && node.get("root").getAsBoolean()) {
         throw new EditException("La raíz no se puede borrar: es lo que da la clase");
      }

      nodes(tree).remove(node);
      // Lo que colgaba de ella se queda sin ese requisito; si se queda sin ninguno, cuelga de su abuelo.
      List<String> orphans = new ArrayList<>();
      for (JsonElement element : nodes(tree)) {
         JsonObject other = element.getAsJsonObject();
         List<String> requires = new ArrayList<>(requiresOf(other));
         if (requires.remove(nodeId)) {
            if (requires.isEmpty()) {
               requires.addAll(requiresOf(node));
               orphans.add(other.get("id").getAsString());
            }

            setRequires(other, requires);
         }
      }

      apply(treeId, tree);
      if (!orphans.isEmpty()) {
         WarMod.LOGGER.info("Árboles: {} pasa(n) a colgar de lo que colgaba {}", orphans, nodeId);
      }
   }

   public static void setRequires(String treeId, String nodeId, List<String> parents) {
      JsonObject tree = tree(treeId);
      JsonObject node = require(tree, nodeId);
      for (String parent : parents) {
         require(tree, parent);
      }

      setRequires(node, parents);
      apply(treeId, tree);
   }

   public static void setStat(String treeId, String nodeId, String stat, int amount) {
      setStat(treeId, nodeId, stat, amount, false);
   }

   /**
    * Pone una estadística en una casilla.
    *
    * <p>Con {@code only} la casilla se queda <b>solo</b> con esa: es cambiarle el tipo, no añadirle otra. Va
    * en una sola operación a propósito —quitar la vieja y poner la nueva por separado dejaba por el camino el
    * nombre automático, y la casilla seguía llamándose como la estadística que ya no daba.
    */
   public static void setStat(String treeId, String nodeId, String stat, int amount, boolean only) {
      JsonObject tree = tree(treeId);
      JsonObject node = require(tree, nodeId);
      if (SkillStat.of(stat).isEmpty()) {
         throw new EditException("No existe la estadística " + stat);
      }

      if (amount != 0 && node.has("epicfight_skill")) {
         throw new EditException("Una casilla de habilidad solo da la habilidad, no estadísticas");
      }

      JsonObject stats = node.has("stats") ? node.getAsJsonObject("stats") : new JsonObject();
      // El nombre que le tocaría por lo que daba antes: sirve para saber si lo puso warMod o el usuario.
      String automatic = autoTitle(stats);
      if (only) {
         stats = new JsonObject();
      }

      String key = stat.toLowerCase(Locale.ROOT);
      if (amount == 0) {
         stats.remove(key);
      } else {
         stats.addProperty(key, amount);
      }

      node.add("stats", stats);
      // El nombre se mantiene al día solo si era el que warMod genera; uno puesto a mano no se toca.
      String now = autoTitle(stats);
      boolean named = node.has("title") && !node.get("title").getAsString().equals(automatic);
      if (now != null && !named) {
         node.addProperty("title", now);
      }

      apply(treeId, tree);
   }

   public static void setNumber(String treeId, String nodeId, String field, int value) {
      JsonObject tree = tree(treeId);
      require(tree, nodeId).addProperty(field, value);
      apply(treeId, tree);
   }

   public static void setString(String treeId, String nodeId, String field, String value) {
      JsonObject tree = tree(treeId);
      JsonObject node = require(tree, nodeId);
      boolean empty = value == null || value.isBlank() || value.equalsIgnoreCase("ninguno");
      if (empty) {
         node.remove(field);
      } else {
         node.addProperty(field, value);
      }

      // La habilidad trae su icono: se le pone el sprite de Epic Fight sin tener que escribir la ruta.
      if ("epicfight_skill".equals(field)) {
         if (empty) {
            node.remove("texture");
         } else {
            skillTexture(node, value);
            // Una casilla de habilidad no suma estadísticas: se le quitan en vez de dejarlas ahí sin contar.
            node.remove("stats");
         }
      }

      apply(treeId, tree);
   }

   /** El nombre que warMod le pondría a una casilla que solo da una estadística, o null si no es el caso. */
   private static String autoTitle(JsonObject stats) {
      if (stats.size() != 1) {
         return null;
      }

      Map.Entry<String, JsonElement> only = stats.entrySet().iterator().next();
      return statTitle(only.getKey(), only.getValue().getAsInt());
   }

   /**
    * Le pone a la casilla la textura con la que Epic Fight dibuja esa habilidad en su libro.
    *
    * <p>Si Epic Fight no está o no conoce la habilidad se deja lo que hubiera: mejor un icono puesto a mano
    * que ninguno.
    */
   private static void skillTexture(JsonObject node, String skill) {
      try {
         if (!WarMod.epicFightLoaded) {
            return;
         }

         String texture = com.warmod.compat.EpicFightCompat.skillTexture(skill);
         if (texture != null) {
            node.addProperty("texture", texture);
         }
      } catch (Throwable t) {
         try {
            WarMod.LOGGER.warn("No se pudo averiguar la textura de {}", skill, t);
         } catch (Throwable ignored) {
            // Fuera del juego —en las pruebas— no hay ni registro al que avisar ni textura que buscar.
         }
      }
   }

   // --- guardar y descartar ------------------------------------------------------------------------

   public static boolean hasChanges() {
      return dirty;
   }

   /** Tira los cambios sin guardar y vuelve a lo que haya en disco. */
   public static void discard(MinecraftServer server) {
      EDITED.clear();
      dirty = false;
      reload(server);
   }

   /**
    * Escribe todos los árboles editados en el datapack del mundo y recarga.
    *
    * @return cuántos se han escrito, o -1 si falló
    */
   public static int save(MinecraftServer server) {
      Path pack = server.getWorldPath(LevelResource.DATAPACK_DIR).resolve(PACK_ID);
      Path folder = pack.resolve("data").resolve(WarMod.MOD_ID).resolve(SkillTreeLoader.DIRECTORY);
      try {
         Files.createDirectories(folder);
         try (Writer writer = Files.newBufferedWriter(pack.resolve("pack.mcmeta"), StandardCharsets.UTF_8)) {
            JsonObject meta = new JsonObject();
            JsonObject inner = new JsonObject();
            inner.addProperty("pack_format", PACK_FORMAT);
            inner.addProperty("description", "warMod skill trees, edited in game");
            meta.add("pack", inner);
            GSON.toJson(meta, writer);
         }

         // Se escriben todos, no solo los tocados: así el fichero del mundo es la versión buena de todo.
         JsonObject all = JsonParser.parseString(SkillTrees.json()).getAsJsonObject();
         int count = 0;
         for (Map.Entry<String, JsonElement> entry : all.entrySet()) {
            try (Writer writer = Files.newBufferedWriter(folder.resolve(entry.getKey() + ".json"), StandardCharsets.UTF_8)) {
               GSON.toJson(entry.getValue(), writer);
            }

            count++;
         }

         EDITED.clear();
         dirty = false;
         reload(server);
         return count;
      } catch (IOException e) {
         WarMod.LOGGER.error("No se pudo escribir el datapack de árboles", e);
         return -1;
      }
   }

   /** Recarga los datapacks del mundo, encendiendo el nuestro si todavía no lo estaba. */
   private static void reload(MinecraftServer server) {
      PackRepository packs = server.getPackRepository();
      packs.reload();
      List<String> selected = new ArrayList<>(packs.getSelectedIds());
      String ours = "file/" + PACK_ID;
      if (packs.getAvailableIds().contains(ours) && !selected.contains(ours)) {
         selected.add(ours);
      }

      server.reloadResources(selected);
   }

   // --- interno ------------------------------------------------------------------------------------

   /** Comprueba que el árbol sigue siendo válido y lo pone en circulación. */
   private static void apply(String treeId, JsonObject tree) {
      SkillTree parsed;
      try {
         parsed = SkillTree.parse(treeId, tree);
      } catch (RuntimeException e) {
         // El árbol malo no llega a nadie: se olvida la copia y se vuelve a partir de lo que había.
         EDITED.remove(treeId);
         throw new EditException(e.getMessage());
      }

      Map<String, SkillTree> trees = new LinkedHashMap<>(SkillTrees.all());
      trees.put(treeId, parsed);
      JsonObject all = JsonParser.parseString(SkillTrees.json()).getAsJsonObject();
      all.add(treeId, tree);
      SkillTrees.set(trees, all);
      dirty = true;
   }

   private static List<String> requiresOf(JsonObject node) {
      List<String> out = new ArrayList<>();
      if (node.has("requires")) {
         JsonElement raw = node.get("requires");
         if (raw.isJsonArray()) {
            raw.getAsJsonArray().forEach(element -> out.add(element.getAsString()));
         } else {
            out.add(raw.getAsString());
         }
      }

      return out;
   }

   private static void setRequires(JsonObject node, List<String> parents) {
      if (parents.size() == 1) {
         node.addProperty("requires", parents.get(0));
         return;
      }

      JsonArray array = new JsonArray();
      parents.forEach(array::add);
      node.add("requires", array);
   }

   private static final Map<String, String> LABELS = Map.of(
      "fuerza", "Fuerza", "destreza", "Destreza", "resistencia", "Resistencia", "stamina", "Stamina",
      "vida", "Vida", "regeneracion", "Recuperación", "mana", "Maná", "carisma", "Carisma"
   );
   private static final Map<String, String> SCHOOLS = Map.of(
      "fire", "Fuego", "ice", "Hielo", "lightning", "Rayo", "holy", "Sagrada", "ender", "Ender",
      "blood", "Sangre", "evocation", "Evocación", "nature", "Naturaleza", "eldritch", "Arcana"
   );

   /** «+2 Fuerza», «+1 Poder de Fuego»: el nombre que llevan los puntos de estadística. */
   public static String statTitle(String stat, int amount) {
      String key = stat.toLowerCase(Locale.ROOT);
      if (key.startsWith("poder:")) {
         String school = key.substring("poder:".length());
         school = school.contains(":") ? school.substring(school.indexOf(':') + 1) : school;
         String schoolName = SCHOOLS.containsKey(school) ? com.warmod.i18n.Msg.raw("warmod.ui.school." + school) : school;
         return com.warmod.i18n.Msg.raw("warmod.ui.stat.power", amount, schoolName);
      }

      // Los nombres se traducen al usarlos: los mapas de arriba solo dicen qué claves existen.
      return "+" + amount + " " + (LABELS.containsKey(key) ? com.warmod.i18n.Msg.raw("warmod.ui.stat." + key) : key);
   }
}
