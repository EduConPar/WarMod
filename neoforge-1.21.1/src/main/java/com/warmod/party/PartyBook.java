package com.warmod.party;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Las parties y sus invitaciones, sin nada de Minecraft: quién está en cuál, quién manda y qué se
 * puede hacer. Lo que pasa alrededor —avisos, voz, guardar— lo hace {@link PartyService}.
 *
 * <p>Solo el líder gestiona: invita, expulsa, ve la lista y disuelve. El resto de miembros solo
 * puede salir, y quien no está en ninguna solo puede aceptar o rechazar invitaciones. Las
 * invitaciones viven en memoria y caducan: una invitación de ayer no significa nada hoy.
 */
public final class PartyBook {
   public static final int MAX_MEMBERS = 6;
   public static final long INVITE_MILLIS = 5L * 60 * 1000;

   public enum Outcome {
      OK,
      ALREADY_IN_PARTY,
      NOT_IN_PARTY,
      NOT_LEADER,
      LEADER_CANNOT_LEAVE,
      SELF,
      TARGET_IN_PARTY,
      NOT_MEMBER,
      FULL,
      ALREADY_INVITED,
      NO_INVITE
   }

   private final Map<UUID, Party> byId = new LinkedHashMap<>();
   private final Map<UUID, UUID> partyOf = new HashMap<>();
   /** Invitado → (party → cuándo caduca). */
   private final Map<UUID, Map<UUID, Long>> invites = new HashMap<>();

   // --- consultas --------------------------------------------------------------------------------

   public Optional<Party> partyOf(UUID player) {
      UUID id = this.partyOf.get(player);
      return id == null ? Optional.empty() : Optional.ofNullable(this.byId.get(id));
   }

   public Optional<Party> byId(UUID id) {
      return Optional.ofNullable(this.byId.get(id));
   }

   public boolean sameParty(UUID a, UUID b) {
      UUID party = this.partyOf.get(a);
      return party != null && party.equals(this.partyOf.get(b));
   }

   public Collection<Party> all() {
      return List.copyOf(this.byId.values());
   }

   /** Las parties que tienen invitado a este jugador y siguen vigentes, de la más antigua a la última. */
   public List<Party> invitesFor(UUID player, long now) {
      Map<UUID, Long> mine = this.invites.get(player);
      List<Party> parties = new ArrayList<>();
      if (mine != null) {
         mine.forEach((partyId, expires) -> {
            Party party = this.byId.get(partyId);
            if (party != null && expires > now) {
               parties.add(party);
            }
         });
      }

      return parties;
   }

   // --- el líder ---------------------------------------------------------------------------------

   public Outcome create(UUID leader, long now) {
      if (this.partyOf.containsKey(leader)) {
         return Outcome.ALREADY_IN_PARTY;
      }

      Party party = new Party(UUID.randomUUID(), leader, now);
      this.byId.put(party.id, party);
      this.partyOf.put(leader, party.id);
      // Quien funda una party deja de estar invitado a las demás: ya ha elegido.
      this.invites.remove(leader);
      return Outcome.OK;
   }

   public Outcome invite(UUID leader, UUID target, long now) {
      Optional<Party> led = this.partyOf(leader);
      if (led.isEmpty()) {
         return Outcome.NOT_IN_PARTY;
      }

      Party party = led.get();
      if (!party.isLeader(leader)) {
         return Outcome.NOT_LEADER;
      }

      if (leader.equals(target)) {
         return Outcome.SELF;
      }

      if (this.partyOf.containsKey(target)) {
         return Outcome.TARGET_IN_PARTY;
      }

      if (party.size() >= MAX_MEMBERS) {
         return Outcome.FULL;
      }

      Map<UUID, Long> mine = this.invites.computeIfAbsent(target, k -> new LinkedHashMap<>());
      Long expires = mine.get(party.id);
      if (expires != null && expires > now) {
         return Outcome.ALREADY_INVITED;
      }

      mine.put(party.id, now + INVITE_MILLIS);
      return Outcome.OK;
   }

