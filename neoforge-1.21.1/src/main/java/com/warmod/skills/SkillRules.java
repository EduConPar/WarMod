package com.warmod.skills;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Las reglas de los árboles: cuántos puntos hay, a qué árboles se tiene acceso y qué se puede desbloquear.
 *
 * <p>Sin Minecraft de por medio. El servidor lo usa para decidir y el cliente para pintar cada
 * habilidad como disponible o no, así que los dos lados no pueden llevarse la contraria.
 *
 * <p>Todos los árboles tiran de <b>la misma bolsa de puntos</b>: lo que se gasta en el árbol de otra clase
 * —incluido lo que cuesta abrirlo— deja de estar para el propio.
 */
public final class SkillRules {
   private SkillRules() {
   }

   /** Por qué no se puede desbloquear una habilidad, o {@link #OK}. */
   public enum Check {
      OK,
      UNKNOWN,
      ALREADY_UNLOCKED,
      MISSING_REQUIREMENT,
      EXCLUSIVE_TAKEN,
      NOT_ENOUGH_POINTS
   }

   /** Por qué no se puede abrir el árbol de otra clase, o {@link #OK}. */
   public enum TreeCheck {
      OK,
      UNKNOWN,
      NO_CLASS,
      ALREADY_UNLOCKED,
      NOT_ENOUGH_POINTS
   }

   /**
    * El reparto de puntos. Viene de la config; aquí solo se hacen las cuentas.
    *
    * @param otherTreeCost lo que cuesta abrir el árbol de una clase que no es la tuya.
    */
   public record Points(int starting, int everyLevels, int otherTreeCost) {
      /** Ganados en total: los de salida, los de nivel y los regalados. */
      public int earned(SkillProgress progress) {
         int fromLevels = this.everyLevels > 0 ? progress.highestLevel() / this.everyLevels : 0;
         return this.starting + fromLevels + progress.bonusPoints();
      }
   }

   public static boolean isUnlocked(SkillNode node, Set<String> unlocked) {
      return node.root() || unlocked.contains(node.id());
   }

   /** ¿Puede usar ese árbol? El de su clase siempre; los demás, si los ha comprado. */
   public static boolean hasAccess(SkillTree tree, String classId, SkillProgress progress) {
      return tree.classId().equals(classId) || progress.extraTrees().contains(tree.id());
   }

   /** Lo que cuesta todo lo desbloqueado en un árbol. Lo que ya no existe en el árbol no cuenta. */
   public static int spent(SkillTree tree, Set<String> unlocked) {
      int spent = 0;
      for (String nodeId : unlocked) {
         SkillNode node = tree.nodes().get(nodeId);
         if (node != null && !node.root()) {
            spent += node.cost();
         }
      }

      return spent;
   }

   /** Lo gastado en todos los árboles, más lo que costó abrir los de otras clases. */
   public static int spentAll(Collection<SkillTree> trees, SkillProgress progress, Points points) {
      int spent = points.otherTreeCost() * progress.extraTrees().size();
      for (SkillTree tree : trees) {
         spent += spent(tree, progress.unlocked(tree.id()));
      }

      return spent;
   }

   public static int available(Collection<SkillTree> trees, SkillProgress progress, Points points) {
      return Math.max(0, points.earned(progress) - spentAll(trees, progress, points));
   }

   public static Check check(SkillTree tree, Set<String> unlocked, String nodeId, int available) {
      SkillNode node = tree.nodes().get(nodeId);
      if (node == null) {
         return Check.UNKNOWN;
      }

      if (isUnlocked(node, unlocked)) {
         return Check.ALREADY_UNLOCKED;
      }

      if (exclusiveTaken(tree, unlocked, node)) {
         return Check.EXCLUSIVE_TAKEN;
      }

      boolean reachable = false;
      for (String required : node.requires()) {
         SkillNode parent = tree.nodes().get(required);
         if (parent != null && isUnlocked(parent, unlocked)) {
            reachable = true;
            break;
         }
      }

      if (!reachable) {
         return Check.MISSING_REQUIREMENT;
      }

      return available < node.cost() ? Check.NOT_ENOUGH_POINTS : Check.OK;
   }

   /** ¿Puede comprar ese árbol? Hace falta tener clase: sin ella no hay «otra» clase. */
   public static TreeCheck checkTree(SkillTree tree, String classId, SkillProgress progress, int available, Points points) {
      if (tree == null) {
         return TreeCheck.UNKNOWN;
      }

      if (classId == null) {
         return TreeCheck.NO_CLASS;
      }

      if (hasAccess(tree, classId, progress)) {
         return TreeCheck.ALREADY_UNLOCKED;
      }

      return available < points.otherTreeCost() ? TreeCheck.NOT_ENOUGH_POINTS : TreeCheck.OK;
   }

   /** ¿Ya eligió otra habilidad del mismo grupo? */
   public static boolean exclusiveTaken(SkillTree tree, Set<String> unlocked, SkillNode node) {
      if (node.exclusive() == null) {
         return false;
      }

      for (String otherId : unlocked) {
         SkillNode other = tree.nodes().get(otherId);
         if (other != null && other != node && node.exclusive().equals(other.exclusive())) {
            return true;
         }
      }

      return false;
   }

   /** La suma de las estadísticas de todo lo desbloqueado en un árbol, raíz incluida. */
   public static Map<String, Integer> totals(SkillTree tree, Set<String> unlocked) {
      Map<String, Integer> totals = new LinkedHashMap<>();
      addTotals(totals, tree, unlocked);
      return totals;
   }

   public static void addTotals(Map<String, Integer> totals, SkillTree tree, Set<String> unlocked) {
      for (SkillNode node : tree.nodes().values()) {
         if (isUnlocked(node, unlocked) && givesStats(node)) {
            node.stats().forEach((stat, amount) -> totals.merge(stat, amount, Integer::sum));
         }
      }
   }

   /**
    * Una casilla de habilidad da la habilidad y nada más: las estadísticas son cosa de los puntos.
    *
    * <p>Se mira aquí, y no al cargar el árbol, para que un datapack viejo que las traiga siga funcionando —se
    * le ignoran— en vez de caerse entero.
    */
   public static boolean givesStats(SkillNode node) {
      return node.epicFightSkill() == null;
   }
}
