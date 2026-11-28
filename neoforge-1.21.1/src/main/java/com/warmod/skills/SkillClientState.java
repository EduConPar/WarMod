package com.warmod.skills;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.warmod.WarMod;
import com.warmod.classes.ClassClientState;
import com.warmod.classes.PlayerClass;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Los árboles y el progreso tal y como los conoce el cliente, para pintar la ventana.
 *
 * <p>Como {@code ClassClientState}, no lleva tipos de cliente: la tocan los manejadores de paquetes,
 * que existen en los dos lados. Y como allí, mentir aquí no sirve de nada: cada compra la vuelve a
 * comprobar el servidor.
 */
public final class SkillClientState {
   private static volatile String classId = "";
   private static volatile int points;
   private static volatile int treeCost;
   private static volatile Set<String> extraTrees = Set.of();
   private static volatile Map<String, Set<String>> unlocked = Map.of();
   private static volatile Map<String, Double> scaling = Map.of();
   /** Sube cada vez que llega algo, para que la ventana abierta sepa que tiene que repintarse. */
   private static volatile int version;

   private SkillClientState() {
   }

   public static void setTrees(String trees, String rawScaling) {
      SkillTrees.setFromJson(trees, (id, error) -> WarMod.LOGGER.error("El servidor mandó un árbol '{}' inválido: {}", id, error));
      Map<String, Double> parsed = new HashMap<>();
      try {
         JsonObject json = JsonParser.parseString(rawScaling).getAsJsonObject();
         json.entrySet().forEach(entry -> parsed.put(entry.getKey(), entry.getValue().getAsDouble()));
      } catch (RuntimeException e) {
         WarMod.LOGGER.warn("Valores de estadísticas ilegibles del servidor: {}", e.getMessage());
      }

      scaling = Map.copyOf(parsed);
      version++;
   }

   public static void setState(String playerClass, int availablePoints, int otherTreeCost, List<String> boughtTrees, List<String> unlockedNodes) {
      Map<String, Set<String>> byTree = new HashMap<>();
      for (String qualified : unlockedNodes) {
         int split = qualified.indexOf(SkillStatePayload.SEPARATOR);
         if (split > 0) {
            byTree.computeIfAbsent(qualified.substring(0, split), id -> new LinkedHashSet<>()).add(qualified.substring(split + 1));
         }
      }

      classId = playerClass;
      points = availablePoints;
      treeCost = otherTreeCost;
      extraTrees = Set.copyOf(boughtTrees);
      unlocked = byTree;
      version++;
   }

   /** Al salir del servidor, para no llevarse el árbol a otra partida. */
   public static void clear() {
      classId = "";
      points = 0;
      treeCost = 0;
      extraTrees = Set.of();
      unlocked = Map.of();
      scaling = Map.of();
      version++;
   }

   /** El árbol de la propia clase, si lo tiene. */
   public static Optional<SkillTree> ownTree() {
      return classId.isEmpty() ? Optional.empty() : SkillTrees.forClass(classId);
   }

   public static String classId() {
      return classId.isEmpty() ? null : classId;
   }

   public static boolean hasAccess(SkillTree tree) {
      return tree.classId().equals(classId) || extraTrees.contains(tree.id());
   }

   /** ¿Tiene lo que da la raíz del árbol de esa clase? Igual que {@code SkillManager.hasAccess}. */
   public static boolean hasAccess(PlayerClass playerClass) {
      if (ClassClientState.is(playerClass)) {
         return true;
      }

      for (String treeId : extraTrees) {
         SkillTree tree = SkillTrees.all().get(treeId);
         if (tree != null && tree.classId().equals(playerClass.id)) {
            return true;
         }
      }

      return false;
   }

   public static int points() {
      return points;
   }

   public static int treeCost() {
      return treeCost;
   }

   public static Set<String> unlocked(String treeId) {
      return unlocked.getOrDefault(treeId, Set.of());
   }

   /** Lo que vale un punto de esa estadística en este servidor. */
   public static double perPoint(SkillStat stat) {
      return scaling.getOrDefault(stat.key, 0.0);
   }

   public static int version() {
      return version;
   }
}
