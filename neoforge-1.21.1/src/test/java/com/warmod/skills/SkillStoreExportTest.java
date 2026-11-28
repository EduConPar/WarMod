package com.warmod.skills;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * El viaje de ida y vuelta del árbol de un personaje.
 *
 * <p>Es lo que hace el mod de personajes cada vez que se cambia de slot: sacar el progreso a JSON,
 * guardarlo en su fichero y devolvérselo al jugador más tarde. Si esto se pierde por el camino, un
 * jugador pierde todo lo que llevaba comprado, así que conviene tenerlo atado.
 */
class SkillStoreExportTest {
   @Test
   void loCompradoVuelveTalCualDespuesDeCambiarDePersonaje() {
      UUID player = UUID.randomUUID();
      SkillProgress progress = SkillStore.get(player);
      progress.unlocked("guerrero").add("golpe_pesado");
      progress.unlocked("guerrero").add("grito");
      progress.unlocked("mago").add("chispa");
      progress.extraTrees().add("mago");
      progress.addBonusPoints(3);
      progress.reachLevel(42);

      String saved = SkillStore.exportJson(player);

      // Se va a otro personaje: el progreso vivo pasa a ser otro.
      SkillStore.importJson(player, "");
      assertTrue(SkillStore.get(player).unlocked("guerrero").isEmpty());

      // Y vuelve al primero.
      SkillStore.importJson(player, saved);
      SkillProgress back = SkillStore.get(player);

      assertEquals(java.util.Set.of("golpe_pesado", "grito"), back.unlocked("guerrero"));
      assertEquals(java.util.Set.of("chispa"), back.unlocked("mago"));
      assertTrue(back.extraTrees().contains("mago"));
      assertEquals(3, back.bonusPoints());
      assertEquals(42, back.highestLevel());
   }
}