   public Outcome kick(UUID leader, UUID target) {
      Optional<Party> led = this.partyOf(leader);
      if (led.isEmpty()) {
         return Outcome.NOT_IN_PARTY;
      }

      Party party = led.get();
      if (!party.isLeader(leader)) {
         return Outcome.NOT_LEADER;
      }

      if (leader.equals(target)) {
         return Outcome.SELF;
      }

      if (!party.has(target)) {
         return Outcome.NOT_MEMBER;
      }

      party.members.remove(target);
      this.partyOf.remove(target);
      return Outcome.OK;
   }

   /** @return la party disuelta, con sus miembros tal como estaban, o vacío si no era el líder de ninguna. */
   public Optional<Party> disband(UUID leader) {
      Optional<Party> led = this.partyOf(leader).filter(p -> p.isLeader(leader));
      led.ifPresent(party -> {
         this.byId.remove(party.id);
         party.members.forEach(this.partyOf::remove);
         this.invites.values().forEach(mine -> mine.remove(party.id));
         this.invites.values().removeIf(Map::isEmpty);
      });
      return led;
   }

   // --- los demás --------------------------------------------------------------------------------

   public Outcome accept(UUID player, UUID partyId, long now) {
      if (this.partyOf.containsKey(player)) {
         return Outcome.ALREADY_IN_PARTY;
      }

      Map<UUID, Long> mine = this.invites.get(player);
      Long expires = mine == null ? null : mine.get(partyId);
      Party party = this.byId.get(partyId);
      if (expires == null || expires <= now || party == null) {
         return Outcome.NO_INVITE;
      }

      if (party.size() >= MAX_MEMBERS) {
         return Outcome.FULL;
      }

      party.members.add(player);
      this.partyOf.put(player, party.id);
      // Dentro de una, el resto de invitaciones ya no se pueden aceptar: fuera.
      this.invites.remove(player);
      return Outcome.OK;
   }

   public Outcome decline(UUID player, UUID partyId) {
      Map<UUID, Long> mine = this.invites.get(player);
      if (mine == null || mine.remove(partyId) == null) {
         return Outcome.NO_INVITE;
      }

      if (mine.isEmpty()) {
         this.invites.remove(player);
      }

      return Outcome.OK;
   }

   public Outcome leave(UUID player) {
      Optional<Party> party = this.partyOf(player);
      if (party.isEmpty()) {
         return Outcome.NOT_IN_PARTY;
      }

      if (party.get().isLeader(player)) {
         return Outcome.LEADER_CANNOT_LEAVE;
      }

      party.get().members.remove(player);
      this.partyOf.remove(player);
      return Outcome.OK;
   }

   // --- mantenimiento ----------------------------------------------------------------------------

   /** Tira las invitaciones caducadas. */
   public void sweep(long now) {
      this.invites.values().forEach(mine -> mine.values().removeIf(expires -> expires <= now));
      this.invites.values().removeIf(Map::isEmpty);
   }

   /**
    * Carga lo guardado. Si por lo que sea un jugador aparece en dos parties, se queda en la primera:
    * mejor perder un miembro que tener a alguien en dos sitios a la vez.
    */
   public void loadFrom(Collection<Party> parties) {
      this.byId.clear();
      this.partyOf.clear();
      this.invites.clear();
      for (Party party : parties) {
         if (party == null || party.id == null || party.leader == null || this.partyOf.containsKey(party.leader)) {
            continue;
         }

         party.normalize();
         party.members.removeIf(member -> this.partyOf.containsKey(member));
         while (party.members.size() > MAX_MEMBERS) {
            party.members.remove(party.members.size() - 1);
         }

         this.byId.put(party.id, party);
         party.members.forEach(member -> this.partyOf.put(member, party.id));
      }
   }
}
