package com.warmod.skills;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Lo que lleva hecho un jugador en los árboles. Es lo que se guarda en {@code skills.json}.
 *
 * <p>Los puntos gastados no se guardan: se calculan sumando lo desbloqueado. Guardarlos aparte solo
 * serviría para que un día no cuadraran con lo que hay desbloqueado —por ejemplo, al cambiar el coste
 * de una habilidad en el JSON— y no hubiera forma de saber cuál de los dos manda.
 */
public final class SkillProgress {
   /** Habilidades desbloqueadas, por id de árbol. Las raíces no se apuntan: se tienen siempre. */
   private Map<String, LinkedHashSet<String>> unlocked = new HashMap<>();
   /**
    * Árboles de otras clases comprados con puntos. El de la propia clase no se apunta: se tiene siempre.
    */
   private LinkedHashSet<String> extraTrees = new LinkedHashSet<>();
   /** Puntos regalados con {@code /habilidades puntos}. Pueden ser negativos para quitar. */
   private int bonusPoints;
   /**
    * El nivel de experiencia más alto al que ha llegado nunca. Se guarda el máximo y no el actual
    * porque morir te deja a cero: si los puntos salieran del nivel actual, se perderían al morir.
    */
   private int highestLevel;

   public Set<String> unlocked(String treeId) {
      if (this.unlocked == null) {
         this.unlocked = new HashMap<>();
      }

      return this.unlocked.computeIfAbsent(treeId, id -> new LinkedHashSet<>());
   }

   public Set<String> extraTrees() {
      if (this.extraTrees == null) {
         this.extraTrees = new LinkedHashSet<>();
      }

      return this.extraTrees;
   }

   /** Olvida todo lo desbloqueado y los árboles comprados. Los puntos ganados se conservan. */
   public void clearAll() {
      if (this.unlocked != null) {
         this.unlocked.clear();
      }

      this.extraTrees().clear();
   }

   public int bonusPoints() {
      return this.bonusPoints;
   }

   public void addBonusPoints(int amount) {
      this.bonusPoints += amount;
   }

   public int highestLevel() {
      return this.highestLevel;
   }

   /** @return true si ha subido, que es cuando hay que avisar al cliente. */
   public boolean reachLevel(int level) {
      if (level <= this.highestLevel) {
         return false;
      }

      this.highestLevel = level;
      return true;
   }
}
