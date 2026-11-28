package com.warmod.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.warmod.domain.Company;
import com.warmod.domain.CompanyPermission;
import com.warmod.domain.NationPermission;
import com.warmod.domain.NationRole;
import com.warmod.domain.Zone;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CompanyBookTest {
   private static final long NOW = 1_000_000_000L;

   private final WarState state = new WarState();
   private final UUID alice = UUID.randomUUID();
   private final UUID bob = UUID.randomUUID();
   private final UUID carol = UUID.randomUUID();

   private Company found(String name, UUID leader) {
      CompanyBook.CreateResult result = this.state.companies().create(name, leader, NOW);
      assertEquals(CompanyBook.Result.OK, result.result());
      return result.company();
   }

   @Test
   void createsCompanyWithBaseRoles() {
      Company company = this.found("Lobos Grises", this.alice);
      assertEquals("lobos_grises", company.id);
      assertTrue(company.isInhabitant(this.alice));
      assertTrue(company.roleOf(this.alice).isLeader());
      assertNotNull(company.roles.get(NationRole.MEMBER_ID));
      assertEquals(Optional.of(company), this.state.companies().of(this.alice));
   }

   @Test
   void nameIsUniqueIgnoringCaseAndSpacing() {
      this.found("Lobos Grises", this.alice);
      assertEquals(CompanyBook.Result.NAME_TAKEN, this.state.companies().create("lobos   GRISES", this.bob, NOW).result());
   }

   @Test
   void cannotFoundTwoCompanies() {
      this.found("Uno", this.alice);
      assertEquals(CompanyBook.Result.IN_COMPANY, this.state.companies().create("Dos", this.alice, NOW).result());
   }

   @Test
   void nationMemberCannotFoundOrJoinCompany() {
      Zone zone = this.state.createZone("Castilla", "world", this.bob).zone();
      assertEquals(CompanyBook.Result.IN_NATION, this.state.companies().create("Mercenarios", this.bob, NOW).result());

      Company company = this.found("Mercenarios", this.alice);
      assertEquals(CompanyBook.Result.IN_NATION, this.state.companies().invite(company, this.bob, NOW));
      assertTrue(zone.isInhabitant(this.bob));
   }

   @Test
   void companyMemberCannotJoinNation() {
      Company company = this.found("Mercenarios", this.alice);
      Zone zone = this.state.createZone("Castilla", "world", this.bob).zone();
      assertEquals(WarState.InviteResult.IN_COMPANY, this.state.invitePlayer(zone, this.alice, NOW));
      assertTrue(company.isInhabitant(this.alice));
   }

   @Test
   void joiningCompanyAfterNationInviteKeepsExclusivity() {
      Zone zone = this.state.createZone("Castilla", "world", this.bob).zone();
      assertEquals(WarState.InviteResult.OK, this.state.invitePlayer(zone, this.carol, NOW));

      Company company = this.found("Mercenarios", this.alice);
      assertEquals(CompanyBook.Result.OK, this.state.companies().invite(company, this.carol, NOW));
      assertEquals(CompanyBook.Result.OK, this.state.companies().accept(this.carol, company, NOW));

      // La invitación de nación seguía abierta, pero ya no puede aceptarla.
      assertEquals(WarState.AcceptInviteResult.IN_COMPANY, this.state.acceptInvite(this.carol, zone));
      assertFalse(zone.isInhabitant(this.carol));
   }

   @Test
   void inviteAcceptKickAndLeave() {
      Company company = this.found("Mercenarios", this.alice);
      assertEquals(CompanyBook.Result.OK, this.state.companies().invite(company, this.bob, NOW));
      assertEquals(CompanyBook.Result.ALREADY_INVITED, this.state.companies().invite(company, this.bob, NOW));
      assertEquals(CompanyBook.Result.OK, this.state.companies().accept(this.bob, company, NOW));
      assertTrue(company.members.contains(this.bob));

      assertEquals(WarState.KickResult.IS_LEADER, this.state.kick(company, this.alice));
      assertEquals(WarState.LeaveResult.LAST_LEADER, this.state.leave(company, this.alice));
      assertEquals(WarState.KickResult.OK, this.state.kick(company, this.bob));
      assertFalse(company.isInhabitant(this.bob));
   }

   @Test
   void rolesUseTheCompanyCatalog() {
      Company company = this.found("Mercenarios", this.alice);
      this.state.companies().invite(company, this.bob, NOW);
      this.state.companies().accept(this.bob, company, NOW);

      // El miembro de base lleva los permisos de día a día de compañía, no los de nación.
      assertTrue(company.hasPermission(this.bob, CompanyPermission.STORAGE.id()));
      assertFalse(company.hasPermission(this.bob, CompanyPermission.NEXUS.id()));

      NationRole sergeant = this.state.createRole(company, "Sargento").orElseThrow();
      assertTrue(this.state.toggleRolePermission(company, sergeant.id, CompanyPermission.NEXUS));
      assertTrue(this.state.setMemberRole(company, this.bob, sergeant.id));
      assertTrue(company.hasPermission(this.bob, CompanyPermission.NEXUS.id()));

      // Quitarle el liderazgo al único líder dejaría la compañía sin mando.
      assertFalse(this.state.setMemberRole(company, this.alice, sergeant.id));
   }

   @Test
   void inactiveCompaniesAreDetected() {
      Company company = this.found("Mercenarios", this.alice);
      long twoWeeks = 14L * 24 * 60 * 60 * 1000;
      assertTrue(this.state.companies().inactive(NOW + twoWeeks - 1, twoWeeks).isEmpty());
      assertEquals(1, this.state.companies().inactive(NOW + twoWeeks + 1, twoWeeks).size());

      this.state.companies().touch(this.alice, NOW + twoWeeks);
      assertTrue(this.state.companies().inactive(NOW + twoWeeks + 1, twoWeeks).isEmpty());
      assertEquals(company, this.state.companies().of(this.alice).orElseThrow());
   }

   @Test
   void companiesSurviveSaveAndLoad() throws Exception {
      Company company = this.found("Lobos Grises", this.alice);
      this.state.companies().invite(company, this.bob, NOW);
      NationRole sergeant = this.state.createRole(company, "Sargento").orElseThrow();

      Path file = Files.createTempDirectory("warmod-test").resolve("state.json");
      new WarStateStorage(file).save(this.state);

      WarState loaded = new WarState();
      new WarStateStorage(file).load(loaded);
      Company back = loaded.companies().byId(company.id).orElseThrow();
      assertEquals("Lobos Grises", back.displayName);
      assertTrue(back.leaders.contains(this.alice));
      assertNotNull(back.roles.get(sergeant.id));
      assertEquals(1, loaded.companies().invitesFor(this.bob).size());
   }

   /** El refactor de roles no puede haber cambiado nada de las naciones. */
   @Test
   void nationRolesStillBehave() {
      Zone zone = this.state.createZone("Castilla", "world", this.alice).zone();
      zone.members.add(this.bob);
      assertTrue(zone.roleOf(this.alice).isLeader());
      assertTrue(zone.hasPermission(this.bob, NationPermission.BUILD.id()));
      assertFalse(zone.hasPermission(this.bob, NationPermission.WARS.id()));
      assertEquals(NationPermission.values().length, zone.roleOf(this.alice).permissions.size());
      assertEquals(WarState.LeaveResult.LAST_LEADER, this.state.leave(zone, this.alice));
   }
}
