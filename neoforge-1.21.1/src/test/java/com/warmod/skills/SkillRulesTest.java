package com.warmod.skills;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SkillRulesTest {
   private static final SkillRules.Points ONE_START = new SkillRules.Points(1, 5, 3);

   private static SkillTree load(String id) throws IOException {
      try (InputStream in = SkillRulesTest.class.getResourceAsStream("/data/warmod/warmod_skill_trees/" + id + ".json")) {
         JsonObject json = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
         return SkillTree.parse(id, json);
      }
   }

   @Test
   void warriorStartsWithOnePointForTheDodgeChoice() throws IOException {
      SkillTree tree = load("guerrero");
      SkillProgress progress = new SkillProgress();
      Set<String> unlocked = progress.unlocked(tree.id());

      assertEquals(1, SkillRules.available(List.of(tree), progress, ONE_START));
      // La raíz ya viene con la clase; lo que sigue a la esquiva no está a tiro sin elegirla.
      assertEquals(SkillRules.Check.ALREADY_UNLOCKED, SkillRules.check(tree, unlocked, "maestria_armas", 1));
      assertEquals(SkillRules.Check.MISSING_REQUIREMENT, SkillRules.check(tree, unlocked, "tronco_vida", 1));
      assertEquals(SkillRules.Check.OK, SkillRules.check(tree, unlocked, "rodar", 1));
      assertEquals(SkillRules.Check.OK, SkillRules.check(tree, unlocked, "paso", 1));
   }

   @Test
   void dodgeChoiceIsExclusiveAndBothLeadToTheSameTrunk() throws IOException {
      SkillTree tree = load("guerrero");
      for (String dodge : new String[] {"rodar", "paso"}) {
         SkillProgress progress = new SkillProgress();
         progress.addBonusPoints(5);
         Set<String> unlocked = progress.unlocked(tree.id());
         unlocked.add(dodge);
         int available = SkillRules.available(List.of(tree), progress, ONE_START);

         String other = dodge.equals("rodar") ? "paso" : "rodar";
         assertEquals(SkillRules.Check.EXCLUSIVE_TAKEN, SkillRules.check(tree, unlocked, other, available));
         assertEquals(SkillRules.Check.OK, SkillRules.check(tree, unlocked, "tronco_vida", available), dodge);
      }
   }

   @Test
   void theGuardYouDidNotChooseIsSkippedAndTheBranchGoesOn() throws IOException {
      SkillTree tree = load("guerrero");
      SkillProgress progress = new SkillProgress();
      progress.addBonusPoints(20);
      Set<String> unlocked = progress.unlocked(tree.id());
      unlocked.add("paso");
      unlocked.add("tronco_vida");
      unlocked.add("guard");
      unlocked.add("impact_guard");
      int available = SkillRules.available(List.of(tree), progress, ONE_START);

      // Con Impact Guard, Parrying queda descartada, pero su rama sigue abierta: la habilidad se salta.
      assertEquals(SkillRules.Check.EXCLUSIVE_TAKEN, SkillRules.check(tree, unlocked, "parrying", available));
      assertEquals(SkillRules.Check.OK, SkillRules.check(tree, unlocked, "res_1", available));
      assertEquals(SkillRules.Check.OK, SkillRules.check(tree, unlocked, "des_1", available));
   }

   @Test
   void pointsComeFromStartLevelsAndBonusMinusSpent() throws IOException {
      SkillTree tree = load("guerrero");
      SkillProgress progress = new SkillProgress();
      progress.reachLevel(12);
      progress.addBonusPoints(1);
      // 1 de salida + 2 por nivel 12 + 1 regalado.
      assertEquals(4, SkillRules.available(List.of(tree), progress, ONE_START));

      progress.unlocked(tree.id()).add("paso");
      progress.unlocked(tree.id()).add("tronco_vida");
      assertEquals(2, SkillRules.available(List.of(tree), progress, ONE_START));
      // Todo cuesta un punto: con uno entra y sin ninguno no.
      assertEquals(SkillRules.Check.OK, SkillRules.check(tree, progress.unlocked(tree.id()), "guard", 1));
      assertEquals(SkillRules.Check.NOT_ENOUGH_POINTS, SkillRules.check(tree, progress.unlocked(tree.id()), "guard", 0));

      // Morir no quita puntos: cuenta el nivel más alto alcanzado.
      assertFalse(progress.reachLevel(0));
      assertEquals(2, SkillRules.available(List.of(tree), progress, ONE_START));
   }

   @Test
   void otherClassTreeCostsThreePointsFromTheSharedPool() throws IOException {
      SkillTree warrior = load("guerrero");
      SkillTree mage = load("mago");
      List<SkillTree> trees = List.of(warrior, mage);
      SkillProgress progress = new SkillProgress();
      progress.addBonusPoints(2);

      // El propio árbol no se compra; el ajeno cuesta 3 y con 3 puntos justos se puede.
      assertEquals(SkillRules.TreeCheck.ALREADY_UNLOCKED, SkillRules.checkTree(warrior, "guerrero", progress, 3, ONE_START));
      assertTrue(SkillRules.hasAccess(warrior, "guerrero", progress));
      assertFalse(SkillRules.hasAccess(mage, "guerrero", progress));
      assertEquals(SkillRules.TreeCheck.NOT_ENOUGH_POINTS, SkillRules.checkTree(mage, "guerrero", progress, 2, ONE_START));
      assertEquals(SkillRules.TreeCheck.OK, SkillRules.checkTree(mage, "guerrero", progress, SkillRules.available(trees, progress, ONE_START), ONE_START));
      assertEquals(SkillRules.TreeCheck.NO_CLASS, SkillRules.checkTree(mage, null, progress, 3, ONE_START));

      progress.extraTrees().add(mage.id());
      assertTrue(SkillRules.hasAccess(mage, "guerrero", progress));
      assertEquals(0, SkillRules.available(trees, progress, ONE_START));
      // Viene con la raíz: la primera rama de escuela ya está a tiro en cuanto haya un punto.
      progress.addBonusPoints(1);
      assertEquals(SkillRules.Check.OK, SkillRules.check(mage, progress.unlocked(mage.id()), "fire_poder", SkillRules.available(trees, progress, ONE_START)));

      progress.clearAll();
      assertFalse(SkillRules.hasAccess(mage, "guerrero", progress));
   }

   @Test
   void totalsAddUpUnlockedStats() throws IOException {
      SkillTree tree = load("guerrero");
      Set<String> unlocked = Set.of("rodar", "tronco_vida", "res_1", "res_2", "res_3");
      Map<String, Integer> totals = SkillRules.totals(tree, unlocked);
      assertEquals(1, totals.get("resistencia"));
      assertEquals(2, totals.get("stamina"));
      // La vida sale del tronco (+2) y del nodo de la rama (+2).
      assertEquals(4, totals.get("vida"));
   }

   @Test
   void aSkillNodeGivesTheSkillAndNothingElse() throws IOException {
      SkillTree tree = load("guerrero");
      // Una casilla de habilidad con estadísticas escritas a mano: no deben contar.
      SkillNode guard = tree.nodes().get("guard");
      SkillNode armed = new SkillNode(
         guard.id(), guard.title(), guard.description(), guard.icon(), guard.texture(), guard.x(), guard.y(),
         guard.cost(), guard.requires(), guard.exclusive(), guard.frame(), guard.shape(),
         Map.of("fuerza", 5), guard.epicFightSkill(), guard.root()
      );

      assertFalse(SkillRules.givesStats(armed));
      Map<String, Integer> totals = new java.util.LinkedHashMap<>();
      SkillRules.addTotals(totals, tree, Set.of("maestria_armas", "rodar", "tronco_vida", "guard"));
      assertNull(totals.get("fuerza"));
      // Los puntos de estadística de al lado sí suman.
      assertEquals(2, totals.get("vida"));
   }

   @Test
   void theStrengthOrDexterityDotsAreAChoice() throws IOException {
      SkillTree tree = load("guerrero");
      SkillProgress progress = new SkillProgress();
      progress.addBonusPoints(30);
      Set<String> unlocked = progress.unlocked(tree.id());
      unlocked.addAll(Set.of("paso", "tronco_vida", "guard", "impact_guard", "res_1", "res_2", "endurance",
         "res_3", "res_4", "hypervitality", "res_5a"));
      int available = SkillRules.available(List.of(tree), progress, ONE_START);

      // Elegido el de destreza, el de fuerza se descarta, pero la rama sigue abierta.
      assertEquals(SkillRules.Check.EXCLUSIVE_TAKEN, SkillRules.check(tree, unlocked, "res_5b", available));
      assertEquals(SkillRules.Check.OK, SkillRules.check(tree, unlocked, "res_6", available));
   }

   @Test
   void everyEpicFightSkillOfTheWarriorTreeIsReachable() throws IOException {
      SkillTree tree = load("guerrero");
      long skills = tree.nodes().values().stream().filter(node -> node.epicFightSkill() != null).count();
      assertEquals(16, skills);
      // Cada una de las tres grandes cuelga solo de su rama; entre ellas no hay enlace.
      for (String id : new String[] {"death_harvest", "phantom_ascent", "demolition_leap"}) {
         assertEquals(1, tree.nodes().get(id).requires().size(), id);
      }

      // El par de +3 se reparte: cada habilidad grande abre el punto de su rama, y la del centro los dos.
      assertEquals(List.of("death_harvest", "demolition_leap"), tree.nodes().get("res_9a").requires());
      assertEquals(List.of("death_harvest", "phantom_ascent"), tree.nodes().get("res_9b").requires());
      assertEquals("+3 Fuerza", tree.nodes().get("res_9a").title());
      assertEquals("+3 Destreza", tree.nodes().get("res_9b").title());
   }

   @Test
   void mageHasOneBranchPerSchoolWithItsOwnPower() throws IOException {
      SkillTree tree = load("mago");
      assertEquals("mago", tree.classId());
      assertEquals(9, tree.children("mesas_arcanas").size());

      Map<String, Integer> totals = SkillRules.totals(tree, Set.of("fire_poder", "fire_mana", "fire_poder2"));
      assertEquals(2, totals.get("poder:fire"));
      assertEquals(1, totals.get("mana"));
      assertEquals(Optional.of("irons_spellbooks:fire"), SkillStat.school("poder:fire"));
   }

   @Test
   void brokenTreesAreRejected() {
      assertThrows(IllegalArgumentException.class, () -> SkillTree.parse("x", json("""
         {"class": "guerrero", "nodes": [{"id": "a", "root": true}, {"id": "b", "requires": "nope"}]}
         """)));
      assertThrows(IllegalArgumentException.class, () -> SkillTree.parse("x", json("""
         {"class": "guerrero", "nodes": [{"id": "a", "root": true}, {"id": "b", "requires": "c"}, {"id": "c", "requires": "b"}]}
         """)));
      assertThrows(IllegalArgumentException.class, () -> SkillTree.parse("x", json("""
         {"class": "guerrero", "nodes": [{"id": "a", "root": true, "stats": {"suerte": 1}}]}
         """)));
      assertTrue(SkillStat.of("poder:").isEmpty());
   }

   private static JsonObject json(String raw) {
      return JsonParser.parseString(raw).getAsJsonObject();
   }
}
