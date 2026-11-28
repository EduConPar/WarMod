package com.warmod.skills;

import java.util.Locale;
import java.util.Optional;

/**
 * Las estadísticas que suben los árboles.
 *
 * <p>En el JSON son claves de texto. Todas son fijas salvo el poder mágico, que va por escuela
 * ({@code "poder:fire"}): el poder de fuego solo hace más fuertes los hechizos de fuego, y las escuelas
 * las pone Iron's Spellbooks —y sus addons—, no warMod, así que no pueden ser una lista cerrada.
 */
public enum SkillStat {
   /** Más daño con las armas de {@code warmod:armas_fuerza}. */
   STRENGTH("fuerza"),
   /** Más daño con las armas de {@code warmod:armas_destreza}. */
   DEXTERITY("destreza"),
   /** Menos daño recibido, venga de donde venga. */
   RESISTANCE("resistencia"),
   /** Stamina máxima de Epic Fight. */
   STAMINA("stamina"),
   /** Vida máxima, en medios corazones. */
   HEALTH("vida"),
   /** Lo deprisa que se recupera la stamina, sobre la regeneración que lleva warMod. */
   STAMINA_REGEN("regeneracion"),
   /** Maná máximo de Iron's Spellbooks. */
   MANA("mana"),
   /** Regeneración de maná. */
   CHARISMA("carisma"),
   /** Poder de los hechizos de una escuela. La clave lleva la escuela detrás: {@code poder:fire}. */
   SPELL_POWER("poder");

   public static final String SCHOOL_SEPARATOR = ":";
   private static final String DEFAULT_SCHOOL_NAMESPACE = "irons_spellbooks";

   public final String key;

   SkillStat(String key) {
      this.key = key;
   }

   /** La estadística de una clave del JSON, o vacío si no se reconoce. */
   public static Optional<SkillStat> of(String key) {
      if (key == null) {
         return Optional.empty();
      }

      String wanted = key.toLowerCase(Locale.ROOT);
      if (wanted.startsWith(SPELL_POWER.key + SCHOOL_SEPARATOR)) {
         return school(wanted).isEmpty() ? Optional.empty() : Optional.of(SPELL_POWER);
      }

      for (SkillStat stat : values()) {
         if (stat != SPELL_POWER && stat.key.equals(wanted)) {
            return Optional.of(stat);
         }
      }

      return Optional.empty();
   }

   /**
    * La escuela de una clave de poder, con namespace: {@code poder:fire} es
    * {@code irons_spellbooks:fire} y {@code poder:otro_mod:luz} se queda tal cual.
    */
   public static Optional<String> school(String key) {
      String prefix = SPELL_POWER.key + SCHOOL_SEPARATOR;
      if (key == null || !key.toLowerCase(Locale.ROOT).startsWith(prefix)) {
         return Optional.empty();
      }

      String school = key.substring(prefix.length()).toLowerCase(Locale.ROOT).trim();
      if (school.isEmpty() || school.endsWith(":") || school.startsWith(":")) {
         return Optional.empty();
      }

      return Optional.of(school.contains(":") ? school : DEFAULT_SCHOOL_NAMESPACE + ":" + school);
   }
}
