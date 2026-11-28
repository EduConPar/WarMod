package com.warmod.skills;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Un árbol de habilidades entero: el de una clase.
 *
 * <p>Viene de {@code data/<mod>/warmod_skill_trees/<id>.json}, así que se puede cambiar desde un
 * datapack del servidor sin recompilar —lo mismo que las etiquetas de clase—. Todo lo que puede estar
 * mal en el fichero se comprueba aquí al cargar y se rechaza el árbol entero con un mensaje claro:
 * un árbol a medias, con una rama que apunta a una habilidad que no existe, dejaría a los jugadores
 * gastando puntos en algo que luego no se puede continuar.
 *
 * @param id         nombre del fichero ({@code guerrero}).
 * @param classId    clase a la que pertenece, con el id de {@code PlayerClass} ({@code guerrero}).
 * @param background imagen de fondo a pantalla completa, o null para el cielo nocturno que pinta la
 *                   ventana. Sirve para poner un fondo propio desde un paquete de recursos.
 */
public record SkillTree(String id, String classId, String title, String icon, String background, Map<String, SkillNode> nodes) {
   private static final String DEFAULT_ICON = "minecraft:book";

   public Optional<SkillNode> node(String nodeId) {
      return Optional.ofNullable(this.nodes.get(nodeId));
   }

   /** Las habilidades que salen de esta, en el orden del fichero. Sirve para pintar las líneas. */
   public List<SkillNode> children(String nodeId) {
      List<SkillNode> children = new ArrayList<>();
      for (SkillNode node : this.nodes.values()) {
         if (node.requires().contains(nodeId)) {
            children.add(node);
         }
      }

      return children;
   }

   public static SkillTree parse(String id, JsonObject json) {
      String classId = string(json, "class", null);
      if (classId == null || classId.isBlank()) {
         throw new IllegalArgumentException("falta \"class\" (guerrero, mago o ingeniero)");
      }

      JsonArray rawNodes = json.has("nodes") && json.get("nodes").isJsonArray() ? json.getAsJsonArray("nodes") : null;
      if (rawNodes == null || rawNodes.isEmpty()) {
         throw new IllegalArgumentException("falta \"nodes\" o está vacío");
      }

      Map<String, SkillNode> nodes = new LinkedHashMap<>();
      for (JsonElement element : rawNodes) {
         if (!element.isJsonObject()) {
            throw new IllegalArgumentException("cada habilidad tiene que ser un objeto");
         }

         SkillNode node = parseNode(element.getAsJsonObject());
         if (nodes.put(node.id(), node) != null) {
            throw new IllegalArgumentException("la habilidad '" + node.id() + "' está repetida");
         }
      }

      validate(nodes);
      return new SkillTree(
         id,
         classId.trim(),
         string(json, "title", id),
         string(json, "icon", DEFAULT_ICON),
         string(json, "background", null),
         Collections.unmodifiableMap(nodes)
      );
   }

   private static SkillNode parseNode(JsonObject json) {
      String id = string(json, "id", null);
      if (id == null || id.isBlank()) {
         throw new IllegalArgumentException("hay una habilidad sin \"id\"");
      }

      boolean root = json.has("root") && json.get("root").getAsBoolean();
      List<String> requires = new ArrayList<>();
      if (json.has("requires")) {
         JsonElement raw = json.get("requires");
         if (raw.isJsonArray()) {
            raw.getAsJsonArray().forEach(element -> requires.add(element.getAsString()));
         } else {
            requires.add(raw.getAsString());
         }
      }

      Map<String, Integer> stats = new LinkedHashMap<>();
      if (json.has("stats") && json.get("stats").isJsonObject()) {
         for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("stats").entrySet()) {
            if (SkillStat.of(entry.getKey()).isEmpty()) {
               throw new IllegalArgumentException("'" + id + "': estadística desconocida '" + entry.getKey() + "'");
            }

            stats.put(entry.getKey().toLowerCase(java.util.Locale.ROOT), entry.getValue().getAsInt());
         }
      }

      int cost = json.has("cost") ? json.get("cost").getAsInt() : (root ? 0 : 1);
      if (cost < 0) {
         throw new IllegalArgumentException("'" + id + "': el coste no puede ser negativo");
      }

      SkillNode.Frame frame;
      SkillNode.Shape shape;
      try {
         frame = SkillNode.Frame.parse(string(json, "frame", null));
         shape = SkillNode.Shape.parse(string(json, "shape", null));
      } catch (IllegalArgumentException e) {
         throw new IllegalArgumentException("'" + id + "': " + e.getMessage());
      }

      return new SkillNode(
         id,
         string(json, "title", id),
         string(json, "description", ""),
         string(json, "icon", DEFAULT_ICON),
         string(json, "texture", null),
         json.has("x") ? json.get("x").getAsFloat() : 0.0F,
         json.has("y") ? json.get("y").getAsFloat() : 0.0F,
         root ? 0 : cost,
         List.copyOf(requires),
         string(json, "exclusive", null),
         frame,
         shape,
         Collections.unmodifiableMap(stats),
         string(json, "epicfight_skill", null),
         root
      );
   }

   /**
    * Lo que no se ve mirando una habilidad suelta: que haya raíz, que las dependencias existan y que
    * todo cuelgue de la raíz. Una habilidad a la que no se llega desde la raíz no se podría comprar
    * nunca, y un ciclo haría lo mismo con todas las del ciclo.
    */
   private static void validate(Map<String, SkillNode> nodes) {
      List<String> roots = new ArrayList<>();
      for (SkillNode node : nodes.values()) {
         if (node.root()) {
            if (!node.requires().isEmpty()) {
               throw new IllegalArgumentException("la raíz '" + node.id() + "' no puede tener \"requires\"");
            }

            roots.add(node.id());
            continue;
         }

         if (node.requires().isEmpty()) {
            throw new IllegalArgumentException("'" + node.id() + "' no es raíz y no tiene \"requires\"");
         }

         for (String required : node.requires()) {
            if (!nodes.containsKey(required)) {
               throw new IllegalArgumentException("'" + node.id() + "' requiere '" + required + "', que no existe");
            }
         }
      }

      if (roots.isEmpty()) {
         throw new IllegalArgumentException("no hay ninguna habilidad con \"root\": true");
      }

      Set<String> reached = new HashSet<>(roots);
      Deque<String> pending = new ArrayDeque<>(roots);
      while (!pending.isEmpty()) {
         String current = pending.poll();
         for (SkillNode node : nodes.values()) {
            if (!reached.contains(node.id()) && node.requires().contains(current)) {
               reached.add(node.id());
               pending.add(node.id());
            }
         }
      }

      for (String nodeId : nodes.keySet()) {
         if (!reached.contains(nodeId)) {
            throw new IllegalArgumentException("a '" + nodeId + "' no se llega desde la raíz");
         }
      }
   }

   private static String string(JsonObject json, String key, String fallback) {
      return json.has(key) && !json.get(key).isJsonNull() ? json.get(key).getAsString() : fallback;
   }
}
