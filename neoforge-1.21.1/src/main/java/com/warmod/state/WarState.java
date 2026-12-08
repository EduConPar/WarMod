package com.warmod.state;

import com.warmod.calendar.CalendarApi;
import com.warmod.domain.BannerData;
import com.warmod.domain.ChunkKey;
import com.warmod.domain.ChunkSets;
import com.warmod.domain.ColonyOffer;
import com.warmod.domain.Faction;
import com.warmod.domain.FactionGuarantee;
import com.warmod.domain.FactionInvite;
import com.warmod.domain.Guarantee;
import com.warmod.domain.MarkerRef;
import com.warmod.domain.PlayerInvite;
import com.warmod.domain.War;
import com.warmod.domain.WarRecord;
import com.warmod.domain.NationPermission;
import com.warmod.domain.NationRole;
import com.warmod.domain.Organization;
import com.warmod.domain.Permission;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class WarState {
   private static final Logger LOGGER = LoggerFactory.getLogger("warmod");
   private final Map<String, Zone> zones = new LinkedHashMap<>();
   private final Map<String, Faction> factions = new LinkedHashMap<>();
   private final List<PlayerInvite> playerInvites = new ArrayList<>();
   private final List<FactionInvite> factionInvites = new ArrayList<>();
   private final List<ColonyOffer> colonyOffers = new ArrayList<>();
   private final List<Guarantee> guarantees = new ArrayList<>();
   private final List<FactionGuarantee> factionGuarantees = new ArrayList<>();
   private final List<War> wars = new ArrayList<>();
   private final List<StateListener> listeners = new ArrayList<>();
   private War lastJoinedWar;
   /** La nación en gracia que frenó la última declaración o unión a una guerra, para decir cuál. */
   private Zone lastGraceBlocker;
   /** Motivo de la declaración en curso; lo deja {@link #declareWar} y lo recoge el War al crearse. */
   private String pendingCasusBelli;
   private final List<WarRecord> history = new ArrayList<>();
   /** Las compañías de mercenarios, en su propio registro (ver {@link CompanyBook}). */
   private final CompanyBook companyBook = new CompanyBook(this);
   private final ContractBook contractBook = new ContractBook(this);

   public ContractBook contracts() {
      return this.contractBook;
   }

   public CompanyBook companies() {
      return this.companyBook;
   }

   public void addListener(StateListener listener) {
      this.listeners.add(listener);
   }

   /** Avisa de que el estado ha cambiado y hay que guardarlo. Lo usa también com.warmod.protection. */
   public void markChanged() {
      this.changed();
   }

   private void changed() {
      for (StateListener l : this.listeners) {
         l.stateChanged();
      }
   }

   private void labelsChanged(Collection<String> zoneIds) {
      for (StateListener l : this.listeners) {
         l.labelsChanged(zoneIds);
      }
   }

   private void colorChanged(String zoneId) {
      for (StateListener l : this.listeners) {
         l.colorChanged(zoneId);
      }
   }

   private void geometryChanged(Collection<String> zoneIds) {
      for (StateListener l : this.listeners) {
         l.geometryChanged(zoneIds);
      }
   }

   public Optional<Zone> zoneOwningChunk(long key, Predicate<Zone> sameWorld) {
      return this.zones.values().stream().filter(sameWorld).filter(z -> z.chunks.contains(key)).findFirst();
   }

   /**
    * Reclama chunks para una zona.
    *
    * <p>Un chunk solo entra si está libre —los de otra zona se cuentan aparte y no se tocan— y si
    * queda <b>pegado al territorio que la zona ya tiene</b>. Lo segundo es lo que impide que una
    * nación siembre el mapa de parcelas sueltas: salvo la primera, cada reclamación tiene que
    * continuar la mancha. La comprobación se hace contra el territorio que va creciendo dentro de
    * esta misma llamada, así que reclamar un radio de golpe funciona aunque el borde exterior no
    * tocase el territorio original.
    */
   public WarState.ChunkClaimReport claimChunks(Zone zone, Collection<Long> keys, Predicate<Zone> sameWorld) {
      int applied = 0;
      int taken = 0;
      int detached = 0;

      // Una zona sin territorio puede empezar donde quiera; a partir de ahí, todo va pegado.
      boolean anchored = !zone.chunks.isEmpty();
      List<Long> pending = new ArrayList<>(keys);
      boolean progress = true;

      while (progress && !pending.isEmpty()) {
         progress = false;
         Iterator<Long> it = pending.iterator();

         while (it.hasNext()) {
            long key = it.next();
            Optional<Zone> owner = this.zoneOwningChunk(key, sameWorld);
            if (owner.isPresent() && owner.get() != zone) {
               taken++;
               it.remove();
            } else if (!anchored || this.touchesZone(zone, key)) {
               if (zone.chunks.add(key)) {
                  applied++;
                  anchored = true;
                  progress = true;
               }

               it.remove();
            }
         }
      }

      detached = pending.size();
      if (applied > 0) {
         this.geometryMutated(new HashSet<>(List.of(zone.id)));
      }

      return new WarState.ChunkClaimReport(applied, taken, detached);
   }

   /** ¿Este chunk toca por un lado el territorio de la zona? */
   private boolean touchesZone(Zone zone, long key) {
      for (long n : ChunkSets.neighbors(key)) {
         if (zone.chunks.contains(n)) {
            return true;
         }
      }

      return false;
   }

   /**
    * Libera chunks. Con {@code only} a null se liberan los de cualquier zona, que es lo que hace un
    * admin; con una zona concreta solo se tocan los suyos, para que un líder no pueda ir soltando
    * territorio ajeno.
    */
   public int unclaimChunks(Collection<Long> keys, Predicate<Zone> sameWorld, Zone only) {
      int removed = 0;
      Set<String> touched = new HashSet<>();

      for (long key : keys) {
         for (Zone zone : this.zones.values()) {
            if ((only == null || zone == only) && sameWorld.test(zone) && zone.chunks.remove(key)) {
               removed++;
               touched.add(zone.id);
            }
         }
      }

      if (removed > 0) {
         this.geometryMutated(touched);
      }

      return removed;
   }

   public int transferChunks(Zone target, Collection<Long> keys, Predicate<Zone> sameWorld) {
      int applied = 0;
      Set<String> touched = new HashSet<>();

      for (long key : keys) {
         for (Zone zone : this.zones.values()) {
            if (zone != target && sameWorld.test(zone) && zone.chunks.remove(key)) {
               touched.add(zone.id);
            }
         }

         if (target.chunks.add(key)) {
            applied++;
         }
      }

      if (applied > 0 || !touched.isEmpty()) {
         touched.add(target.id);
         this.geometryMutated(touched);
      }

      return applied;
   }

   public void setChunks(Zone zone, Collection<Long> keys) {
      zone.chunks.clear();
      zone.chunks.addAll(keys);
      this.geometryMutated(new HashSet<>(List.of(zone.id)));
   }

   private void geometryMutated(Set<String> touched) {
      this.normalizeTerritories(touched);
      this.fillEnclosedHoles(touched);

      for (String id : touched) {
         Zone zone = this.zones.get(id);
         if (zone != null) {
            this.pruneRegions(zone);
         }
      }

      this.changed();
      this.geometryChanged(touched);
   }

   private static final long MAX_HOLE_FILL_SPAN = 1000000L;

   private void fillEnclosedHoles(Set<String> touched) {
      for (String id : touched) {
         Zone zone = this.zones.get(id);
         if (zone != null && zone.chunks.size() > 1) {
            Set<Long> holes = this.enclosedHoles(zone);
            if (!holes.isEmpty()) {
               zone.chunks.addAll(holes);
            }
         }
      }
   }

   private Set<Long> enclosedHoles(Zone zone) {
      Set<Long> holes = enclosedCells(zone.chunks);
      if (holes.isEmpty()) {
         return holes;
      } else {
         Predicate<Zone> sameWorld = other -> zone.world != null && zone.world.equals(other.world);
         Set<Long> reserved = this.reservedPendingConquestChunks(zone.world);
         holes.removeIf(key -> reserved.contains(key) || this.zoneOwningChunk(key, sameWorld).isPresent());
         return holes;
      }
   }

   /**
    * Celdas vacías que quedan geométricamente encerradas por {@code filled}: las que el relleno por
    * inundación no alcanza desde fuera de su caja envolvente. Es el hueco que {@code ChunkOutliner}
    * pinta como si perteneciera al conjunto, así que el dato debe incluirlo.
    */
   private static Set<Long> enclosedCells(Set<Long> filled) {
      if (filled.size() < 4) {
         return new HashSet<>();
      }

      int minX = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxZ = Integer.MIN_VALUE;

      for (long key : filled) {
         int x = ChunkKey.x(key);
         int z = ChunkKey.z(key);
         minX = Math.min(minX, x);
         maxX = Math.max(maxX, x);
         minZ = Math.min(minZ, z);
         maxZ = Math.max(maxZ, z);
      }

      minX--;
      maxX++;
      minZ--;
      maxZ++;
      int width = maxX - minX + 1;
      int height = maxZ - minZ + 1;
      long span = (long)width * height;
      if (span > MAX_HOLE_FILL_SPAN) {
         return new HashSet<>();
      }

      int cells = (int)span;
      boolean[] blocked = new boolean[cells];

      for (long key : filled) {
         blocked[ChunkKey.x(key) - minX + (ChunkKey.z(key) - minZ) * width] = true;
      }

      // El borde de la caja está garantizado vacío porque la hemos ampliado un chunk, así que
      // sirve de semilla del "fuera". Se recorre con arrays planos y no con HashSet<Long>: el
      // boxeo hacía que una nación alargada tardase cientos de milisegundos por reclamación.
      boolean[] outside = new boolean[cells];
      int[] stack = new int[cells];
      int top = 0;

      for (int x = 0; x < width; x++) {
         top = pushOutside(blocked, outside, stack, top, x);
         top = pushOutside(blocked, outside, stack, top, x + (height - 1) * width);
      }

      for (int z = 0; z < height; z++) {
         top = pushOutside(blocked, outside, stack, top, z * width);
         top = pushOutside(blocked, outside, stack, top, width - 1 + z * width);
      }

      while (top > 0) {
         int index = stack[--top];
         int x = index % width;
         if (x > 0) {
            top = pushOutside(blocked, outside, stack, top, index - 1);
         }

         if (x < width - 1) {
            top = pushOutside(blocked, outside, stack, top, index + 1);
         }

         if (index >= width) {
            top = pushOutside(blocked, outside, stack, top, index - width);
         }

         if (index < cells - width) {
            top = pushOutside(blocked, outside, stack, top, index + width);
         }
      }

      Set<Long> holes = new HashSet<>();

      for (int index = 0; index < cells; index++) {
         if (!blocked[index] && !outside[index]) {
            holes.add(ChunkKey.pack(minX + index % width, minZ + index / width));
         }
      }

      return holes;
   }

   private static int pushOutside(boolean[] blocked, boolean[] outside, int[] stack, int top, int index) {
      if (!blocked[index] && !outside[index]) {
         outside[index] = true;
         stack[top++] = index;
      }

      return top;
   }

   private Set<Long> reservedPendingConquestChunks(String world) {
      Set<Long> reserved = new HashSet<>();
      if (world != null) {
         for (War war : this.wars) {
            for (War.PendingConquest pending : war.pendingConquests) {
               Zone from = this.zones.get(pending.fromZoneId);
               if (from != null && world.equals(from.world)) {
                  reserved.addAll(pending.chunks);
               }
            }
         }
      }

      return reserved;
   }

   private void pruneRegions(Zone zone) {
      // Se quitan los chunks que la zona ya no tiene, pero la región se queda aunque se vacíe: el
      // jugador la creó a propósito y sigue siendo el destino al que pinta.
      zone.regions.values().forEach(s -> s.retainAll(zone.chunks));
      this.fillEnclosedRegionHoles(zone);
   }

   /**
    * Crea una región sin chunks. Existe en cuanto se le pone nombre, y el pincel o el mapa solo
    * tienen que ir llenándola; así se puede preparar el reparto antes de haber reclamado nada.
    *
    * @return false si el nombre está vacío o ya lo lleva otra región de la misma zona
    */
   public boolean createRegion(Zone zone, String name) {
      String trimmed = name.trim();
      if (trimmed.isEmpty() || zone.regions.keySet().stream().anyMatch(n -> n.equalsIgnoreCase(trimmed))) {
         return false;
      }

      zone.regions.put(trimmed, new HashSet<>());
      this.claimCapitalIfFirst(zone, trimmed);
      this.changed();
      return true;
   }

   /**
    * La primera región de una nación es su capital mientras no se diga otra cosa. También recoge el
    * caso de que la capital apuntara a una región ya borrada, que si no dejaría a la zona sin capital
    * teniendo regiones de sobra.
    */
   private void claimCapitalIfFirst(Zone zone, String region) {
      if (zone.capitalRegion == null || !zone.regions.containsKey(zone.capitalRegion)) {
         zone.capitalRegion = region;
      }
   }

   /**
    * Absorbe en cada región los chunks que esa región rodea por completo. Solo se absorben chunks de
    * la propia zona que no pertenezcan ya a otra región, de modo que rodear a una región vecina nunca
    * se la roba.
    */
   private void fillEnclosedRegionHoles(Zone zone) {
      this.fillEnclosedRegionHoles(zone, null);
   }

   /**
    * @param onlyRegion si no es null, solo se revisa esa región. Encerrar un hueco requiere crecer,
    *                   así que tras tocar una sola región las demás no pueden haber ganado huecos y
    *                   recalcularlas sería tirar el tiempo (el pincel llama a esto en cada chunk).
    */
   private void fillEnclosedRegionHoles(Zone zone, String onlyRegion) {
      for (Entry<String, Set<Long>> entry : zone.regions.entrySet()) {
         if (onlyRegion != null && !onlyRegion.equals(entry.getKey())) {
            continue;
         }

         Set<Long> holes = enclosedCells(entry.getValue());
         if (!holes.isEmpty()) {
            holes.retainAll(zone.chunks);
            for (Entry<String, Set<Long>> other : zone.regions.entrySet()) {
               if (!other.getKey().equals(entry.getKey())) {
                  holes.removeAll(other.getValue());
               }
            }

            entry.getValue().addAll(holes);
         }
      }
   }

   public WarState.RegionResult addRegionChunk(Zone zone, String region, long key) {
      if (!zone.chunks.contains(key)) {
         return WarState.RegionResult.NOT_ZONE_CHUNK;
      } else {
         zone.regions.values().forEach(s -> s.remove(key));
         zone.regions.computeIfAbsent(region, k -> new HashSet<>()).add(key);
         this.claimCapitalIfFirst(zone, region);
         this.fillEnclosedRegionHoles(zone, region);
         this.changed();
         return WarState.RegionResult.OK;
      }
   }

   public boolean removeRegionChunk(Zone zone, String region, long key) {
      Set<Long> chunks = zone.regions.get(region);
      if (chunks != null && chunks.remove(key)) {
         this.fillEnclosedRegionHoles(zone, region);
         this.changed();
         Set<Long> after = zone.regions.get(region);
         return after == null || !after.contains(key);
      } else {
         return false;
      }
   }

   /**
    * Renombra una región conservando sus chunks. Arrastra las referencias que guardan el nombre por
    * separado: la región capital de la zona y las regiones en disputa de las batallas ya programadas.
    * Se niega si la batalla ya ha empezado, porque las capturas en curso están indexadas por nombre y
    * quedarían huérfanas a mitad de combate.
    */
   public WarState.RegionRenameResult renameRegion(Zone zone, String from, String to) {
      String trimmed = to == null ? "" : to.trim();
      if (trimmed.isEmpty()) {
         return WarState.RegionRenameResult.INVALID_NAME;
      } else if (!zone.regions.containsKey(from)) {
         return WarState.RegionRenameResult.NOT_FOUND;
      } else if (zone.regions.keySet().stream().anyMatch(name -> !name.equals(from) && name.equalsIgnoreCase(trimmed))) {
         // Se excluye la propia región para poder corregirle solo las mayúsculas.
         return WarState.RegionRenameResult.NAME_TAKEN;
      } else {
         String oldRef = zone.id + ":" + from;

         for (War war : this.wars) {
            if (war.battle != null && war.battle.started && war.battle.regions.contains(oldRef)) {
               return WarState.RegionRenameResult.IN_BATTLE;
            }
         }

         zone.regions.put(trimmed, zone.regions.remove(from));
         if (from.equals(zone.capitalRegion)) {
            zone.capitalRegion = trimmed;
         }

         String newRef = zone.id + ":" + trimmed;

         for (War warx : this.wars) {
            if (warx.battle != null) {
               warx.battle.regions.replaceAll(ref -> ref.equals(oldRef) ? newRef : ref);
            }
         }

         this.changed();
         return WarState.RegionRenameResult.OK;
      }
   }

   public boolean deleteRegion(Zone zone, String region) {
      if (zone.regions.remove(region) == null) {
         return false;
      } else {
         // Borrar la capital dejaría a la zona apuntando a una región que ya no está, y de eso
         // depende ahora la protección: se pasa el título a cualquier otra, o a ninguna si no queda.
         if (region.equals(zone.capitalRegion)) {
            zone.capitalRegion = zone.regions.keySet().stream().findFirst().orElse(null);
         }

         this.fillEnclosedRegionHoles(zone);
         this.changed();
         return true;
      }
   }

   public Optional<String> regionOfChunk(Zone zone, long key) {
      return zone.regions.entrySet().stream().filter(e -> e.getValue().contains(key)).map(Entry::getKey).findFirst();
   }

   public List<War> wars() {
      return this.wars;
   }

   public Optional<War> war(String id) {
      return this.wars.stream().filter(w -> w.id.equalsIgnoreCase(id)).findFirst();
   }

   public Optional<War> lastJoinedWar() {
      return Optional.ofNullable(this.lastJoinedWar);
   }

   public Optional<Zone> lastGraceBlocker() {
      return Optional.ofNullable(this.lastGraceBlocker);
   }

   /**
    * La primera nación del bando que sigue en su semana de gracia, o null. Un bando que es una facción
    * cuenta a todas sus naciones: si no, meterse en una bastaría para arrastrar a la recién llegada.
    */
   private Zone graceBlocker(Zone zone, Faction faction) {
      if (zone != null) {
         return com.warmod.protection.NationGrace.inGrace(zone) ? zone : null;
      }

      if (faction != null) {
         for (String memberId : faction.memberZoneIds) {
            Zone member = this.zones.get(memberId);
            if (member != null && com.warmod.protection.NationGrace.inGrace(member)) {
               return member;
            }
         }
      }

      return null;
   }

   public WarState.WarDeclareResult declareWar(Zone attackerZone, Faction attackerFaction, Zone defenderZone, Faction defenderFaction) {
      return this.declareWar(attackerZone, attackerFaction, defenderZone, defenderFaction, null);
   }

   public WarState.WarDeclareResult declareWar(
      Zone attackerZone, Faction attackerFaction, Zone defenderZone, Faction defenderFaction, String casusBelli
   ) {
      this.pendingCasusBelli = casusBelli;
      this.lastJoinedWar = null;
      String attackerId = attackerZone != null ? attackerZone.id : attackerFaction.id;
      String defenderId = defenderZone != null ? defenderZone.id : defenderFaction.id;
      if (attackerId.equals(defenderId) && attackerZone != null == (defenderZone != null)) {
         return WarState.WarDeclareResult.SAME_SIDE;
      } else if (!canDeal(attackerZone) || !canDeal(defenderZone)) {
         return WarState.WarDeclareResult.SIDE_IS_ABANDONED;
      } else if ((this.lastGraceBlocker = this.graceBlocker(attackerZone, attackerFaction)) != null
         || (this.lastGraceBlocker = this.graceBlocker(defenderZone, defenderFaction)) != null) {
         // Una nación recién fundada no declara guerras ni se las declaran hasta que pase su gracia.
         return WarState.WarDeclareResult.IN_GRACE;
      } else if (!hasCapitalRegion(attackerZone) || !hasCapitalRegion(defenderZone)) {
         // Sin capital no hay nada que tomar ni que perder: una guerra se decide sobre las capitales.
         return WarState.WarDeclareResult.NO_CAPITAL;
      } else if (attackerZone != null && attackerZone.isColony()) {
         // Una colonia solo puede declararle la guerra a su propia capital, y eso es una guerra de
         // independencia. Contra cualquier otra nación no tiene voz propia: pelea las de su capital.
         return defenderZone != null && defenderZone.id.equals(attackerZone.parentZoneId)
            ? this.declareIndependence(attackerZone, defenderZone)
            : WarState.WarDeclareResult.NOT_OWN_CAPITAL;
      } else if ((attackerZone == null || !attackerZone.isColony()) && (defenderZone == null || !defenderZone.isColony())) {
         for (War war : this.wars) {
            boolean sameForward = attackerId.equals(sideId(war, true)) && defenderId.equals(sideId(war, false));
            boolean sameReverse = attackerId.equals(sideId(war, false)) && defenderId.equals(sideId(war, true));
            if (sameForward || sameReverse) {
               return WarState.WarDeclareResult.ALREADY_AT_WAR;
            }
         }

         for (War warx : this.wars) {
            Boolean targetSide = this.sideOfParticipant(warx, defenderId);
            if (targetSide != null) {
               if (this.sideOfParticipant(warx, attackerId) != null) {
                  return WarState.WarDeclareResult.ALREADY_AT_WAR;
               }

               // Quien declara la guerra a alguien que ya estaba en guerra entra contra él y solo
               // contra él: comparte guerra con los que ya le atacaban, pero no bando. Se le abre un
               // frente propio para que las batallas de cada uno vayan por separado.
               Set<String> allies = targetSide ? warx.defenderAllyZoneIds : warx.attackerAllyZoneIds;
               String front = attackerId;
               if (attackerZone != null) {
                  allies.add(attackerZone.id);
                  warx.fronts.put(attackerZone.id, front);
               } else {
                  allies.addAll(attackerFaction.memberZoneIds);
                  warx.fronts.put(attackerFaction.id, front);
                  attackerFaction.memberZoneIds.forEach(memberId -> warx.fronts.put(memberId, front));
               }

               this.lastJoinedWar = warx;
               this.changed();
               return WarState.WarDeclareResult.JOINED_EXISTING;
            }
         }

         War warxx = new War();
         warxx.id = slugify(attackerId + "_vs_" + defenderId);
         warxx.attackerZoneId = attackerZone != null ? attackerZone.id : null;
         warxx.attackerFactionId = attackerFaction != null ? attackerFaction.id : null;
         warxx.defenderZoneId = defenderZone != null ? defenderZone.id : null;
         warxx.defenderFactionId = defenderFaction != null ? defenderFaction.id : null;
         warxx.casusBelli = this.pendingCasusBelli;
         if (defenderZone != null) {
            for (Zone guarantor : this.guarantorsOf(defenderZone.id)) {
               // Un garante en su semana de gracia no entra: la gracia es no verse en ninguna guerra.
               if (!this.isOnAttackerSide(warxx, guarantor.id) && !com.warmod.protection.NationGrace.inGrace(guarantor)) {
                  warxx.defenderAllyZoneIds.add(guarantor.id);
               }
            }

            for (Faction guarantorFaction : this.factionGuarantorsOf(defenderZone.id)) {
               for (String memberId : guarantorFaction.memberZoneIds) {
                  if (!this.isOnAttackerSide(warxx, memberId)
                     && !com.warmod.protection.NationGrace.inGrace(this.zones.get(memberId))) {
                     warxx.defenderAllyZoneIds.add(memberId);
                  }
               }
            }
         }

         this.wars.add(warxx);
         WarRecord record = new WarRecord();
         record.casusBelli = warxx.casusBelli;
         record.warId = warxx.id;
         String attackerName = attackerZone != null ? attackerZone.displayName : attackerFaction.displayName;
         String defenderName = defenderZone != null ? defenderZone.displayName : defenderFaction.displayName;
         record.name = attackerName + " vs " + defenderName;
         record.attackerId = attackerZone != null ? attackerZone.id : attackerFaction.id;
         record.defenderId = defenderZone != null ? defenderZone.id : defenderFaction.id;
         record.attackerName = attackerName;
         record.defenderName = defenderName;
         record.startedAt = System.currentTimeMillis();
         record.startedAtServerDate = CalendarApi.currentDateString();
         record.participants.add(attackerName);
         record.participants.add(defenderName);

         for (String allyId : warxx.defenderAllyZoneIds) {
            this.zone(allyId).ifPresent(ally -> record.participants.add(ally.displayName));
         }

         this.history.add(record);
         this.changed();
         return WarState.WarDeclareResult.OK;
      } else {
         return WarState.WarDeclareResult.SIDE_IS_COLONY;
      }
   }

   /**
    * Una colonia se levanta contra su capital. Además de abrir la guerra, la saca de los conflictos
    * en los que estaba solo por arrastre: quien pelea por su independencia deja de pelear las guerras
    * de aquel del que quiere independizarse.
    */
   private WarState.WarDeclareResult declareIndependence(Zone colony, Zone capital) {
      for (War existing : this.wars) {
         if (existing.independence && colony.id.equals(existing.attackerZoneId) && capital.id.equals(existing.defenderZoneId)) {
            return WarState.WarDeclareResult.ALREADY_AT_WAR;
         }
      }

      for (War existing : this.wars) {
         if (!existing.practice && this.sideOfParticipant(existing, capital.id) != null) {
            existing.secededZoneIds.add(colony.id);
            this.logWarEvent(existing, Msg.raw("warmod.war.history.event.seceded", colony.displayName, capital.displayName));
         }
      }

      War war = new War();
      war.id = this.uniqueWarId(slugify(colony.id + "_vs_" + capital.id));
      war.independence = true;
      war.attackerZoneId = colony.id;
      war.defenderZoneId = capital.id;
      war.casusBelli = this.pendingCasusBelli;
      this.wars.add(war);

      WarRecord record = new WarRecord();
      record.casusBelli = war.casusBelli;
      record.warId = war.id;
      record.name = colony.displayName + " vs " + capital.displayName;
      record.attackerId = colony.id;
      record.defenderId = capital.id;
      record.attackerName = colony.displayName;
      record.defenderName = capital.displayName;
      record.independence = true;
      record.startedAt = System.currentTimeMillis();
      record.startedAtServerDate = CalendarApi.currentDateString();
      record.participants.add(colony.displayName);
      record.participants.add(capital.displayName);
      this.history.add(record);
      this.changed();
      return WarState.WarDeclareResult.OK;
   }

   /**
    * ¿Está esta zona metida en alguna guerra de verdad? Los simulacros no cuentan, ni las guerras de
    * las que se haya salido al declarar su independencia.
    */
   public boolean isAtWar(String zoneId) {
      return this.activeWarOf(zoneId).isPresent();
   }

   /** La primera guerra en la que anda metida esta zona, para poder decir cuál es al negarle algo. */
   public Optional<War> activeWarOf(String zoneId) {
      for (War war : this.wars) {
         if (!war.practice && !this.hasSeceded(war, zoneId) && this.sideOfParticipant(war, zoneId) != null) {
            return Optional.of(war);
         }
      }

      // Una colonia pelea las guerras de su capital mientras no se haya levantado contra ella.
      Zone zone = this.zones.get(zoneId);
      if (zone != null && zone.isColony()) {
         for (War war : this.wars) {
            if (!war.practice && !this.hasSeceded(war, zoneId) && this.sideOfParticipant(war, zone.parentZoneId) != null) {
               return Optional.of(war);
            }
         }
      }

      return Optional.empty();
   }

   /** El frente en el que pelea un participante, o null si es el original de la guerra. */
   public String frontOf(War war, String participantId) {
      return war.fronts == null ? null : war.fronts.get(participantId);
   }

   /**
    * ¿Pelea este participante en ese frente? El bando defensor pelea en todos, que es lo propio de
    * quien está siendo atacado por varios a la vez; los atacantes solo en el suyo.
    */
   public boolean inFront(War war, String participantId, boolean attacker, String front) {
      return !attacker || java.util.Objects.equals(this.frontOf(war, participantId), front);
   }

   /** ¿Se ha salido esta zona de la guerra por haber declarado su independencia? */
   public boolean hasSeceded(War war, String zoneId) {
      return war.secededZoneIds != null && war.secededZoneIds.contains(zoneId);
   }

   /** Deja apuntado a qué frente pertenece la batalla programada. */
   public void setBattleFront(War war, String front) {
      if (war.battle != null) {
         war.battle.front = front;
         this.changed();
      }
   }

   public Optional<War> declarePracticeWar(Zone attackerZone, Faction attackerFaction, Zone defenderZone, Faction defenderFaction) {
      String attackerId = attackerZone != null ? attackerZone.id : attackerFaction.id;
      String defenderId = defenderZone != null ? defenderZone.id : defenderFaction.id;
      if (attackerId.equals(defenderId) && attackerZone != null == (defenderZone != null)) {
         return Optional.empty();
      } else {
         War war = new War();
         war.practice = true;
         war.id = this.uniqueWarId(slugify("practice_" + attackerId + "_vs_" + defenderId));
         war.attackerZoneId = attackerZone != null ? attackerZone.id : null;
         war.attackerFactionId = attackerFaction != null ? attackerFaction.id : null;
         war.defenderZoneId = defenderZone != null ? defenderZone.id : null;
         war.defenderFactionId = defenderFaction != null ? defenderFaction.id : null;
         this.wars.add(war);
         this.changed();
         return Optional.of(war);
      }
   }

   private String uniqueWarId(String base) {
      if (this.war(base).isEmpty()) {
         return base;
      } else {
         int i = 2;

         while (this.war(base + "_" + i).isPresent()) {
            i++;
         }

         return base + "_" + i;
      }
   }

   public WarState.WarJoinResult joinWar(War war, boolean attackerSide, Zone zone, Faction faction) {
      if (zone != null && zone.isAbandoned()) {
         return WarState.WarJoinResult.SIDE_IS_ABANDONED;
      } else if (zone != null && zone.isColony()) {
         return WarState.WarJoinResult.SIDE_IS_COLONY;
      } else if ((this.lastGraceBlocker = this.graceBlocker(zone, faction)) != null) {
         return WarState.WarJoinResult.IN_GRACE;
      } else {
         String id = zone != null ? zone.id : faction.id;
         if (this.sideOfParticipant(war, id) != null) {
            return WarState.WarJoinResult.ALREADY_IN_WAR;
         } else {
            Set<String> allies = attackerSide ? war.attackerAllyZoneIds : war.defenderAllyZoneIds;
            if (zone != null) {
               allies.add(zone.id);
            } else {
               for (String memberId : faction.memberZoneIds) {
                  if (this.sideOfParticipant(war, memberId) == null) {
                     allies.add(memberId);
                  }
               }
            }

            this.changed();
            return WarState.WarJoinResult.OK;
         }
      }
   }

   /**
    * De qué lado está una nación en una guerra, contando que una colonia pelea en el de su capital.
    * Null si no está metida o se ha independizado.
    */
   public Boolean sideOfZone(War war, Zone zone) {
      if (this.hasSeceded(war, zone.id)) {
         return null;
      }

      Boolean own = this.sideOfParticipant(war, zone.id);
      if (own != null || !zone.isColony()) {
         return own;
      }

      Zone capital = this.zone(zone.parentZoneId).orElse(null);
      return capital == null || this.hasSeceded(war, capital.id) ? null : this.sideOfParticipant(war, capital.id);
   }

   public Boolean sideOfParticipant(War war, String id) {
      if (id.equals(war.attackerZoneId) || id.equals(war.attackerFactionId)) {
         return true;
      } else if (!id.equals(war.defenderZoneId) && !id.equals(war.defenderFactionId)) {
         if (this.faction(war.attackerFactionId).map(f -> f.memberZoneIds.contains(id)).orElse(false)) {
            return true;
         } else if (this.faction(war.defenderFactionId).map(f -> f.memberZoneIds.contains(id)).orElse(false)) {
            return false;
         } else if (war.attackerAllyZoneIds != null && war.attackerAllyZoneIds.contains(id)) {
            return true;
         } else {
            return war.defenderAllyZoneIds != null && war.defenderAllyZoneIds.contains(id) ? false : null;
         }
      } else {
         return false;
      }
   }

   private boolean isOnAttackerSide(War war, String zoneId) {
      return zoneId.equals(war.attackerZoneId)
         ? true
         : war.attackerFactionId != null && this.faction(war.attackerFactionId).map(f -> f.memberZoneIds.contains(zoneId)).orElse(false);
   }

   /** Una zona vale para la guerra si tiene al menos una región y esa región es su capital. */
   private static boolean hasCapitalRegion(Zone zone) {
      return zone == null || zone.capitalRegion != null && zone.regions.containsKey(zone.capitalRegion);
   }

   private static String sideId(War war, boolean attacker) {
      return attacker
         ? (war.attackerZoneId != null ? war.attackerZoneId : war.attackerFactionId)
         : (war.defenderZoneId != null ? war.defenderZoneId : war.defenderFactionId);
   }

   public void endWar(War war) {
      this.wars.remove(war);
      this.historyOf(war.id).ifPresent(record -> {
         if (record.endedAt == 0L) {
            record.endedAt = System.currentTimeMillis();
            record.endedAtServerDate = CalendarApi.currentDateString();
         }
      });
      this.changed();
   }

   public List<WarRecord> warHistory() {
      return this.history;
   }

   public Optional<WarRecord> historyOf(String warId) {
      WarRecord best = null;

      for (WarRecord record : this.history) {
         if (record.warId.equalsIgnoreCase(warId)) {
            if (record.endedAt == 0L) {
               return Optional.of(record);
            }

            if (best == null || record.startedAt > best.startedAt) {
               best = record;
            }
         }
      }

      return Optional.ofNullable(best);
   }

   public void loadHistory(Collection<WarRecord> records) {
      this.history.clear();

      for (WarRecord record : records) {
         record.normalize();
         this.history.add(record);
      }
   }

   /** La crónica entera, de solo lectura: la enseñan el comando y el menú de guerras. */
   public List<WarRecord> history() {
      return java.util.Collections.unmodifiableList(this.history);
   }

   public void logWarEvent(War war, String message) {
      this.historyOf(war.id).ifPresent(record -> {
         record.events.add(new WarRecord.EventRecord(System.currentTimeMillis(), CalendarApi.currentDateString(), message));
         this.changed();
      });
   }

   public void addWarParticipant(War war, String displayName) {
      this.historyOf(war.id).ifPresent(record -> {
         if (!record.participants.contains(displayName)) {
            record.participants.add(displayName);
            this.changed();
         }
      });
   }

   public void recordBattle(War war, WarRecord.BattleRecord battle) {
      this.historyOf(war.id).ifPresent(record -> {
         record.battles.add(battle);
         record.totalDeaths = record.totalDeaths + battle.deaths;
         this.changed();
      });
   }

   /**
    * Renombra la guerra y arrastra el identificador interno al equivalente del nombre nuevo ('La
    * Guerra de 1 Hora' pasa a ser 'la_guerra_de_1_hora'). El id se usa como clave de las capturas, los
    * estandartes repartidos y las capas del mapa, así que solo se cambia si no hay batalla montada:
    * hacerlo a media guerra dejaría todo eso apuntando a un nombre que ya no existe.
    */
   public WarState.WarRenameResult renameWar(String warId, String name) {
      String trimmed = name == null ? "" : name.trim();
      if (trimmed.isEmpty()) {
         return WarState.WarRenameResult.INVALID_NAME;
      }

      Optional<WarRecord> recordOpt = this.historyOf(warId);
      if (recordOpt.isEmpty()) {
         return WarState.WarRenameResult.NOT_FOUND;
      }

      WarRecord record = recordOpt.get();
      String newId = slugify(trimmed);
      War war = this.war(record.warId).orElse(null);

      if (!newId.equals(record.warId)) {
         if (war != null && war.battle != null) {
            return WarState.WarRenameResult.IN_BATTLE;
         }

         boolean taken = this.wars.stream().anyMatch(w -> w != war && w.id.equalsIgnoreCase(newId))
            || this.history.stream().anyMatch(r -> r != record && r.warId.equalsIgnoreCase(newId));
         if (taken) {
            return WarState.WarRenameResult.ID_TAKEN;
         }

         record.warId = newId;
         if (war != null) {
            war.id = newId;
         }
      }

      record.name = trimmed;
      this.changed();
      return WarState.WarRenameResult.OK;
   }

   /** Identificador interno que le corresponde a un nombre de guerra. */
   public static String idForName(String name) {
      return slugify(name == null ? "" : name.trim());
   }

   /**
    * Declara el vencedor de una guerra ya terminada. No añade ningún evento ni toca las fechas: la
    * crónica debe seguir contando cuándo pasó cada cosa, no cuándo se corrigió el resultado.
    */
   public boolean setWarWinner(String warId, String winner) {
      Optional<WarRecord> record = this.historyOf(warId);
      if (record.isEmpty()) {
         return false;
      } else {
         record.get().winner = winner;
         this.changed();
         return true;
      }
   }

   /** @param book null para retirar la crónica escrita y volver al resumen generado. */
   public boolean setWarBook(String warId, WarRecord.BookRecord book) {
      Optional<WarRecord> record = this.historyOf(warId);
      if (record.isEmpty()) {
         return false;
      } else {
         record.get().book = book;
         this.changed();
         return true;
      }
   }

   public int clearHistory() {
      int before = this.history.size();
      this.history.removeIf(record -> record.endedAt != 0L);
      int removed = before - this.history.size();
      if (removed > 0) {
         this.changed();
      }

      return removed;
   }

   public boolean clearHistoryEntry(WarRecord record) {
      boolean removed = this.history.remove(record);
      if (removed) {
         this.changed();
      }

      return removed;
   }

   public boolean renameBattle(String warId, int number, String name) {
      Optional<WarRecord> record = this.historyOf(warId);
      if (!record.isEmpty() && number >= 1 && number <= record.get().battles.size()) {
         record.get().battles.get(number - 1).name = name;
         this.changed();
         return true;
      } else {
         return false;
      }
   }

   public void scheduleBattle(War war, War.Battle battle) {
      war.battle = battle;
      this.changed();
   }

   public void cancelBattle(War war) {
      war.battle = null;
      this.changed();
   }

   public void markBattleStarted(War war) {
      if (war.battle != null) {
         war.battle.started = true;
      }

      this.changed();
   }

   public int conquerRegion(War war, Zone from, String regionName, Zone to, String pendingFactionId) {
      Set<Long> chunks = from.regions.remove(regionName);
      if (chunks != null && !chunks.isEmpty()) {
         from.chunks.removeAll(chunks);
         Set<String> touched = new HashSet<>(List.of(from.id));
         if (to != null) {
            to.chunks.addAll(chunks);
            to.regions.computeIfAbsent(regionName, k -> new HashSet<>()).addAll(chunks);
            touched.add(to.id);
         } else {
            War.PendingConquest pending = new War.PendingConquest();
            pending.region = regionName;
            pending.fromZoneId = from.id;
            pending.factionId = pendingFactionId;
            pending.chunks.addAll(chunks);
            war.pendingConquests.add(pending);
         }

         this.fillEnclosedHoles(touched);
         this.changed();
         this.geometryChanged(touched);
         return chunks.size();
      } else {
         return 0;
      }
   }

   public void addWarPoints(War war, String zoneId, int points) {
      if (zoneId != null && points != 0) {
         war.points.merge(zoneId, points, Integer::sum);
         this.changed();
      }
   }

   public void assignConquest(War war, War.PendingConquest pending, Zone to) {
      to.chunks.addAll(pending.chunks);
      to.regions.computeIfAbsent(pending.region, k -> new HashSet<>()).addAll(pending.chunks);
      war.pendingConquests.remove(pending);
      this.fillEnclosedHoles(new HashSet<>(List.of(to.id)));
      this.changed();
      this.geometryChanged(List.of(to.id));
   }

   public int transferRegion(Zone from, String regionName, Zone to) {
      if (from == to) {
         return 0;
      } else {
         Set<Long> chunks = from.regions.remove(regionName);
         if (chunks != null && !chunks.isEmpty()) {
            from.chunks.removeAll(chunks);
            to.chunks.addAll(chunks);
            to.regions.computeIfAbsent(regionName, k -> new HashSet<>()).addAll(chunks);
            this.fillEnclosedHoles(new HashSet<>(List.of(from.id, to.id)));
            this.changed();
            this.geometryChanged(List.of(from.id, to.id));
            return chunks.size();
         } else {
            return 0;
         }
      }
   }

   public List<Zone> regionOwners(String regionName) {
      return this.zones.values().stream().filter(z -> z.regions.containsKey(regionName)).toList();
   }

   private void normalizeTerritories(Set<String> touched) {
      ArrayDeque<String> queue = new ArrayDeque<>(touched);

      while (!queue.isEmpty()) {
         Zone zone = this.zones.get(queue.poll());
         if (zone != null && zone.chunks.size() > 1) {
            List<Set<Long>> components = ChunkSets.components(zone.chunks);
            if (components.size() > 1) {
               components.sort((a, b) -> Integer.compare(b.size(), a.size()));

               for (int i = 1; i < components.size(); i++) {
                  Set<Long> fragment = components.get(i);
                  zone.chunks.removeAll(fragment);
                  Zone absorber = this.enclosingZone(zone, fragment);
                  if (absorber != null) {
                     absorber.chunks.addAll(fragment);
                     touched.add(absorber.id);
                     queue.add(absorber.id);
                  }
               }

               touched.add(zone.id);
            }
         }
      }
   }

   private Zone enclosingZone(Zone owner, Set<Long> fragment) {
      Zone candidate = null;

      for (long key : fragment) {
         for (long n : ChunkSets.neighbors(key)) {
            if (!fragment.contains(n)) {
               Zone neighborOwner = null;

               for (Zone other : this.zones.values()) {
                  if (other != owner && owner.world != null && owner.world.equals(other.world) && other.chunks.contains(n)) {
                     neighborOwner = other;
                     break;
                  }
               }

               if (neighborOwner == null) {
                  return null;
               }

               if (candidate == null) {
                  candidate = neighborOwner;
               } else if (candidate != neighborOwner) {
                  return null;
               }
            }
         }
      }

      return candidate;
   }

   public Optional<Zone> zone(String id) {
      return Optional.ofNullable(this.zones.get(id));
   }

   public Collection<Zone> zones() {
      return this.zones.values();
   }

   public Optional<Faction> faction(String id) {
      return Optional.ofNullable(this.factions.get(id));
   }

   public Collection<Faction> factions() {
      return this.factions.values();
   }

   public Optional<Zone> zoneByMarker(MarkerRef ref) {
      return this.zones.values().stream().filter(z -> ref.equals(z.marker)).findFirst();
   }

   public List<Zone> coloniesOf(String capitalZoneId) {
      return this.zones.values().stream().filter(z -> capitalZoneId.equals(z.parentZoneId)).collect(Collectors.toList());
   }

   public Optional<Faction> effectiveFaction(Zone zone) {
      Zone anchor = zone.isColony() ? this.zones.get(zone.parentZoneId) : zone;
      return anchor != null && anchor.factionId != null ? this.faction(anchor.factionId) : Optional.empty();
   }

   /**
    * Si una zona puede meterse en cualquier trato: guerras, facciones, colonias, garantías.
    *
    * <p>Una abandonada no. Es decorado en el mapa y nada más, así que se queda fuera de todo lo que
    * suponga que alguien decide por ella.
    */
   public static boolean canDeal(Zone zone) {
      return zone == null || !zone.isAbandoned();
   }

   /** Marca o desmarca una zona como abandonada. Solo lo puede hacer un administrador. */
   public void setAbandoned(Zone zone, boolean abandoned) {
      zone.abandoned = abandoned;
      this.changed();
      this.geometryChanged(List.of(zone.id));
   }

   public boolean canGovern(UUID player, Zone zone) {
      if (zone.isAbandoned()) {
         // Una zona abandonada no tiene quien la mande, ni siquiera quien figure como su líder.
         return false;
      }

      if (zone.leaders.contains(player)) {
         return true;
      } else if (!zone.isColony()) {
         return false;
      } else {
         Zone capital = this.zones.get(zone.parentZoneId);
         return capital != null && capital.leaders.contains(player);
      }
   }

   /** Igual para cualquier organización: una compañía la gobiernan solo sus líderes. */
   public boolean canGovern(UUID player, Organization org) {
      return org instanceof Zone zone ? this.canGovern(player, zone) : org.leaders().contains(player);
   }

   public boolean canManageFaction(UUID player, Faction faction) {
      Zone founder = this.zones.get(faction.founderZoneId);
      return founder != null && founder.leaders.contains(player);
   }

   public List<Zone> zonesLedBy(UUID player) {
      return this.zones.values().stream().filter(z -> z.leaders.contains(player)).collect(Collectors.toList());
   }

   public List<PlayerInvite> invitesFor(UUID player) {
      return this.playerInvites.stream().filter(i -> i.player().equals(player)).collect(Collectors.toList());
   }

   public List<ColonyOffer> colonyOffersFor(String targetZoneId) {
      return this.colonyOffers.stream().filter(o -> o.targetZoneId().equals(targetZoneId)).collect(Collectors.toList());
   }

   public List<FactionInvite> factionInvitesFor(String zoneId) {
      return this.factionInvites.stream().filter(i -> i.zoneId().equals(zoneId)).collect(Collectors.toList());
   }

   /**
    * Funda una zona sin que nadie haya dibujado nada en Dynmap: el marcador se inventa aquí y el
    * polígono lo dibuja {@code DynmapBridge} a partir de los chunks que la zona vaya reclamando.
    * Así fundar una nación es cosa del jugador y no hace falta un admin de por medio.
    */
   public WarState.Registration createZone(String displayName, String world, UUID leader) {
      if (this.zoneByName(displayName).isPresent()) {
         return WarState.Registration.fail(WarState.RegisterResult.NAME_TAKEN);
      }

      String id = this.uniqueId(slugify(displayName));
      return this.registerZone(displayName, world, new MarkerRef(ZONE_MARKER_SET, id), leader);
   }

   /** Conjunto de marcadores donde viven las zonas fundadas por jugadores. */
   public static final String ZONE_MARKER_SET = "warmod";

   private Optional<Zone> zoneByName(String name) {
      String wanted = slugify(name);
      return this.zones.values().stream().filter(z -> slugify(z.displayName).equals(wanted)).findFirst();
   }

   public WarState.Registration registerZone(String displayName, String world, MarkerRef marker, UUID leader) {
      if (this.zoneByMarker(marker).isPresent()) {
         return WarState.Registration.fail(WarState.RegisterResult.MARKER_ALREADY_REGISTERED);
      } else {
         String id = this.uniqueId(slugify(displayName));
         Zone zone = new Zone(id, displayName, world, marker, leader);
         com.warmod.protection.NationGrace.onFounded(zone, System.currentTimeMillis());
         this.zones.put(id, zone);
         this.changed();
         this.labelsChanged(List.of(id));
         return new WarState.Registration(WarState.RegisterResult.OK, zone);
      }
   }

   public List<String> unregisterZone(Zone zone) {
      List<String> freedColonies = new ArrayList<>();

      for (Zone colony : this.coloniesOf(zone.id)) {
         colony.parentZoneId = null;
         freedColonies.add(colony.id);
      }

      if (zone.factionId != null) {
         Faction faction = this.factions.get(zone.factionId);
         if (faction != null) {
            if (faction.founderZoneId.equals(zone.id)) {
               this.disbandFaction(faction);
            } else {
               faction.memberZoneIds.remove(zone.id);
            }
         }
      }

      this.playerInvites.removeIf(i -> i.zoneId().equals(zone.id));
      this.factionInvites.removeIf(i -> i.zoneId().equals(zone.id));
      this.colonyOffers.removeIf(o -> o.capitalZoneId().equals(zone.id) || o.targetZoneId().equals(zone.id));
      this.dropGuaranteesInvolving(zone.id);
      this.zones.remove(zone.id);
      this.changed();
      if (!freedColonies.isEmpty()) {
         this.labelsChanged(freedColonies);
      }

      return freedColonies;
   }

   public void rebindMarker(Zone zone, MarkerRef marker, String world) {
      zone.marker = marker;
      zone.world = world;
      this.changed();
      this.labelsChanged(List.of(zone.id));
   }

   public WarState.InviteResult invitePlayer(Zone zone, UUID player, long now) {
      if (zone.isInhabitant(player)) {
         return WarState.InviteResult.ALREADY_MEMBER;
      } else if (this.companyBook.of(player).isPresent()) {
         // Nación y compañía se excluyen: quien está en una compañía no puede ser de una nación.
         return WarState.InviteResult.IN_COMPANY;
      } else {
         boolean pending = this.playerInvites.stream().anyMatch(i -> i.player().equals(player) && i.zoneId().equals(zone.id));
         if (pending) {
            return WarState.InviteResult.ALREADY_INVITED;
         } else {
            this.playerInvites.add(new PlayerInvite(player, zone.id, now));
            this.changed();
            return WarState.InviteResult.OK;
         }
      }
   }

   public WarState.AcceptInviteResult acceptInvite(UUID player, Zone zone) {
      if (!this.removePlayerInvite(player, zone.id)) {
         return WarState.AcceptInviteResult.NO_INVITE;
      } else if (this.companyBook.of(player).isPresent()) {
         // Se vuelve a mirar al aceptar: entre la invitación y la respuesta ha podido entrar en una compañía.
         this.playerInvites.add(new PlayerInvite(player, zone.id, System.currentTimeMillis()));
         return WarState.AcceptInviteResult.IN_COMPANY;
      } else {
         zone.members.add(player);
         this.changed();
         return WarState.AcceptInviteResult.OK;
      }
   }

   public WarState.AcceptInviteResult declineInvite(UUID player, Zone zone) {
      if (!this.removePlayerInvite(player, zone.id)) {
         return WarState.AcceptInviteResult.NO_INVITE;
      } else {
         this.changed();
         return WarState.AcceptInviteResult.OK;
      }
   }

   private boolean removePlayerInvite(UUID player, String zoneId) {
      return this.playerInvites.removeIf(i -> i.player().equals(player) && i.zoneId().equals(zoneId));
   }

   // --- roles ------------------------------------------------------------------------------------

   /**
    * Crea un rol nuevo al final de la jerarquía. Nace abajo del todo y sin permisos: subirlo y
    * repartirle cosas es una decisión aparte, y así nadie crea sin querer un rol que mande.
    *
    * @return el rol, o vacío si el nombre está repetido o en blanco
    */
   public Optional<NationRole> createRole(Organization zone, String name) {
      zone.ensureBaseRoles();
      String trimmed = name == null ? "" : name.trim();
      if (trimmed.isEmpty() || zone.roles().values().stream().anyMatch(r -> r.displayName.equalsIgnoreCase(trimmed))) {
         return Optional.empty();
      }

      String id = uniqueRoleId(zone, slugify(trimmed));
      int bottom = zone.roles().values().stream().mapToInt(r -> r.rank).max().orElse(1) + 1;
      NationRole role = new NationRole(id, trimmed, "7", bottom, Set.of());
      zone.roles().put(id, role);
      this.packRanks(zone);
      this.changed();
      return Optional.of(role);
   }

   /** Borra un rol. Los de base no se tocan, y quien lo llevara pasa al rol de base. */
   public boolean deleteRole(Organization zone, String roleId) {
      NationRole role = zone.roles().get(roleId);
      if (role == null || role.isBuiltin()) {
         return false;
      }

      zone.roles().remove(roleId);
      zone.memberRoles().values().removeIf(roleId::equals);
      this.packRanks(zone);
      this.changed();
      return true;
   }

   /**
    * Sube o baja un rol un escalón. El líder no se mueve y nadie se le pone por encima, así que el
    * rango 0 queda siempre reservado.
    */
   public boolean moveRole(Organization zone, String roleId, boolean up) {
      NationRole role = zone.roles().get(roleId);
      if (role == null || role.isLeader() || role.isMercenary()) {
         return false;
      }

      List<NationRole> ordered = zone.rolesByRank();
      int index = ordered.indexOf(role);
      int target = up ? index - 1 : index + 1;
      if (target < 1 || target >= ordered.size()) {
         return false;
      }

      NationRole other = ordered.get(target);
      if (other.isLeader() || other.isMercenary()) {
         return false;
      }

      int swap = role.rank;
      role.rank = other.rank;
      other.rank = swap;
      this.packRanks(zone);
      this.changed();
      return true;
   }

   public boolean renameRole(Organization zone, String roleId, String name) {
      NationRole role = zone.roles().get(roleId);
      String trimmed = name == null ? "" : name.trim();
      if (role == null || trimmed.isEmpty()
         || zone.roles().values().stream().anyMatch(r -> r != role && r.displayName.equalsIgnoreCase(trimmed))) {
         return false;
      }

      role.displayName = trimmed;
      this.changed();
      return true;
   }

   public void setRoleColor(Organization zone, String roleId, String color) {
      NationRole role = zone.roles().get(roleId);
      if (role != null && NationRole.COLORS.contains(color)) {
         role.color = color;
         // Elegir uno de los 16 quita el exacto que tuviera.
         role.rgb = null;
         this.changed();
      }
   }

   /** Enciende o apaga un permiso. Al líder no se le tocan: manda por definición. */
   public boolean toggleRolePermission(Organization zone, String roleId, Permission permission) {
      NationRole role = zone.roles().get(roleId);
      if (role == null || role.isLeader()) {
         return false;
      }

      if (!role.permissions.remove(permission.id())) {
         role.permissions.add(permission.id());
      }

      this.changed();
      return true;
   }

   /**
    * Le pone a alguien un rol. El de líder se lleva por la lista de líderes, que es de donde salen
    * los permisos absolutos; el resto van al mapa de roles.
    *
    * @return false si dejaría a la nación sin ningún líder
    */
   public boolean setMemberRole(Organization zone, UUID player, String roleId) {
      zone.ensureBaseRoles();
      NationRole role = zone.roles().get(roleId);
      if (role == null || !zone.isInhabitant(player)) {
         return false;
      }

      // El de mercenario solo lo da y lo quita un contrato: ni se reparte a mano ni se le cambia a nadie.
      if (role.isMercenary() || isMercenary(zone, player)) {
         return false;
      }

      if (role.isLeader()) {
         // Solo hay un líder: darle el rol a otro es cederle el mando.
         LeaderResult result = this.setLeader(zone, player, false);
         return result == LeaderResult.OK || result == LeaderResult.ALREADY_LEADER;
      }

      if (zone.leaders().contains(player)) {
         if (zone.leaders().size() == 1 && !zone.canBeLeaderless()) {
            return false;
         }

         zone.leaders().remove(player);
         zone.members().add(player);
      }

      zone.memberRoles().put(player, roleId);
      this.changed();
      return true;
   }

   /** Deja los rangos seguidos desde 0, para que subir y bajar sea siempre un escalón. */
   private void packRanks(Organization zone) {
      List<NationRole> ordered = new ArrayList<>(zone.rolesByRank());
      // El de mercenario va siempre el último: un rol nuevo nace debajo de todo, pero no debajo de él.
      ordered.sort(java.util.Comparator.comparing(NationRole::isMercenary));
      for (int i = 0; i < ordered.size(); i++) {
         ordered.get(i).rank = i;
      }

      zone.roles().get(NationRole.LEADER_ID).rank = 0;
   }

   private static String uniqueRoleId(Organization zone, String base) {
      String id = base.isEmpty() ? "rol" : base;
      int i = 2;

      while (zone.roles().containsKey(id)) {
         id = base + "_" + i++;
      }

      return id;
   }

   /** ¿Está esta persona en la organización como mercenaria de un contrato? */
   public static boolean isMercenary(Organization org, UUID player) {
      return NationRole.MERCENARY_ID.equals(org.memberRoles().get(player));
   }

   public WarState.KickResult kick(Organization zone, UUID player) {
      if (isMercenary(zone, player)) {
         return WarState.KickResult.MERCENARY;
      }

      if (zone.leaders().contains(player)) {
         return WarState.KickResult.IS_LEADER;
      } else if (!zone.members().remove(player)) {
         return WarState.KickResult.NOT_MEMBER;
      } else {
         this.changed();
         return WarState.KickResult.OK;
      }
   }

   public WarState.LeaveResult leave(Organization zone, UUID player) {
      if (isMercenary(zone, player)) {
         return WarState.LeaveResult.MERCENARY;
      }

      if (zone.leaders().contains(player)) {
         if (zone.leaders().size() == 1 && !zone.canBeLeaderless()) {
            return WarState.LeaveResult.LAST_LEADER;
         } else {
            zone.leaders().remove(player);
            this.changed();
            return WarState.LeaveResult.OK;
         }
      } else if (!zone.members().remove(player)) {
         return WarState.LeaveResult.NOT_MEMBER;
      } else {
         this.changed();
         return WarState.LeaveResult.OK;
      }
   }

   /**
    * Deja a alguien como único líder: quien lo fuera antes pasa a miembro, con el rol por defecto.
    *
    * @param mayJoin si quien no pertenece a la organización entra en ella al recibir el mando
    */
   public WarState.LeaderResult setLeader(Organization org, UUID player, boolean mayJoin) {
      if (isMercenary(org, player)) {
         return WarState.LeaderResult.MERCENARY;
      }

      if (org.leaders().contains(player) && org.leaders().size() == 1) {
         return WarState.LeaderResult.ALREADY_LEADER;
      }

      if (!org.isInhabitant(player) && !mayJoin) {
         return WarState.LeaderResult.NOT_MEMBER;
      }

      for (UUID old : List.copyOf(org.leaders())) {
         if (!old.equals(player)) {
            org.leaders().remove(old);
            org.members().add(old);
         }
      }

      org.members().remove(player);
      org.memberRoles().remove(player);
      org.leaders().add(player);
      this.changed();
      return WarState.LeaderResult.OK;
   }

   /** Deja la organización sin líder: quien lo fuera pasa a miembro. Solo para la administración. */
   public boolean clearLeaders(Organization org) {
      if (org.leaders().isEmpty()) {
         return false;
      }

      org.members().addAll(org.leaders());
      org.leaders().clear();
      this.changed();
      return true;
   }

   public WarState.PromoteResult addLeader(Zone zone, UUID player) {
      if (zone.leaders.contains(player)) {
         return WarState.PromoteResult.ALREADY_LEADER;
      } else if (!zone.members.remove(player)) {
         return WarState.PromoteResult.NOT_MEMBER;
      } else {
         zone.leaders.add(player);
         this.changed();
         return WarState.PromoteResult.OK;
      }
   }

   public WarState.DemoteResult removeLeader(Zone zone, UUID player) {
      if (!zone.leaders.contains(player)) {
         return WarState.DemoteResult.NOT_LEADER;
      } else if (zone.leaders.size() == 1 && !zone.isColony()) {
         return WarState.DemoteResult.LAST_LEADER;
      } else {
         zone.leaders.remove(player);
         zone.members.add(player);
         this.changed();
         return WarState.DemoteResult.OK;
      }
   }

   public List<String> rename(Zone zone, String newName) {
      zone.displayName = newName;
      List<String> affected = new ArrayList<>();
      affected.add(zone.id);
      this.coloniesOf(zone.id).forEach(c -> affected.add(c.id));
      this.changed();
      this.labelsChanged(affected);
      return affected;
   }

   /** @param border y {@code fill} se ignoran si son null, para poder tocar solo uno de los dos. */
   public void setColor(Zone zone, Integer border, Integer fill) {
      // Cambiar solo el borde de una zona que todavía no tiene relleno propio: se le fija antes el
      // color que tenía, o el relleno se iría detrás del borde en lugar de quedarse como estaba.
      if (border != null && fill == null && zone.fillColor == null && zone.color != null) {
         zone.fillColor = zone.color;
      }

      if (border != null) {
         zone.color = border;
      }

      if (fill != null) {
         zone.fillColor = fill;
      }

      this.changed();
      this.colorChanged(zone.id);
   }

   public void setBanner(Zone zone, BannerData banner) {
      zone.banner = banner;
      this.changed();
   }

   public void setFactionBanner(Faction faction, BannerData banner) {
      faction.banner = banner;
      this.changed();
   }

   public void setFactionColor(Faction faction, int color) {
      faction.color = color;
      this.changed();
   }

   public void setCapitalRegion(Zone zone, String region) {
      zone.capitalRegion = region;
      this.changed();
   }

   private WarState.ColonyResult checkAttach(Zone capital, Zone target) {
      if (capital.id.equals(target.id)) {
         return WarState.ColonyResult.SELF;
      } else if (capital.isColony()) {
         return WarState.ColonyResult.CAPITAL_IS_COLONY;
      } else if (target.isColony()) {
         return WarState.ColonyResult.TARGET_IS_COLONY;
      } else if (!this.coloniesOf(target.id).isEmpty()) {
         return WarState.ColonyResult.TARGET_HAS_COLONIES;
      } else {
         return target.factionId != null ? WarState.ColonyResult.TARGET_IN_FACTION : WarState.ColonyResult.OK;
      }
   }

   public WarState.ColonyResult offerColony(Zone capital, Zone target, long now) {
      WarState.ColonyResult check = this.checkAttach(capital, target);
      if (check != WarState.ColonyResult.OK) {
         return check;
      } else {
         boolean pending = this.colonyOffers.stream().anyMatch(o -> o.capitalZoneId().equals(capital.id) && o.targetZoneId().equals(target.id));
         if (pending) {
            return WarState.ColonyResult.ALREADY_OFFERED;
         } else {
            this.colonyOffers.add(new ColonyOffer(capital.id, target.id, now));
            this.changed();
            return WarState.ColonyResult.OK;
         }
      }
   }

   public WarState.ColonyResult acceptColonyOffer(Zone target, Zone capital) {
      boolean existed = this.colonyOffers.stream().anyMatch(o -> o.capitalZoneId().equals(capital.id) && o.targetZoneId().equals(target.id));
      if (!existed) {
         return WarState.ColonyResult.NO_OFFER;
      } else {
         WarState.ColonyResult check = this.checkAttach(capital, target);
         if (check != WarState.ColonyResult.OK) {
            return check;
         } else {
            this.colonyOffers.removeIf(o -> o.targetZoneId().equals(target.id));
            this.attach(capital, target);
            return WarState.ColonyResult.OK;
         }
      }
   }

   public WarState.ColonyResult declineColonyOffer(Zone target, Zone capital) {
      boolean removed = this.colonyOffers.removeIf(o -> o.capitalZoneId().equals(capital.id) && o.targetZoneId().equals(target.id));
      if (!removed) {
         return WarState.ColonyResult.NO_OFFER;
      } else {
         this.changed();
         return WarState.ColonyResult.OK;
      }
   }

   public WarState.ColonyResult forceAttach(Zone capital, Zone target) {
      WarState.ColonyResult check = this.checkAttach(capital, target);
      if (check != WarState.ColonyResult.OK) {
         return check;
      } else {
         this.colonyOffers.removeIf(o -> o.targetZoneId().equals(target.id));
         this.attach(capital, target);
         return WarState.ColonyResult.OK;
      }
   }

   private void attach(Zone capital, Zone target) {
      com.warmod.protection.Protection.inheritFromCapital(capital, target);
      target.parentZoneId = capital.id;
      target.factionId = null;
      this.factionInvites.removeIf(i -> i.zoneId().equals(target.id));
      this.dropGuaranteesInvolving(target.id);
      this.changed();
      this.labelsChanged(List.of(target.id));
   }

   public WarState.DetachResult detachColony(Zone capital, Zone colony) {
      if (!capital.id.equals(colony.parentZoneId)) {
         return WarState.DetachResult.NOT_COLONY_OF;
      } else {
         colony.parentZoneId = null;
         this.changed();
         this.labelsChanged(List.of(colony.id));
         return WarState.DetachResult.OK;
      }
   }

   public WarState.GuaranteeResult guarantee(Zone guarantor, Zone target, long now) {
      if (guarantor.id.equals(target.id)) {
         return WarState.GuaranteeResult.SELF;
      } else if (guarantor.isColony()) {
         return WarState.GuaranteeResult.GUARANTOR_IS_COLONY;
      } else if (target.isColony()) {
         return WarState.GuaranteeResult.TARGET_IS_COLONY;
      } else {
         boolean exists = this.guarantees.stream().anyMatch(g -> g.guarantorZoneId().equals(guarantor.id) && g.protectedZoneId().equals(target.id));
         if (exists) {
            return WarState.GuaranteeResult.ALREADY_GUARANTEED;
         } else {
            this.guarantees.add(new Guarantee(guarantor.id, target.id, now));
            this.changed();
            return WarState.GuaranteeResult.OK;
         }
      }
   }

   public WarState.GuaranteeResult removeGuarantee(Zone guarantor, Zone target) {
      boolean removed = this.guarantees.removeIf(g -> g.guarantorZoneId().equals(guarantor.id) && g.protectedZoneId().equals(target.id));
      if (!removed) {
         return WarState.GuaranteeResult.NOT_GUARANTEED;
      } else {
         this.changed();
         return WarState.GuaranteeResult.OK;
      }
   }

   public List<Zone> guarantorsOf(String zoneId) {
      return this.guarantees
         .stream()
         .filter(g -> g.protectedZoneId().equals(zoneId))
         .flatMap(g -> this.zone(g.guarantorZoneId()).stream())
         .collect(Collectors.toList());
   }

   public List<Zone> guaranteedBy(String zoneId) {
      return this.guarantees
         .stream()
         .filter(g -> g.guarantorZoneId().equals(zoneId))
         .flatMap(g -> this.zone(g.protectedZoneId()).stream())
         .collect(Collectors.toList());
   }

   private void dropGuaranteesInvolving(String zoneId) {
      this.guarantees.removeIf(g -> g.guarantorZoneId().equals(zoneId) || g.protectedZoneId().equals(zoneId));
      this.factionGuarantees.removeIf(g -> g.protectedZoneId().equals(zoneId));
   }

   public WarState.GuaranteeResult factionGuarantee(Faction guarantor, Zone target, long now) {
      if (target.isColony()) {
         return WarState.GuaranteeResult.TARGET_IS_COLONY;
      } else if (this.effectiveFaction(target).map(f -> f.id.equals(guarantor.id)).orElse(false)) {
         return WarState.GuaranteeResult.TARGET_IN_SAME_FACTION;
      } else {
         boolean exists = this.factionGuarantees.stream().anyMatch(g -> g.factionId().equals(guarantor.id) && g.protectedZoneId().equals(target.id));
         if (exists) {
            return WarState.GuaranteeResult.ALREADY_GUARANTEED;
         } else {
            this.factionGuarantees.add(new FactionGuarantee(guarantor.id, target.id, now));
            this.changed();
            return WarState.GuaranteeResult.OK;
         }
      }
   }

   public WarState.GuaranteeResult removeFactionGuarantee(Faction guarantor, Zone target) {
      boolean removed = this.factionGuarantees.removeIf(g -> g.factionId().equals(guarantor.id) && g.protectedZoneId().equals(target.id));
      if (!removed) {
         return WarState.GuaranteeResult.NOT_GUARANTEED;
      } else {
         this.changed();
         return WarState.GuaranteeResult.OK;
      }
   }

   public List<Faction> factionGuarantorsOf(String zoneId) {
      return this.factionGuarantees
         .stream()
         .filter(g -> g.protectedZoneId().equals(zoneId))
         .flatMap(g -> this.faction(g.factionId()).stream())
         .collect(Collectors.toList());
   }

   public List<Zone> guaranteedByFaction(String factionId) {
      return this.factionGuarantees
         .stream()
         .filter(g -> g.factionId().equals(factionId))
         .flatMap(g -> this.zone(g.protectedZoneId()).stream())
         .collect(Collectors.toList());
   }

   public WarState.FactionCreation createFaction(String displayName, Zone founderZone) {
      if (founderZone.isAbandoned()) {
         return WarState.FactionCreation.fail(WarState.FactionCreateResult.ZONE_IS_ABANDONED);
      } else if (founderZone.isColony()) {
         return WarState.FactionCreation.fail(WarState.FactionCreateResult.ZONE_IS_COLONY);
      } else if (founderZone.factionId != null) {
         return WarState.FactionCreation.fail(WarState.FactionCreateResult.ZONE_IN_FACTION);
      } else {
         String id = slugify(displayName);
         if (this.factions.containsKey(id)) {
            return WarState.FactionCreation.fail(WarState.FactionCreateResult.NAME_TAKEN);
         } else {
            Faction faction = new Faction(id, displayName, founderZone.id);
            this.factions.put(id, faction);
            founderZone.factionId = id;
            this.changed();
            return new WarState.FactionCreation(WarState.FactionCreateResult.OK, faction);
         }
      }
   }

   public WarState.FactionInviteResult inviteToFaction(Faction faction, Zone target, long now) {
      if (target.isAbandoned()) {
         return WarState.FactionInviteResult.TARGET_IS_ABANDONED;
      } else if (target.isColony()) {
         return WarState.FactionInviteResult.TARGET_IS_COLONY;
      } else if (target.factionId != null) {
         return WarState.FactionInviteResult.TARGET_IN_FACTION;
      } else {
         boolean pending = this.factionInvites.stream().anyMatch(i -> i.zoneId().equals(target.id) && i.factionId().equals(faction.id));
         if (pending) {
            return WarState.FactionInviteResult.ALREADY_INVITED;
         } else {
            this.factionInvites.add(new FactionInvite(target.id, faction.id, now));
            this.changed();
            return WarState.FactionInviteResult.OK;
         }
      }
   }

   public WarState.FactionJoinResult joinFaction(Zone zone, Faction faction) {
      boolean existed = this.factionInvites.stream().anyMatch(i -> i.zoneId().equals(zone.id) && i.factionId().equals(faction.id));
      if (!existed) {
         return WarState.FactionJoinResult.NO_INVITE;
      } else if (zone.isAbandoned()) {
         return WarState.FactionJoinResult.ZONE_IS_ABANDONED;
      } else if (zone.isColony()) {
         return WarState.FactionJoinResult.ZONE_IS_COLONY;
      } else if (zone.factionId != null) {
         return WarState.FactionJoinResult.ZONE_IN_FACTION;
      } else {
         this.factionInvites.removeIf(i -> i.zoneId().equals(zone.id));
         faction.memberZoneIds.add(zone.id);
         zone.factionId = faction.id;
         this.factionGuarantees.removeIf(g -> g.factionId().equals(faction.id) && g.protectedZoneId().equals(zone.id));

         for (War war : this.wars) {
            if (faction.id.equals(war.attackerFactionId) || faction.id.equals(war.defenderFactionId)) {
               this.addWarParticipant(war, zone.displayName);
               this.logWarEvent(war, Msg.raw("warmod.war.history.event.joined_war", zone.displayName, faction.displayName));
            }
         }

         this.changed();
         return WarState.FactionJoinResult.OK;
      }
   }

   public WarState.FactionJoinResult declineFactionInvite(Zone zone, Faction faction) {
      boolean removed = this.factionInvites.removeIf(i -> i.zoneId().equals(zone.id) && i.factionId().equals(faction.id));
      if (!removed) {
         return WarState.FactionJoinResult.NO_INVITE;
      } else {
         this.changed();
         return WarState.FactionJoinResult.OK;
      }
   }

   public WarState.FactionLeaveResult leaveFaction(Zone zone) {
      if (zone.factionId == null) {
         return WarState.FactionLeaveResult.NOT_IN_FACTION;
      } else {
         Faction faction = this.factions.get(zone.factionId);
         if (faction != null) {
            if (faction.founderZoneId.equals(zone.id)) {
               return WarState.FactionLeaveResult.IS_FOUNDER;
            }

            faction.memberZoneIds.remove(zone.id);
         }

         zone.factionId = null;
         this.changed();
         return WarState.FactionLeaveResult.OK;
      }
   }

   public WarState.FactionKickResult kickFromFaction(Faction faction, Zone zone) {
      if (faction.founderZoneId.equals(zone.id)) {
         return WarState.FactionKickResult.IS_FOUNDER;
      } else if (!faction.memberZoneIds.remove(zone.id)) {
         return WarState.FactionKickResult.NOT_MEMBER;
      } else {
         zone.factionId = null;
         this.changed();
         return WarState.FactionKickResult.OK;
      }
   }

   public WarState.FactionTransferResult transferFaction(Faction faction, Zone newFounder) {
      if (faction.founderZoneId.equals(newFounder.id)) {
         return WarState.FactionTransferResult.ALREADY_FOUNDER;
      } else if (!faction.memberZoneIds.contains(newFounder.id)) {
         return WarState.FactionTransferResult.NOT_MEMBER;
      } else {
         faction.founderZoneId = newFounder.id;
         this.changed();
         return WarState.FactionTransferResult.OK;
      }
   }

   public void disbandFaction(Faction faction) {
      for (String zoneId : faction.memberZoneIds) {
         Zone member = this.zones.get(zoneId);
         if (member != null) {
            member.factionId = null;
         }
      }

      this.factionInvites.removeIf(i -> i.factionId().equals(faction.id));
      this.factionGuarantees.removeIf(g -> g.factionId().equals(faction.id));
      this.factions.remove(faction.id);
      this.changed();
   }

   public void loadFrom(
      Collection<Zone> loadedZones,
      Collection<Faction> loadedFactions,
      Collection<PlayerInvite> loadedPlayerInvites,
      Collection<FactionInvite> loadedFactionInvites,
      Collection<ColonyOffer> loadedColonyOffers,
      Collection<Guarantee> loadedGuarantees,
      Collection<FactionGuarantee> loadedFactionGuarantees,
      Collection<War> loadedWars
   ) {
      this.zones.clear();
      this.factions.clear();
      this.playerInvites.clear();
      this.factionInvites.clear();
      this.colonyOffers.clear();
      this.guarantees.clear();
      this.factionGuarantees.clear();
      this.wars.clear();

      for (Zone z : loadedZones) {
         z.normalize();
         this.zones.put(z.id, z);
      }

      for (Faction f : loadedFactions) {
         f.normalize();
         this.factions.put(f.id, f);
      }

      this.playerInvites.addAll(loadedPlayerInvites);
      this.factionInvites.addAll(loadedFactionInvites);
      this.colonyOffers.addAll(loadedColonyOffers);
      this.guarantees.addAll(loadedGuarantees);
      this.factionGuarantees.addAll(loadedFactionGuarantees);

      for (War w : loadedWars) {
         w.normalize();
         this.wars.add(w);
      }

      this.absorbEnclosedLandOnLoad();
   }

   /**
    * El relleno de huecos solo se dispara al mutar la geometría, así que las zonas y regiones que ya
    * estaban guardadas conservarían sus huecos pese a salir rodeadas (y por tanto rellenas) en
    * Dynmap. Se pasa una vez al cargar para ponerlas al día. Se hace con todo ya cargado porque el
    * relleno respeta el territorio de las demás zonas y las conquistas pendientes.
    */
   private void absorbEnclosedLandOnLoad() {
      int absorbed = 0;

      for (Zone zone : this.zones.values()) {
         Set<Long> holes = this.enclosedHoles(zone);
         if (!holes.isEmpty()) {
            zone.chunks.addAll(holes);
            absorbed += holes.size();
         }
      }

      for (Zone zone : this.zones.values()) {
         int before = zone.regions.values().stream().mapToInt(Set::size).sum();
         this.pruneRegions(zone);
         absorbed += Math.max(0, zone.regions.values().stream().mapToInt(Set::size).sum() - before);
      }

      if (absorbed > 0) {
         LOGGER.info("Absorbed {} enclosed chunks into the zones and regions that already surrounded them", absorbed);
      }
   }

   public List<PlayerInvite> playerInvites() {
      return this.playerInvites;
   }

   public List<FactionInvite> factionInvites() {
      return this.factionInvites;
   }

   public List<ColonyOffer> colonyOffers() {
      return this.colonyOffers;
   }

   public List<Guarantee> guarantees() {
      return this.guarantees;
   }

   public List<FactionGuarantee> factionGuarantees() {
      return this.factionGuarantees;
   }

   static String slugify(String name) {
      String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("(^_+|_+$)", "");
      return slug.isEmpty() ? "zone" : slug;
   }

   private String uniqueId(String base) {
      if (!this.zones.containsKey(base)) {
         return base;
      } else {
         int i = 2;

         while (this.zones.containsKey(base + "_" + i)) {
            i++;
         }

         return base + "_" + i;
      }
   }

   public Optional<Zone> resolveZone(String idOrName) {
      Zone byId = this.zones.get(idOrName.toLowerCase(Locale.ROOT));
      return byId != null ? Optional.of(byId) : this.zones.values().stream().filter(z -> z.displayName.equalsIgnoreCase(idOrName)).findFirst();
   }

   public Optional<Faction> resolveFaction(String idOrName) {
      Faction byId = this.factions.get(idOrName.toLowerCase(Locale.ROOT));
      return byId != null ? Optional.of(byId) : this.factions.values().stream().filter(f -> f.displayName.equalsIgnoreCase(idOrName)).findFirst();
   }

   public List<Zone> zonesOf(UUID player) {
      return this.zones.values().stream().filter(z -> z.isInhabitant(player)).collect(Collectors.toList());
   }

   @Override
   public String toString() {
      return "WarState{zones=" + this.zones.size() + ", factions=" + this.factions.size() + "}";
   }

   public static enum AcceptInviteResult {
      OK,
      NO_INVITE,
      IN_COMPANY;
   }

   /**
    * @param applied  chunks reclamados
    * @param taken    descartados por pertenecer ya a otra zona
    * @param detached descartados por no tocar el territorio de la zona
    */
   public record ChunkClaimReport(int applied, int taken, int detached) {
   }

   public static enum ColonyResult {
      OK,
      SELF,
      CAPITAL_IS_COLONY,
      TARGET_IS_COLONY,
      TARGET_HAS_COLONIES,
      TARGET_IN_FACTION,
      ALREADY_OFFERED,
      NO_OFFER;
   }

   public static enum DemoteResult {
      OK,
      NOT_LEADER,
      LAST_LEADER;
   }

   public static enum DetachResult {
      OK,
      NOT_COLONY_OF;
   }

   public static enum FactionCreateResult {
      ZONE_IS_ABANDONED,
      OK,
      ZONE_IS_COLONY,
      ZONE_IN_FACTION,
      NAME_TAKEN;
   }

   public record FactionCreation(WarState.FactionCreateResult result, Faction faction) {
      static WarState.FactionCreation fail(WarState.FactionCreateResult r) {
         return new WarState.FactionCreation(r, null);
      }
   }

   public static enum FactionInviteResult {
      TARGET_IS_ABANDONED,
      OK,
      TARGET_IS_COLONY,
      TARGET_IN_FACTION,
      ALREADY_INVITED;
   }

   public static enum FactionJoinResult {
      ZONE_IS_ABANDONED,
      OK,
      NO_INVITE,
      ZONE_IS_COLONY,
      ZONE_IN_FACTION;
   }

   public static enum FactionKickResult {
      OK,
      NOT_MEMBER,
      IS_FOUNDER;
   }

   public static enum FactionLeaveResult {
      OK,
      NOT_IN_FACTION,
      IS_FOUNDER;
   }

   public static enum FactionTransferResult {
      OK,
      NOT_MEMBER,
      ALREADY_FOUNDER;
   }

   public static enum GuaranteeResult {
      OK,
      SELF,
      GUARANTOR_IS_COLONY,
      TARGET_IS_COLONY,
      ALREADY_GUARANTEED,
      NOT_GUARANTEED,
      TARGET_IN_SAME_FACTION;
   }

   public static enum InviteResult {
      OK,
      ALREADY_MEMBER,
      ALREADY_INVITED,
      IN_COMPANY;
   }

   public static enum KickResult {
      OK,
      NOT_MEMBER,
      IS_LEADER,
      MERCENARY;
   }

   public static enum LeaveResult {
      OK,
      NOT_MEMBER,
      LAST_LEADER,
      MERCENARY;
   }

   public static enum LeaderResult {
      OK,
      ALREADY_LEADER,
      NOT_MEMBER,
      MERCENARY;
   }

   public static enum PromoteResult {
      OK,
      NOT_MEMBER,
      ALREADY_LEADER;
   }

   public static enum RegionResult {
      OK,
      NOT_ZONE_CHUNK;
   }

   public static enum WarRenameResult {
      OK,
      NOT_FOUND,
      INVALID_NAME,
      ID_TAKEN,
      IN_BATTLE;
   }

   public static enum RegionRenameResult {
      OK,
      NOT_FOUND,
      NAME_TAKEN,
      INVALID_NAME,
      IN_BATTLE;
   }

   public static enum RegisterResult {
      NAME_TAKEN,
      OK,
      MARKER_ALREADY_REGISTERED;
   }

   public record Registration(WarState.RegisterResult result, Zone zone) {
      static WarState.Registration fail(WarState.RegisterResult r) {
         return new WarState.Registration(r, null);
      }
   }

   public static enum WarDeclareResult {
      SIDE_IS_ABANDONED,
      OK,
      JOINED_EXISTING,
      SAME_SIDE,
      ALREADY_AT_WAR,
      SIDE_IS_COLONY,
      NOT_OWN_CAPITAL,
      NO_CAPITAL,
      IN_GRACE;
   }

   public static enum WarJoinResult {
      SIDE_IS_ABANDONED,
      OK,
      ALREADY_IN_WAR,
      SIDE_IS_COLONY,
      IN_GRACE;
   }
}
