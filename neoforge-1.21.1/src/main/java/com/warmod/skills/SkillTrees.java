package com.warmod.skills;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Los árboles cargados ahora mismo.
 *
 * <p>En el servidor los rellena el datapack; en el cliente, el paquete que manda el servidor con el
 * mismo JSON. Por eso se guarda también el JSON en crudo: al cliente se le reenvía tal cual y lo
 * interpreta con el mismo {@link SkillTree#parse}, sin un segundo formato que mantener.
 *
 * <p>En una partida de un jugador los dos lados comparten esta clase. No pasa nada: los dos cargan
 * exactamente lo mismo.
 */
public final class SkillTrees {
   private static volatile Map<String, SkillTree> trees = Map.of();
   private static volatile String json = "{}";
   private static volatile Set<String> grantedEpicFightSkills = Set.of();

   private SkillTrees() {
   }

   /**
    * Interpreta un conjunto de árboles. Un árbol roto se salta y se avisa por {@code onError}; los
    * demás se cargan igual.
    *
    * @return el JSON que se debe mandar a los clientes: solo los árboles válidos.
    */
   public static Map<String, SkillTree> parseAll(Map<String, JsonElement> raw, BiConsumer<String, String> onError, JsonObject accepted) {
      Map<String, SkillTree> parsed = new LinkedHashMap<>();
      raw.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
         try {
            if (!entry.getValue().isJsonObject()) {
               throw new IllegalArgumentException("el fichero no es un objeto JSON");
            }

            SkillTree tree = SkillTree.parse(entry.getKey(), entry.getValue().getAsJsonObject());
            parsed.put(tree.id(), tree);
            accepted.add(entry.getKey(), entry.getValue());
         } catch (RuntimeException e) {
            onError.accept(entry.getKey(), e.getMessage());
         }
      });
      return parsed;
   }

   /** Lo usa el servidor tras recargar datapacks. */
   public static void set(Map<String, SkillTree> loaded, JsonObject accepted) {
      trees = Collections.unmodifiableMap(new LinkedHashMap<>(loaded));
      json = accepted.toString();
      Set<String> granted = new HashSet<>();
      for (SkillTree tree : loaded.values()) {
         for (SkillNode node : tree.nodes().values()) {
            if (node.epicFightSkill() != null) {
               granted.add(node.epicFightSkill());
            }
         }
      }

      grantedEpicFightSkills = Set.copyOf(granted);
   }

   /** Lo usa el cliente con el JSON que le llega. */
   public static void setFromJson(String raw, BiConsumer<String, String> onError) {
      JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
      Map<String, JsonElement> entries = new LinkedHashMap<>();
      root.entrySet().forEach(entry -> entries.put(entry.getKey(), entry.getValue()));
      JsonObject accepted = new JsonObject();
      set(parseAll(entries, onError, accepted), accepted);
   }

   public static void clear() {
      set(Map.of(), new JsonObject());
   }

   public static String json() {
      return json;
   }

   public static Map<String, SkillTree> all() {
      return trees;
   }

   /** El árbol de una clase. Si hubiera dos para la misma, gana el primero por nombre de fichero. */
   public static Optional<SkillTree> forClass(String classId) {
      if (classId == null) {
         return Optional.empty();
      }

      for (SkillTree tree : trees.values()) {
         if (tree.classId().equals(classId)) {
            return Optional.of(tree);
         }
      }

      return Optional.empty();
   }

   /**
    * ¿Esa habilidad de Epic Fight se consigue en un árbol? Entonces no se puede aprender de un libro:
    * si no, elegir entre rodar y paso no significaría nada.
    */
   public static boolean grantsEpicFightSkill(String skillId) {
      return grantedEpicFightSkills.contains(skillId);
   }
}
