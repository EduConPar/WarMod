package com.warmod.party;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PartyBookTest {
   private static final long NOW = 1_000_000_000L;

   private final PartyBook book = new PartyBook();
   private final UUID leader = UUID.randomUUID();
   private final UUID ana = UUID.randomUUID();
   private final UUID bea = UUID.randomUUID();

   private UUID partyId() {
      return this.book.partyOf(this.leader).orElseThrow().id;
   }

   @Test
   void inviteAcceptAndSameParty() {
      assertEquals(PartyBook.Outcome.OK, this.book.create(this.leader, NOW));
      assertEquals(PartyBook.Outcome.OK, this.book.invite(this.leader, this.ana, NOW));
      assertEquals(PartyBook.Outcome.ALREADY_INVITED, this.book.invite(this.leader, this.ana, NOW + 1));
      assertEquals(PartyBook.Outcome.OK, this.book.accept(this.ana, this.partyId(), NOW + 2));
      assertTrue(this.book.sameParty(this.leader, this.ana));
      assertFalse(this.book.sameParty(this.leader, this.bea));
      assertEquals(List.of(this.leader, this.ana), this.book.partyOf(this.ana).orElseThrow().members, "el líder primero");
   }

   @Test
   void onlyTheLeaderManages() {
      this.book.create(this.leader, NOW);
      this.book.invite(this.leader, this.ana, NOW);
      this.book.accept(this.ana, this.partyId(), NOW);
      assertEquals(PartyBook.Outcome.NOT_LEADER, this.book.invite(this.ana, this.bea, NOW));
      assertEquals(PartyBook.Outcome.NOT_LEADER, this.book.kick(this.ana, this.leader));
      assertTrue(this.book.disband(this.ana).isEmpty());
      assertEquals(PartyBook.Outcome.LEADER_CANNOT_LEAVE, this.book.leave(this.leader));
      assertEquals(PartyBook.Outcome.OK, this.book.leave(this.ana));
      assertTrue(this.book.partyOf(this.ana).isEmpty());
   }

   @Test
   void invitesExpireAndCanBeDeclined() {
      this.book.create(this.leader, NOW);
      this.book.invite(this.leader, this.ana, NOW);
      assertEquals(PartyBook.Outcome.NO_INVITE, this.book.accept(this.ana, this.partyId(), NOW + PartyBook.INVITE_MILLIS));
      this.book.invite(this.leader, this.bea, NOW);
      assertEquals(PartyBook.Outcome.OK, this.book.decline(this.bea, this.partyId()));
      assertEquals(PartyBook.Outcome.NO_INVITE, this.book.accept(this.bea, this.partyId(), NOW));
   }

   @Test
   void sixAtMost() {
      this.book.create(this.leader, NOW);
      List<UUID> others = new ArrayList<>();
      for (int i = 0; i < PartyBook.MAX_MEMBERS; i++) {
         UUID player = UUID.randomUUID();
         others.add(player);
         this.book.invite(this.leader, player, NOW);
      }

      for (int i = 0; i < PartyBook.MAX_MEMBERS - 1; i++) {
         assertEquals(PartyBook.Outcome.OK, this.book.accept(others.get(i), this.partyId(), NOW));
      }

      assertEquals(PartyBook.Outcome.FULL, this.book.accept(others.get(PartyBook.MAX_MEMBERS - 1), this.partyId(), NOW));
      assertEquals(PartyBook.Outcome.FULL, this.book.invite(this.leader, UUID.randomUUID(), NOW));
   }

   @Test
   void disbandFreesEveryoneAndDropsInvites() {
      this.book.create(this.leader, NOW);
      this.book.invite(this.leader, this.ana, NOW);
      this.book.accept(this.ana, this.partyId(), NOW);
      this.book.invite(this.leader, this.bea, NOW);
      UUID id = this.partyId();
      assertEquals(2, this.book.disband(this.leader).orElseThrow().members.size());
      assertTrue(this.book.partyOf(this.ana).isEmpty());
      assertTrue(this.book.partyOf(this.leader).isEmpty());
      assertTrue(this.book.invitesFor(this.bea, NOW).isEmpty());
      assertEquals(PartyBook.Outcome.NO_INVITE, this.book.accept(this.bea, id, NOW));
   }

   @Test
   void kickAndNoDoubleMembership() {
      this.book.create(this.leader, NOW);
      this.book.invite(this.leader, this.ana, NOW);
      this.book.accept(this.ana, this.partyId(), NOW);
      assertEquals(PartyBook.Outcome.ALREADY_IN_PARTY, this.book.create(this.ana, NOW));
      UUID other = UUID.randomUUID();
      this.book.create(other, NOW);
      assertEquals(PartyBook.Outcome.TARGET_IN_PARTY, this.book.invite(other, this.ana, NOW));
      assertEquals(PartyBook.Outcome.NOT_MEMBER, this.book.kick(this.leader, other));
      assertEquals(PartyBook.Outcome.OK, this.book.kick(this.leader, this.ana));
      assertFalse(this.book.sameParty(this.leader, this.ana));
   }

   @Test
   void loadingKeepsEachPlayerInOnePlace() {
      this.book.create(this.leader, NOW);
      this.book.invite(this.leader, this.ana, NOW);
      this.book.accept(this.ana, this.partyId(), NOW);
      Party duplicate = new Party(UUID.randomUUID(), this.bea, NOW);
      duplicate.members.add(this.ana);
      List<Party> saved = new ArrayList<>(this.book.all());
      saved.add(duplicate);

      PartyBook loaded = new PartyBook();
      loaded.loadFrom(saved);
      assertTrue(loaded.sameParty(this.leader, this.ana));
      assertEquals(List.of(this.bea), loaded.partyOf(this.bea).orElseThrow().members);
   }
}
