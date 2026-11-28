package com.warmod.party;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Un grupo de jugadores que juega junto: no se hacen daño, se ven en la barra de localización y
 * entran juntos a las mazmorras.
 *
 * <p>Los miembros van en orden de llegada y el líder va siempre el primero. Es un objeto de datos
 * que Gson guarda tal cual en {@code parties.json}; las reglas viven en {@link PartyBook}.
 */
public final class Party {
   public UUID id;
   public UUID leader;
   /** Incluye al líder, que es el primero. */
   public List<UUID> members = new ArrayList<>();
   public long createdAt;

   /** Para Gson. */
   Party() {
   }

   Party(UUID id, UUID leader, long now) {
      this.id = id;
      this.leader = leader;
      this.members.add(leader);
      this.createdAt = now;
   }

   public boolean has(UUID player) {
      return this.members.contains(player);
   }

   public boolean isLeader(UUID player) {
      return this.leader.equals(player);
   }

   public int size() {
      return this.members.size();
   }

   /** Tras cargar de disco: sin duplicados y con el líder dentro y el primero. */
   void normalize() {
      Set<UUID> unique = new LinkedHashSet<>();
      unique.add(this.leader);
      if (this.members != null) {
         unique.addAll(this.members);
      }

      this.members = new ArrayList<>(unique);
   }
}
