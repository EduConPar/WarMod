package com.warmod.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.warmod.domain.ChunkKey;
import com.warmod.domain.Zone;
import com.warmod.protection.NationGrace;
import com.warmod.protection.Protection;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * La semana de gracia y la protección gratis de las naciones nuevas. La protección pagada no se toca
 * aquí: su tabla de materiales carga clases de Minecraft que en los tests no están.
 */
class NationGraceTest {
   private static final long DAY = 24L * 60L * 60L * 1000L;

   private final WarState state = new WarState();

   private Zone found(String name) {
      return this.state.createZone(name, "world", UUID.randomUUID()).zone();
   }

   private static void claim(Zone zone, int chunks) {
      for (int i = 0; i < chunks; i++) {
         zone.chunks.add(ChunkKey.pack(i, 0));
      }
   }

   /** Mueve la fundación y el último descuento hacia atrás, como si hubieran pasado esos días. */
   private static void age(Zone zone, double days) {
      long shift = (long)(days * DAY);
      zone.foundedAt -= shift;
      zone.protectionUpdatedAt -= shift;
   }

   @Test
   void unaNacionRecienFundadaEstaEnGracia() {
      Zone zone = found("Castilla");
      assertTrue(NationGrace.inGrace(zone));
      assertEquals(7.0, NationGrace.graceDaysLeft(zone), 0.01);
   }

   @Test
   void lasNacionesDeAntesNoTienenGracia() {
      Zone zone = found("Castilla");
      zone.foundedAt = 0L;
      assertFalse(NationGrace.inGrace(zone));
   }

   @Test
   void laGraciaCuentaTiempoDeRelojYSeAcaba() {
      Zone zone = found("Castilla");
      age(zone, 6.5);
      assertTrue(NationGrace.inGrace(zone));
      age(zone, 1.0);
      assertFalse(NationGrace.inGrace(zone));
   }

   @Test
   void niSeLeDeclaraLaGuerraNiLaDeclara() {
      Zone young = found("Castilla");
      Zone old = found("Aragon");
      old.foundedAt = 0L;

      assertEquals(WarState.WarDeclareResult.IN_GRACE, this.state.declareWar(old, null, young, null));
      assertEquals("castilla", this.state.lastGraceBlocker().orElseThrow().id);
      assertEquals(WarState.WarDeclareResult.IN_GRACE, this.state.declareWar(young, null, old, null));

      // Pasada la semana ya no es la gracia lo que para la guerra (aquí la para no tener capital).
      age(young, 8.0);
      assertNotEquals(WarState.WarDeclareResult.IN_GRACE, this.state.declareWar(old, null, young, null));
   }

   @Test
   void conUnChunkLaProteccionGratisDuraUnaSemana() {
      Zone zone = found("Castilla");
      claim(zone, 1);
      assertTrue(Protection.isProtected(zone));
      assertEquals(7.0, Protection.starterDaysLeft(zone), 0.01);

      age(zone, 2.0);
      assertEquals(5.0, Protection.starterDaysLeft(zone), 0.01);
   }

   @Test
   void desdeUnaCompaniaDeNueveChunksDuraUnaNovena() {
      Zone zone = found("Castilla");
      claim(zone, 9);
      assertEquals(7.0 / 9.0, Protection.starterDaysLeft(zone), 0.01);

      age(zone, 1.0);
      assertEquals(0.0, Protection.starterDaysLeft(zone), 0.0);
      assertFalse(Protection.isProtected(zone));
   }

   @Test
   void ampliarAcortaLoQueQueda() {
      Zone zone = found("Castilla");
      claim(zone, 1);
      age(zone, 1.0);
      assertEquals(6.0, Protection.starterDaysLeft(zone), 0.01);

      claim(zone, 3);
      assertEquals(2.0, Protection.starterDaysLeft(zone), 0.01);
   }

   @Test
   void renunciarLaQuitaParaSiempre() {
      Zone zone = found("Castilla");
      claim(zone, 1);
      assertTrue(Protection.dropStarter(this.state, zone));
      assertFalse(Protection.isProtected(zone));
      assertFalse(Protection.dropStarter(this.state, zone));
   }
}
