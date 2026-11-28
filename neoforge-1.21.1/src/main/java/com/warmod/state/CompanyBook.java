package com.warmod.state;

import com.warmod.domain.Company;
import com.warmod.domain.PlayerInvite;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import com.warmod.domain.Zone;

/**
 * El registro de compañías de mercenarios y sus invitaciones.
 *
 * <p>Vive aparte de {@link WarState} para no engordar más esa clase, pero es parte del mismo estado: se
 * guarda en el mismo fichero y en el mismo momento, porque la pertenencia a nación y a compañía se
 * excluyen y no pueden quedar a medio escribir.
 *
 * <p>Una persona está como mucho en una compañía, y quien está en una compañía no puede ser de ninguna
 * nación (y al revés). La única excepción, el rol de mercenario de un contrato de permanencia, llega
 * con los contratos.
 */
public final class CompanyBook {
   private final WarState state;
   private final Map<String, Company> companies = new LinkedHashMap<>();
   /** Reutiliza {@link PlayerInvite}: su {@code zoneId} es aquí el id de la compañía. */
   private final List<PlayerInvite> invites = new ArrayList<>();
   /**
    * Almacenes que tienen que caer al suelo en cuanto su nexo vuelva a cargarse, por el UUID de la
    * entidad. Pasa cuando una compañía se disuelve con el nexo en un chunk sin cargar: soltar objetos
    * ahí no es fiable, así que los suelta la propia entidad cuando alguien se acerca.
    */
   private final Map<String, List<String>> orphanDrops = new LinkedHashMap<>();

   CompanyBook(WarState state) {
      this.state = state;
   }

   public Collection<Company> all() {
      return this.companies.values();
   }

   public List<PlayerInvite> invites() {
      return this.invites;
   }

   public Optional<Company> byId(String id) {
      return Optional.ofNullable(this.companies.get(id));
   }

   /** Por id o por nombre, que es como la escribe un jugador. */
   public Optional<Company> resolve(String idOrName) {
      if (idOrName == null) {
         return Optional.empty();
      }

      Company direct = this.companies.get(idOrName);
      if (direct != null) {
         return Optional.of(direct);
      }

      String wanted = WarState.slugify(idOrName);
      return this.companies.values().stream().filter(c -> WarState.slugify(c.displayName).equals(wanted)).findFirst();
   }

   /** La compañía de alguien, si es de alguna. */
   public Optional<Company> of(UUID player) {
      return this.companies.values().stream().filter(c -> c.isInhabitant(player)).findFirst();
   }

   /** ¿Es de alguna nación? Estar en una como mercenario de un contrato no cuenta: se llega por la compañía. */
   public boolean isInNation(UUID player) {
      return this.state.zonesOf(player).stream().anyMatch(z -> !WarState.isMercenary(z, player));
   }

   public CreateResult create(String name, UUID leader, long now) {
      String trimmed = name == null ? "" : name.trim();
      if (trimmed.isEmpty()) {
         return CreateResult.fail(Result.INVALID_NAME);
      }

      if (this.isInNation(leader)) {
         return CreateResult.fail(Result.IN_NATION);
      }

      if (this.of(leader).isPresent()) {
         return CreateResult.fail(Result.IN_COMPANY);
      }

      if (this.resolve(trimmed).isPresent()) {
         return CreateResult.fail(Result.NAME_TAKEN);
      }

      Company company = new Company(this.uniqueId(WarState.slugify(trimmed)), trimmed, leader, now);
      company.normalize();
      this.companies.put(company.id, company);
      // Quien funda una compañía deja de estar invitado a cualquier otra.
      this.invites.removeIf(i -> i.player().equals(leader));
      this.state.markChanged();
      return new CreateResult(Result.OK, company);
   }

   /** Borra la compañía y sus invitaciones. El nexo y su almacén los recoge quien llama. */
   public void disband(Company company) {
      this.companies.remove(company.id);
      this.invites.removeIf(i -> i.zoneId().equals(company.id));
      this.state.markChanged();
   }

   public Result rename(Company company, String name) {
      String trimmed = name == null ? "" : name.trim();
      if (trimmed.isEmpty()) {
         return Result.INVALID_NAME;
      }

      Optional<Company> clash = this.resolve(trimmed);
      if (clash.isPresent() && clash.get() != company) {
         return Result.NAME_TAKEN;
      }

      company.displayName = trimmed;
      this.state.markChanged();
      return Result.OK;
   }

