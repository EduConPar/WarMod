package com.warmod.api;

import com.warmod.party.Party;
import com.warmod.party.PartyBook;
import com.warmod.party.PartyService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Lo que warMod le cuenta a otros mods de las parties. Lo usa el mod de mazmorras para meter a toda
 * la party en la misma sala de espera.
 *
 * <p>Solo lectura: gestionar una party se hace con {@code /party}, que es quien avisa a la gente y
 * guarda en disco.
 */
public final class PartyApi {
   /** El tamaño máximo de una party. */
   public static final int MAX_MEMBERS = PartyBook.MAX_MEMBERS;

   private PartyApi() {
   }

   /** Todos los miembros de la party del jugador, con él dentro y el líder el primero; vacío si no está en ninguna. */
   public static List<UUID> membersOf(UUID player) {
      return PartyService.get().book().partyOf(player).map(party -> List.copyOf(party.members)).orElse(List.of());
   }

   public static Optional<UUID> leaderOf(UUID player) {
      return PartyService.get().book().partyOf(player).map(party -> party.leader);
   }

   public static boolean sameParty(UUID a, UUID b) {
      return PartyService.get().book().sameParty(a, b);
   }

   /** Un id estable mientras la party exista, para agrupar sin ir comparando listas. */
   public static Optional<UUID> partyId(UUID player) {
      return PartyService.get().book().partyOf(player).map((Party party) -> party.id);
   }
}
