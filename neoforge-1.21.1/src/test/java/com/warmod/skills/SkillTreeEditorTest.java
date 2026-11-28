package com.warmod.skills;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * El editor visual manda estas mismas operaciones, así que lo que se comprueba aquí es lo que se ve en la
 * pantalla: cambiarle el tipo a un punto lo cambia de verdad, y no le deja el nombre de lo que ya no da.
 */
class SkillTreeEditorTest {
   private static void loadWarriorTree() throws IOException {
      try (InputStream stream = SkillTreeEditorTest.class.getResourceAsStream(
         "/data/warmod/warmod_skill_trees/guerrero.json"
      )) {
         JsonObject tree = JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
         JsonObject all = new JsonObject();
         all.add("guerrero", tree);
         SkillTrees.setFromJson(all.toString(), (id, error) -> {
            throw new IllegalStateException(id + ": " + error);
         });
      }
   }

   private static SkillNode node(String id) {
      return SkillTrees.all().get("guerrero").nodes().get(id);
   }

   @Test
   void changingTheTypeOfAStatReplacesItAndRenamesTheDot() throws IOException {
      loadWarriorTree();
      assertEquals(2, node("res_2").stats().get("stamina"));

      SkillTreeEditor.setStat("guerrero", "res_2", "resistencia", 2, true);

      // Ya no da la de antes: quedarse con las dos era lo que hacía que pareciese que no cambiaba nada.
      assertFalse(node("res_2").stats().containsKey("stamina"));
      assertEquals(2, node("res_2").stats().get("resistencia"));
      assertEquals(1, node("res_2").stats().size());
      // Y el nombre automático sigue a lo que da.
      assertEquals("+2 Resistencia", node("res_2").title());

      // Un nombre puesto a mano no se pisa al tocar la cantidad.
      SkillTreeEditor.setString("guerrero", "res_2", "title", "Piel de piedra");
      SkillTreeEditor.setStat("guerrero", "res_2", "resistencia", 3, true);
      assertEquals("Piel de piedra", node("res_2").title());
      assertEquals(3, node("res_2").stats().get("resistencia"));
   }

   @Test
   void aSkillNodeRefusesStatsAndLosesThemWhenItBecomesOne() throws IOException {
      loadWarriorTree();
      assertThrows(SkillTreeEditor.EditException.class,
         () -> SkillTreeEditor.setStat("guerrero", "endurance", "fuerza", 2, false));

      // Y un punto que se convierte en habilidad suelta las que llevaba, que ya no contarían.
      SkillTreeEditor.setString("guerrero", "res_4", "epicfight_skill", "epicfight:berserker");
      assertTrue(node("res_4").stats().isEmpty());
      assertEquals("epicfight:berserker", node("res_4").epicFightSkill());
   }
}