   public Result invite(Company company, UUID player, long now) {
      if (company.isInhabitant(player)) {
         return Result.ALREADY_MEMBER;
      }

      if (this.isInNation(player)) {
         return Result.IN_NATION;
      }

      if (this.of(player).isPresent()) {
         return Result.IN_COMPANY;
      }

      if (this.invites.stream().anyMatch(i -> i.player().equals(player) && i.zoneId().equals(company.id))) {
         return Result.ALREADY_INVITED;
      }

      this.invites.add(new PlayerInvite(player, company.id, now));
      this.state.markChanged();
      return Result.OK;
   }

   /**
    * Acepta una invitación. Se vuelve a comprobar la exclusividad aquí y no solo al invitar, porque
    * entre una cosa y otra el jugador ha podido entrar en una nación.
    */
   public Result accept(UUID player, Company company, long now) {
      boolean invited = this.invites.stream().anyMatch(i -> i.player().equals(player) && i.zoneId().equals(company.id));
      if (!invited) {
         return Result.NO_INVITE;
      }

      if (this.isInNation(player)) {
         return Result.IN_NATION;
      }

      if (this.of(player).isPresent()) {
         return Result.IN_COMPANY;
      }

      this.invites.removeIf(i -> i.player().equals(player));
      company.members.add(player);
      company.lastSeen.put(player, now);
      this.state.markChanged();
      return Result.OK;
   }

   public Result decline(UUID player, Company company) {
      if (!this.invites.removeIf(i -> i.player().equals(player) && i.zoneId().equals(company.id))) {
         return Result.NO_INVITE;
      }

      this.state.markChanged();
      return Result.OK;
   }

   public List<PlayerInvite> invitesFor(UUID player) {
      return this.invites.stream().filter(i -> i.player().equals(player)).toList();
   }

   /** Apunta que alguien de una compañía anda por aquí. No marca cambio: no merece un guardado por sí solo. */
   public void touch(UUID player, long now) {
      this.of(player).ifPresent(c -> c.lastSeen.put(player, now));
   }

   /** Compañías en las que nadie ha entrado en más de {@code maxIdleMillis}. */
   public List<Company> inactive(long now, long maxIdleMillis) {
      return this.companies.values().stream().filter(c -> now - c.lastActivity() > maxIdleMillis).toList();
   }

   // --- campamento -------------------------------------------------------------------------------

   /** La compañía cuyo nexo va a bordo de esa nave, si la hay. */
   public Optional<Company> onShip(String dimension, String ship) {
      return this.companies.values().stream()
         .filter(c -> c.nexus != null && ship.equals(c.nexus.ship) && c.nexus.dimension.equals(dimension))
         .findFirst();
   }

   /** La compañía cuyo campamento cubre ese chunk, si la hay. */
   public Optional<Company> campAt(String dimension, int chunkX, int chunkZ) {
      return this.companies.values().stream().filter(c -> c.nexus != null && c.nexus.covers(dimension, chunkX, chunkZ)).findFirst();
   }

   /**
    * ¿Se puede plantar aquí el nexo? El campamento no puede pisar ni un chunk de una nación ni el
    * campamento de otra compañía. Tocarse sí vale.
    *
    * @param sameWorld cómo reconocer las naciones de esta dimensión; las naciones guardan el nombre
    *                  de Dynmap del mundo, no el id de dimensión, así que lo decide quien llama
    */
   public PlaceResult canPlace(Company company, String dimension, int chunkX, int chunkZ, Predicate<Zone> sameWorld) {
      return this.canPlace(company, dimension, chunkX, chunkZ, false, sameWorld);
   }

