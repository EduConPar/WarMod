package com.warmod.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.warmod.domain.ChunkKey;
import com.warmod.domain.Company;
import com.warmod.domain.Zone;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NexusRulesTest {
   private static final String OVERWORLD = "minecraft:overworld";
   private static final long H = 60L * 60 * 1000;
   private static final long NOW = 10_000_000L;

   private final WarState state = new WarState();

   private Company company(String name) {
      return this.state.companies().create(name, UUID.randomUUID(), NOW).company();
   }

   private void placeAt(Company company, int chunkX, int chunkZ) {
      Company.Nexus nexus = new Company.Nexus(OVERWORLD, chunkX * 16 + 8, 64, chunkZ * 16 + 8, NOW);
      this.state.companies().place(company, nexus, NOW, 48 * H);
   }

   @Test
   void areaIsThreeByThreeAroundTheNexus() {
      Company.Nexus nexus = new Company.Nexus(OVERWORLD, 5 * 16 + 3, 70, -2 * 16 + 1, NOW);
      assertEquals(5, nexus.chunkX);
      assertEquals(-2, nexus.chunkZ);
      assertEquals(9, nexus.area().size());
      assertTrue(nexus.covers(OVERWORLD, 6, -1));
      assertFalse(nexus.covers(OVERWORLD, 7, -2));
      assertFalse(nexus.covers("minecraft:the_nether", 5, -2));
   }

   @Test
   void cannotOverlapANation() {
      Zone zone = this.state.createZone("Castilla", "world", UUID.randomUUID()).zone();
      this.state.claimChunks(zone, List.of(ChunkKey.pack(10, 10)), z -> true);
      Company company = this.company("Lobos");

      // El centro a dos chunks: su borde pisaría el chunk de la nación.
      assertEquals(CompanyBook.PlaceResult.OVERLAPS_NATION, this.state.companies().canPlace(company, OVERWORLD, 9, 11, z -> true));
      // Tocándose, pero sin pisarlo: vale.
      assertEquals(CompanyBook.PlaceResult.OK, this.state.companies().canPlace(company, OVERWORLD, 12, 10, z -> true));
   }

   @Test
   void cannotOverlapAnotherCamp() {
      Company first = this.company("Lobos");
      Company second = this.company("Cuervos");
      this.placeAt(first, 0, 0);
      assertEquals(CompanyBook.PlaceResult.OVERLAPS_CAMP, this.state.companies().canPlace(second, OVERWORLD, 2, 0, z -> true));
      assertEquals(CompanyBook.PlaceResult.OK, this.state.companies().canPlace(second, OVERWORLD, 3, 0, z -> true));
      assertEquals(CompanyBook.PlaceResult.ALREADY_PLACED, this.state.companies().canPlace(first, OVERWORLD, 50, 50, z -> true));
      assertEquals(first, this.state.companies().campAt(OVERWORLD, 1, -1).orElseThrow());
   }

   @Test
   void nexusAboardAShipHasNoCampOnLand() {
      Zone zone = this.state.createZone("Castilla", "world", UUID.randomUUID()).zone();
      this.state.claimChunks(zone, List.of(ChunkKey.pack(10, 10)), z -> true);
      Company ship = this.company("Lobos");
      Company land = this.company("Cuervos");

      // Sobre una nave se planta aunque navegue encima de una nación.
      assertEquals(CompanyBook.PlaceResult.OK, this.state.companies().canPlace(ship, OVERWORLD, 10, 10, true, z -> true));
      Company.Nexus nexus = new Company.Nexus(OVERWORLD, 10 * 16 + 8, 90, 10 * 16 + 8, NOW);
      nexus.ship = UUID.randomUUID().toString();
      this.state.companies().place(ship, nexus, NOW, 48 * H);

      // No tiene campamento en tierra: ni protege chunks ni estorba a otro campamento.
      assertTrue(this.state.companies().campAt(OVERWORLD, 10, 10).isEmpty());
      assertEquals(CompanyBook.PlaceResult.OK, this.state.companies().canPlace(land, OVERWORLD, 12, 12, z -> true));
      assertEquals(ship, this.state.companies().onShip(OVERWORLD, nexus.ship).orElseThrow());
      assertTrue(this.state.companies().onShip("minecraft:the_nether", nexus.ship).isEmpty());

      // Navegando, cambia de chunk; si la nave desaparece se queda de campamento fijo donde estaba.
      assertTrue(nexus.moveTo(40 * 16 + 1, 80, 40 * 16 + 1));
      assertFalse(nexus.moveTo(40 * 16 + 9, 80, 40 * 16 + 9));
      nexus.ship = null;
      assertEquals(ship, this.state.companies().campAt(OVERWORLD, 41, 39).orElseThrow());
   }

   @Test
   void moveCooldownAndRelocationWindow() {
      Company company = this.company("Lobos");
      this.placeAt(company, 0, 0);
      assertFalse(this.state.companies().canMove(company, NOW + 47 * H));
      assertTrue(this.state.companies().canMove(company, NOW + 48 * H));

      company.storage.add("{}");
      this.state.companies().pickUp(company, NOW + 50 * H, 48 * H);
      assertNull(company.nexus);
      assertEquals(1, company.storage.size(), "retirarlo conserva el almacén");
      assertTrue(this.state.companies().expiredRelocations(NOW + 97 * H).isEmpty());
      assertEquals(List.of(company), this.state.companies().expiredRelocations(NOW + 99 * H));

      // Volver a plantarlo a tiempo cancela el plazo.
      this.placeAt(company, 20, 20);
      assertTrue(this.state.companies().expiredRelocations(NOW + 999 * H).isEmpty());
   }

   @Test
   void destroyedNexusEmptiesStorageAndGivesLongerWindow() {
      Company company = this.company("Lobos");
      this.placeAt(company, 0, 0);
      company.storage.add("{}");
      this.state.companies().markDestroyed(company, NOW, 96 * H);
      assertTrue(company.nexusDestroyed);
      assertTrue(company.storage.isEmpty());
      assertTrue(this.state.companies().expiredRelocations(NOW + 95 * H).isEmpty());
      assertEquals(1, this.state.companies().expiredRelocations(NOW + 97 * H).size());
   }
}