   /**
    * Igual, sabiendo si va a bordo de una nave. En una nave no hay campamento que pise nada: protege
    * sus propios bloques, así que puede plantarse pase por donde pase.
    */
   public PlaceResult canPlace(Company company, String dimension, int chunkX, int chunkZ, boolean onShip, Predicate<Zone> sameWorld) {
      if (company.nexus != null) {
         return PlaceResult.ALREADY_PLACED;
      }

      if (onShip) {
         return PlaceResult.OK;
      }

      Company.Nexus probe = new Company.Nexus(dimension, chunkX * 16 + 8, 0, chunkZ * 16 + 8, 0L);
      for (long key : probe.area()) {
         if (this.state.zoneOwningChunk(key, sameWorld).isPresent()) {
            return PlaceResult.OVERLAPS_NATION;
         }
      }

      for (Company other : this.companies.values()) {
         if (other != company && other.nexus != null && !other.nexus.mobile() && other.nexus.dimension.equals(dimension)
            && Math.abs(other.nexus.chunkX - chunkX) <= 2 && Math.abs(other.nexus.chunkZ - chunkZ) <= 2) {
            return PlaceResult.OVERLAPS_CAMP;
         }
      }

      return PlaceResult.OK;
   }

   /** Planta el nexo: se acaba cualquier plazo que corriera y empieza el enfriamiento para moverlo. */
   public void place(Company company, Company.Nexus nexus, long now, long cooldownMillis) {
      company.nexus = nexus;
      company.relocateDeadline = 0L;
      company.nexusDestroyed = false;
      company.moveCooldownUntil = now + cooldownMillis;
      this.state.markChanged();
   }

   /** ¿Ha pasado ya el enfriamiento desde que se plantó? */
   public boolean canMove(Company company, long now) {
      return company.nexus != null && now >= company.moveCooldownUntil;
   }

   /** La compañía retira su nexo para llevárselo: conserva el almacén y tiene un plazo para volver a plantarlo. */
   public void pickUp(Company company, long now, long windowMillis) {
      company.nexus = null;
      company.nexusDestroyed = false;
      company.relocateDeadline = now + windowMillis;
      this.state.markChanged();
   }

   /**
    * Le han roto el nexo. El almacén ya lo ha soltado al suelo quien llama; aquí solo se vacía y
    * arranca el plazo, que es más largo que el de retirarlo por voluntad propia.
    */
   public void markDestroyed(Company company, long now, long windowMillis) {
      company.nexus = null;
      company.storage.clear();
      company.nexusDestroyed = true;
      company.relocateDeadline = now + windowMillis;
      this.state.markChanged();
   }

   /** Compañías cuyo plazo para volver a plantar el nexo ha vencido sin que lo hicieran. */
   public List<Company> expiredRelocations(long now) {
      return this.companies.values().stream().filter(c -> c.nexus == null && c.relocateDeadline > 0L && now > c.relocateDeadline).toList();
   }

   /** Deja apuntado un almacén para que lo suelte su nexo al cargarse. */
   public void addOrphanDrop(String entityUuid, List<String> storage) {
      if (entityUuid == null || storage.stream().allMatch(String::isEmpty)) {
         return;
      }

      this.orphanDrops.put(entityUuid, new ArrayList<>(storage));
      this.state.markChanged();
   }

   /** Recoge, y borra, el almacén pendiente de esa entidad. */
   public List<String> takeOrphanDrop(String entityUuid) {
      List<String> drop = this.orphanDrops.remove(entityUuid);
      if (drop != null) {
         this.state.markChanged();
      }

      return drop == null ? List.of() : drop;
   }

   public Map<String, List<String>> orphanDrops() {
      return this.orphanDrops;
   }

   public enum PlaceResult {
      OK,
      ALREADY_PLACED,
      OVERLAPS_NATION,
      OVERLAPS_CAMP
   }

   void loadFrom(Collection<Company> loaded, Collection<PlayerInvite> loadedInvites, Map<String, List<String>> loadedDrops) {
      this.companies.clear();
      this.invites.clear();
      this.orphanDrops.clear();
      this.orphanDrops.putAll(loadedDrops);
      for (Company company : loaded) {
         company.normalize();
         this.companies.put(company.id, company);
      }

      this.invites.addAll(loadedInvites);
   }

   private String uniqueId(String base) {
      String id = base;
      int i = 2;
      while (this.companies.containsKey(id)) {
         id = base + "_" + i++;
      }

      return id;
   }

   public enum Result {
      OK,
      INVALID_NAME,
      NAME_TAKEN,
      IN_NATION,
      IN_COMPANY,
      ALREADY_MEMBER,
      ALREADY_INVITED,
      NO_INVITE
   }

   public record CreateResult(Result result, Company company) {
      static CreateResult fail(Result result) {
         return new CreateResult(result, null);
      }
   }
}
