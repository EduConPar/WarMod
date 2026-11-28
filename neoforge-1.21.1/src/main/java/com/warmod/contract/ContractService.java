package com.warmod.contract;

import com.warmod.WarMod;
import com.warmod.company.StackCodec;
import com.warmod.domain.Company;
import com.warmod.domain.CompanyPermission;
import com.warmod.domain.Contract;
import com.warmod.domain.ItemAmount;
import com.warmod.domain.Ledger;
import com.warmod.domain.NationPermission;
import com.warmod.domain.NationRole;
import com.warmod.domain.War;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.mail.MailAddress;
import com.warmod.mail.MailService;
import com.warmod.protection.Protection;
import com.warmod.state.ContractBook;
import com.warmod.state.WarState;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Los contratos en el juego: quién actúa por cada parte, los objetos que salen y entran de los
 * inventarios, los avisos por correo y lo que un contrato cambia en las guerras.
 *
 * <p>Cada paso de la negociación deja un mensaje en el hilo de correo entre la nación y la compañía, así
 * que la historia del trato queda junto a lo que se hayan dicho.
 *
 * <p>Qué cambia en las guerras:
 * <ul>
 *    <li>Un contrato de batalla hace pelear a la compañía en el bando de su nación en la siguiente batalla
 *    de esa guerra, y solo en esa guerra ({@link #fightsFor}).</li>
 *    <li>Una permanencia mete a la gente de la compañía en la nación con el rol de mercenario. Desde ahí,
 *    fronteras, protección y batallas los tratan como a los suyos sin tocar nada más.</li>
 * </ul>
 */
public final class ContractService {
   private static final long DAY = 24L * 60L * 60L * 1000L;
   private static volatile ContractService instance;

   private final WarState state;

   private ContractService(WarState state) {
      this.state = state;
   }

   public static ContractService init(WarState state) {
      instance = new ContractService(state);
      return instance;
   }

   public static ContractService get() {
      return instance;
   }

   private ContractBook book() {
      return this.state.contracts();
   }

   // --- objetos ----------------------------------------------------------------------------------

   /** La clave de un objeto: su pila de una unidad, con todos sus componentes. */
   public static String keyOf(ItemStack stack, HolderLookup.Provider registries) {
      return StackCodec.encode(stack.copyWithCount(1), registries);
   }

   public static List<ItemAmount> amountsOf(List<ItemStack> stacks, HolderLookup.Provider registries) {
      List<ItemAmount> out = new ArrayList<>();
      for (ItemStack stack : stacks) {
         if (!stack.isEmpty()) {
            out.add(new ItemAmount(keyOf(stack, registries), stack.getCount()));
         }
      }

      return Ledger.merge(out);
   }

   /** Una unidad del objeto, para enseñarlo o para repartirlo en pilas. */
   public static ItemStack sample(ItemAmount amount, HolderLookup.Provider registries) {
      return StackCodec.decode(amount.item, registries);
   }

   /** «32× Diamante, 4× Lingote de hierro», o «nada». */
   public static String describe(List<ItemAmount> amounts, HolderLookup.Provider registries) {
      if (amounts.isEmpty()) {
         return Msg.raw("warmod.contract.nothing");
      }

      return amounts.stream()
         .map(a -> a.count + "× " + sample(a, registries).getHoverName().getString())
         .collect(Collectors.joining(", "));
   }

   /** ¿Lleva el jugador encima todo eso? Cuenta el inventario principal y la mano secundaria, no la armadura. */
   public static boolean inventoryCovers(ServerPlayer player, List<ItemAmount> need) {
      return Ledger.covers(inventoryAmounts(player), need);
   }

   private static List<ItemAmount> inventoryAmounts(ServerPlayer player) {
      Inventory inventory = player.getInventory();
      List<ItemStack> stacks = new ArrayList<>(inventory.items);
      stacks.addAll(inventory.offhand);
      return amountsOf(stacks, player.registryAccess());
   }

   /** Saca eso del inventario. Solo después de comprobar que lo lleva. */
   public static void takeFromInventory(ServerPlayer player, List<ItemAmount> need) {
      List<ItemAmount> left = Ledger.merge(need);
      Inventory inventory = player.getInventory();
      List<ItemStack> slots = new ArrayList<>(inventory.items);
      slots.addAll(inventory.offhand);
      for (ItemStack stack : slots) {
         if (stack.isEmpty()) {
            continue;
         }

         String key = keyOf(stack, player.registryAccess());
         for (ItemAmount wanted : left) {
            if (wanted.count > 0 && wanted.item.equals(key)) {
               int taken = Math.min(wanted.count, stack.getCount());
               stack.shrink(taken);
               wanted.count -= taken;
            }
         }
      }

      inventory.setChanged();
      player.containerMenu.broadcastChanges();
   }

   /**
    * Da al jugador hasta {@code count} unidades, en pilas. Lo que no quepa se queda sin dar.
    *
    * @return cuántas se dieron
    */
   public static int give(ServerPlayer player, ItemAmount amount, int count) {
      ItemStack sample = sample(amount, player.registryAccess());
      if (sample.isEmpty()) {
         return 0;
      }

      int given = 0;
      while (given < count) {
         int batch = Math.min(sample.getMaxStackSize(), count - given);
         ItemStack stack = sample.copyWithCount(batch);
         player.getInventory().add(stack);
         given += batch - stack.getCount();
         if (!stack.isEmpty()) {
            break;
         }
      }

      player.containerMenu.broadcastChanges();
      return given;
   }

   // --- partes -----------------------------------------------------------------------------------

   /** En nombre de qué parte puede actuar este jugador en el contrato, si puede. */
   public Optional<Contract.Side> sideOf(UUID player, Contract contract) {
      Optional<Company> company = this.state.companies().byId(contract.companyId);
      if (company.isPresent() && Protection.hasPermission(this.state, company.get(), player, CompanyPermission.CONTRACTS.id())) {
         return Optional.of(Contract.Side.COMPANY);
      }

      Optional<Zone> nation = this.state.zone(contract.nationId);
      if (nation.isPresent() && !WarState.isMercenary(nation.get(), player)
         && Protection.hasPermission(this.state, nation.get(), player, NationPermission.CONTRACTS)) {
         return Optional.of(Contract.Side.NATION);
      }

      return Optional.empty();
   }

   public boolean canContractFor(UUID player, Zone nation) {
      return !WarState.isMercenary(nation, player) && Protection.hasPermission(this.state, nation, player, NationPermission.CONTRACTS);
   }

   public boolean canContractFor(UUID player, Company company) {
      return Protection.hasPermission(this.state, company, player, CompanyPermission.CONTRACTS.id());
   }

   public String nationName(Contract contract) {
      return this.state.zone(contract.nationId).map(z -> z.displayName).orElse(contract.nationId);
   }

   public String companyName(Contract contract) {
      return this.state.companies().byId(contract.companyId).map(c -> c.displayName).orElse(contract.companyId);
   }

   // --- guerras ----------------------------------------------------------------------------------

   /** Las guerras en las que está metida la nación, que son las que puede nombrar un contrato de batalla. */
   public List<War> warsOf(Zone nation) {
      return this.state.wars().stream().filter(w -> !w.practice && this.state.sideOfZone(w, nation) != null).toList();
   }

   /** «Castilla contra Aragón». */
   public String warLabel(War war) {
      return Msg.raw("warmod.contract.war_label", this.participantName(war.attackerZoneId, war.attackerFactionId),
         this.participantName(war.defenderZoneId, war.defenderFactionId));
   }

   public String warLabel(String warId) {
      return warId == null ? "-" : this.state.war(warId).map(this::warLabel).orElse(Msg.raw("warmod.contract.war_over"));
   }

   private String participantName(String zoneId, String factionId) {
      if (factionId != null) {
         return this.state.faction(factionId).map(f -> f.displayName).orElse(factionId);
      }

      return zoneId == null ? "?" : this.state.zone(zoneId).map(z -> z.displayName).orElse(zoneId);
   }

   private boolean warValid(Contract contract) {
      Optional<War> war = this.state.war(contract.terms().warId);
      Optional<Zone> nation = this.state.zone(contract.nationId);
      return war.isPresent() && nation.isPresent() && this.state.sideOfZone(war.get(), nation.get()) != null;
   }

   /**
    * ¿Pondrían estos dos contratos a la compañía en bandos contrarios de alguna guerra? Con uno de
    * batalla se mira su guerra; con una permanencia, todas las de su nación.
    */
   private boolean opposed(Contract a, Contract b) {
      Optional<Zone> nationA = this.state.zone(a.nationId);
      Optional<Zone> nationB = this.state.zone(b.nationId);
      if (nationA.isEmpty() || nationB.isEmpty() || a.nationId.equals(b.nationId)) {
         return false;
      }

      for (War war : this.state.wars()) {
         boolean relevantA = a.terms().type == Contract.Type.PERMANENT || war.id.equals(a.terms().warId);
         boolean relevantB = b.terms().type == Contract.Type.PERMANENT || war.id.equals(b.terms().warId);
         if (!relevantA || !relevantB) {
            continue;
         }

         Boolean sideA = this.state.sideOfZone(war, nationA.get());
         Boolean sideB = this.state.sideOfZone(war, nationB.get());
         if (sideA != null && sideB != null && !sideA.equals(sideB)) {
            return true;
         }
      }

      return false;
   }

   /** Las naciones por las que pelea este jugador en esa guerra gracias a un contrato de batalla. */
   public List<Zone> battleNations(War war, UUID player) {
      Optional<Company> company = this.state.companies().of(player);
      if (company.isEmpty()) {
         return List.of();
      }

      return this.book().battleBindings(company.get().id, war.id).stream()
         .map(c -> this.state.zone(c.nationId))
         .flatMap(Optional::stream)
         .toList();
   }

   /** Las naciones por las que pelea una compañía en esa guerra: las de sus contratos de batalla y la de su permanencia. */
   public List<Zone> employersIn(War war, String companyId) {
      List<Zone> employers = new java.util.ArrayList<>();
      for (Contract contract : this.book().battleBindings(companyId, war.id)) {
         this.state.zone(contract.nationId).ifPresent(employers::add);
      }

      this.book().permanentOf(companyId).flatMap(c -> this.state.zone(c.nationId)).ifPresent(employers::add);
      return employers;
   }

   /** ¿Está la compañía en guerra con esta nación, por pelear a sueldo del bando contrario en alguna guerra? */
   public boolean atWarWith(String companyId, Zone nation) {
      for (War war : this.state.wars()) {
         if (war.practice) {
            continue;
         }

         Boolean theirs = this.state.sideOfZone(war, nation);
         if (theirs == null) {
            continue;
         }

         for (Zone employer : this.employersIn(war, companyId)) {
            Boolean mine = this.state.sideOfZone(war, employer);
            if (mine != null && !mine.equals(theirs)) {
               return true;
            }
         }
      }

      return false;
   }

   /** ¿Pelea este jugador en ese bando de esa guerra por un contrato de batalla? */
   public boolean fightsFor(War war, boolean attacker, UUID player) {
      String front = war.battle != null ? war.battle.front : null;
      for (Zone nation : this.battleNations(war, player)) {
         Boolean side = this.state.sideOfZone(war, nation);
         String participant = this.state.sideOfParticipant(war, nation.id) != null || !nation.isColony() ? nation.id : nation.parentZoneId;
         if (side != null && side == attacker && this.state.inFront(war, participant, attacker, front)) {
            return true;
         }
      }

      return false;
   }

   /** Se acaba de librar una batalla: los contratos que ataban a ella quedan servidos. */
   public void onBattleEnded(MinecraftServer server, War war) {
      if (war.battle == null) {
         return;
      }

      String front = war.battle.front;
      List<Contract> served = this.book().battleEnded(war.id, contract -> this.state.zone(contract.nationId).map(nation -> {
         Boolean side = this.state.sideOfZone(war, nation);
         String participant = this.state.sideOfParticipant(war, nation.id) != null || !nation.isColony() ? nation.id : nation.parentZoneId;
         return side != null && this.state.inFront(war, participant, side, front);
      }).orElse(false), System.currentTimeMillis());
      for (Contract contract : served) {
         this.announce(server, contract, Contract.Side.NATION, Msg.raw("warmod.contract.system"),
            Msg.raw(contract.status == Contract.Status.COMPLETED ? "warmod.contract.mail.battle_done" : "warmod.contract.mail.battle_done_held", contract.id));
      }
   }

   // --- acciones ---------------------------------------------------------------------------------

   /** Primera oferta. La nación con pago retenido deposita el precio desde su inventario. */
   public Optional<Contract> open(ServerPlayer player, Zone nation, Company company, Contract.Offer offer) {
      boolean fromNation = offer.by == Contract.Side.NATION;
      if (fromNation ? !this.canContractFor(player.getUUID(), nation) : !this.canContractFor(player.getUUID(), company)) {
         player.sendSystemMessage(Msg.err("warmod.contract.err.no_permission"));
         return Optional.empty();
      }

      if (!ContractBook.validTerms(offer)) {
         player.sendSystemMessage(Msg.err("warmod.contract.err.terms"));
         return Optional.empty();
      }

      if (offer.type == Contract.Type.BATTLE && this.warsOf(nation).stream().noneMatch(w -> w.id.equals(offer.warId))) {
         player.sendSystemMessage(Msg.err("warmod.contract.err.war"));
         return Optional.empty();
      }

      List<ItemAmount> deposit = null;
      if (fromNation && offer.payment == Contract.Payment.HELD && offer.type != Contract.Type.PERMANENT) {
         if (!inventoryCovers(player, offer.price)) {
            player.sendSystemMessage(Msg.err("warmod.contract.err.carry_price", describe(offer.price, player.registryAccess())));
            return Optional.empty();
         }

         takeFromInventory(player, offer.price);
         deposit = offer.price;
      }

      ContractBook.Result result = this.book().open(nation.id, company.id, offer, deposit, System.currentTimeMillis());
      if (result.outcome() != ContractBook.Outcome.OK) {
         if (deposit != null) {
            deposit.forEach(a -> give(player, a, a.count));
         }

         player.sendSystemMessage(Msg.err("warmod.contract.err.terms"));
         return Optional.empty();
      }

      Contract contract = result.contract();
      this.announce(player.server, contract, offer.by, player.getGameProfile().getName(),
         Msg.raw("warmod.contract.mail.offer", contract.id, this.termsText(contract.terms(), player.registryAccess())));
      return Optional.of(contract);
   }

   public boolean counter(ServerPlayer player, Contract contract, Contract.Offer offer) {
      Optional<Contract.Side> side = this.sideOf(player.getUUID(), contract);
      if (side.isEmpty() || side.get() != contract.turn()) {
         player.sendSystemMessage(Msg.err("warmod.contract.err.not_your_turn"));
         return false;
      }

      offer.by = side.get();
      ContractBook.Outcome outcome = this.book().counter(contract, offer, System.currentTimeMillis());
      if (outcome != ContractBook.Outcome.OK) {
         this.explain(player, outcome, contract);
         return false;
      }

      this.announce(player.server, contract, side.get(), player.getGameProfile().getName(),
         Msg.raw("warmod.contract.mail.counter", contract.id, this.termsText(contract.terms(), player.registryAccess())));
      return true;
   }

   public boolean accept(ServerPlayer player, Contract contract) {
      Optional<Contract.Side> side = this.sideOf(player.getUUID(), contract);
      if (side.isEmpty() || side.get() != contract.turn()) {
         player.sendSystemMessage(Msg.err("warmod.contract.err.not_your_turn"));
         return false;
      }

      // Si acepta la nación, pone al momento lo que le falte al depósito desde su inventario.
      List<ItemAmount> missing = ContractBook.missingToAccept(contract);
      List<ItemAmount> toppedUp = List.of();
      if (!missing.isEmpty() && side.get() == Contract.Side.NATION) {
         if (!inventoryCovers(player, missing)) {
            player.sendSystemMessage(Msg.err("warmod.contract.err.carry_missing", describe(missing, player.registryAccess())));
            return false;
         }

         takeFromInventory(player, missing);
         this.book().deposit(contract, missing);
         toppedUp = missing;
      }

      long now = System.currentTimeMillis();
      ContractBook.Outcome outcome = this.book().accept(contract, side.get(), now, this::warValid, this::opposed);
      if (outcome != ContractBook.Outcome.OK) {
         // Lo recién puesto vuelve a su sitio: la aceptación no ha llegado a hacerse.
         if (!toppedUp.isEmpty()) {
            Ledger.take(contract.escrow, toppedUp);
            toppedUp.forEach(a -> this.giveOrTray(player, ContractBook.nationKey(contract.nationId), a));
            this.state.markChanged();
         }

         this.explain(player, outcome, contract);
         return false;
      }

      if (contract.isPermanentActive()) {
         this.syncMercenaries(contract);
      }

      this.announce(player.server, contract, side.get(), player.getGameProfile().getName(),
         Msg.raw("warmod.contract.mail.accepted", contract.id, this.termsText(contract.terms(), player.registryAccess())));
      return true;
   }

   private void giveOrTray(ServerPlayer player, String trayKey, ItemAmount amount) {
      int given = give(player, amount, amount.count);
      this.book().putBack(trayKey, amount.item, amount.count - given);
   }

   public boolean reject(ServerPlayer player, Contract contract) {
      return this.simple(player, contract, side -> this.book().reject(contract, side, System.currentTimeMillis()), "warmod.contract.mail.rejected");
   }

   public boolean withdraw(ServerPlayer player, Contract contract) {
      return this.simple(player, contract, side -> this.book().withdraw(contract, side, System.currentTimeMillis()), "warmod.contract.mail.withdrawn");
   }

   public boolean release(ServerPlayer player, Contract contract) {
      return this.simple(player, contract, side -> this.book().release(contract, side, System.currentTimeMillis()), "warmod.contract.mail.released");
   }

   public boolean cancelHeld(ServerPlayer player, Contract contract) {
      return this.simple(player, contract, side -> this.book().cancelHeld(contract, side, System.currentTimeMillis()), "warmod.contract.mail.cancelled");
   }

   public boolean terminate(ServerPlayer player, Contract contract) {
      boolean done = this.simple(player, contract, side -> this.book().terminate(contract, System.currentTimeMillis(), "terminado"), "warmod.contract.mail.terminated");
      if (done) {
         this.removeMercenaries(contract);
      }

      return done;
   }

   private boolean simple(ServerPlayer player, Contract contract, java.util.function.Function<Contract.Side, ContractBook.Outcome> action, String mailKey) {
      Optional<Contract.Side> side = this.sideOf(player.getUUID(), contract);
      if (side.isEmpty()) {
         player.sendSystemMessage(Msg.err("warmod.contract.err.no_permission"));
         return false;
      }

      ContractBook.Outcome outcome = action.apply(side.get());
      if (outcome != ContractBook.Outcome.OK) {
         this.explain(player, outcome, contract);
         return false;
      }

      this.announce(player.server, contract, side.get(), player.getGameProfile().getName(), Msg.raw(mailKey, contract.id));
      return true;
   }

   /** La nación pone desde su inventario lo que falta para las condiciones actuales. */
   public boolean depositMissing(ServerPlayer player, Contract contract) {
      Optional<Contract.Side> side = this.sideOf(player.getUUID(), contract);
      if (side.isEmpty() || side.get() != Contract.Side.NATION || contract.status != Contract.Status.NEGOTIATING) {
         player.sendSystemMessage(Msg.err("warmod.contract.err.no_permission"));
         return false;
      }

      List<ItemAmount> missing = ContractBook.missingToAccept(contract);
      if (missing.isEmpty()) {
         player.sendSystemMessage(Msg.info("warmod.contract.nothing_missing"));
         return false;
      }

      return this.depositFromInventory(player, contract, missing);
   }

   /** La nación alimenta una permanencia con tantos periodos más. */
   public boolean fund(ServerPlayer player, Contract contract, int periods) {
      Optional<Contract.Side> side = this.sideOf(player.getUUID(), contract);
      if (side.isEmpty() || side.get() != Contract.Side.NATION || !contract.isPermanentActive()) {
         player.sendSystemMessage(Msg.err("warmod.contract.err.no_permission"));
         return false;
      }

      List<ItemAmount> amount = new ArrayList<>();
      for (ItemAmount a : contract.terms().price) {
         amount.add(new ItemAmount(a.item, a.count * Math.max(1, periods)));
      }

      return this.depositFromInventory(player, contract, amount);
   }

   private boolean depositFromInventory(ServerPlayer player, Contract contract, List<ItemAmount> amount) {
      if (amount.isEmpty()) {
         return false;
      }

      if (!inventoryCovers(player, amount)) {
         player.sendSystemMessage(Msg.err("warmod.contract.err.carry_missing", describe(amount, player.registryAccess())));
         return false;
      }

      takeFromInventory(player, amount);
      ContractBook.Outcome outcome = this.book().deposit(contract, amount);
      if (outcome != ContractBook.Outcome.OK) {
         amount.forEach(a -> this.giveOrTray(player, ContractBook.nationKey(contract.nationId), a));
         this.explain(player, outcome, contract);
         return false;
      }

      player.sendSystemMessage(Msg.ok("warmod.contract.deposited", describe(amount, player.registryAccess()), contract.id));
      return true;
   }

   private void explain(ServerPlayer player, ContractBook.Outcome outcome, Contract contract) {
      String key = "warmod.contract.err." + outcome.name().toLowerCase(Locale.ROOT);
      player.sendSystemMessage(Msg.err(key, contract.id, describe(ContractBook.missingToAccept(contract), player.registryAccess())));
   }

   /** Deja constancia en el hilo de correo entre la nación y la compañía. */
   private void announce(MinecraftServer server, Contract contract, Contract.Side from, String authorName, String text) {
      MailService mail = MailService.get();
      if (mail == null || server == null) {
         return;
      }

      MailAddress nation = MailAddress.nation(contract.nationId);
      MailAddress company = MailAddress.company(contract.companyId);
      if (from == Contract.Side.NATION) {
         mail.post(server, authorName, nation, company, text);
      } else {
         mail.post(server, authorName, company, nation, text);
      }
   }

   /** Las condiciones en una línea, para el correo y los menús. */
   public String termsText(Contract.Offer terms, HolderLookup.Provider registries) {
      String type = Msg.raw("warmod.contract.type." + terms.type.name().toLowerCase(Locale.ROOT));
      StringBuilder out = new StringBuilder(type);
      if (terms.type == Contract.Type.BATTLE) {
         out.append(" (").append(this.warLabel(terms.warId)).append(")");
      }

      if (terms.type == Contract.Type.PERMANENT) {
         out.append(" · ").append(Msg.raw("warmod.contract.every", formatDays(terms.periodDays)));
      } else {
         out.append(" · ").append(Msg.raw("warmod.contract.payment." + terms.payment.name().toLowerCase(Locale.ROOT)));
      }

      out.append(" · ").append(Msg.raw("warmod.contract.price", describe(terms.price, registries)));
      if (terms.note != null && !terms.note.isBlank()) {
         out.append(" · «").append(terms.note).append("»");
      }

      return out.toString();
   }

   public static String formatDays(double days) {
      return days == Math.floor(days) ? String.valueOf((long)days) : String.format(Locale.ROOT, "%.1f", days);
   }

   // --- mercenarios de permanencia ---------------------------------------------------------------

   /** Deja a la gente de la compañía dentro de la nación con el rol de mercenario, y a nadie más. */
   public void syncMercenaries(Contract contract) {
      Optional<Zone> nation = this.state.zone(contract.nationId);
      Optional<Company> company = this.state.companies().byId(contract.companyId);
      if (nation.isEmpty() || company.isEmpty()) {
         return;
      }

      Zone zone = nation.get();
      boolean changed = this.ensureMercenaryRole(zone);
      Set<UUID> crew = company.get().everyone();
      for (UUID member : crew) {
         if (!zone.isInhabitant(member)) {
            zone.members.add(member);
            zone.memberRoles.put(member, NationRole.MERCENARY_ID);
            changed = true;
         }
      }

      for (UUID member : new HashSet<>(zone.members)) {
         if (WarState.isMercenary(zone, member) && !crew.contains(member)) {
            zone.members.remove(member);
            zone.memberRoles.remove(member);
            changed = true;
         }
      }

      if (changed) {
         this.state.markChanged();
      }
   }

   private boolean ensureMercenaryRole(Zone zone) {
      if (zone.roles.containsKey(NationRole.MERCENARY_ID)) {
         return false;
      }

      int bottom = zone.roles.values().stream().mapToInt(r -> r.rank).max().orElse(1) + 1;
      zone.roles.put(NationRole.MERCENARY_ID, NationRole.mercenary(bottom));
      return true;
   }

   /** Saca de la nación a los mercenarios de ese contrato y, si no queda ninguno, el rol. */
   public void removeMercenaries(Contract contract) {
      this.state.zone(contract.nationId).ifPresent(zone -> {
         for (UUID member : new HashSet<>(zone.members)) {
            if (WarState.isMercenary(zone, member)) {
               zone.members.remove(member);
               zone.memberRoles.remove(member);
            }
         }

         zone.roles.remove(NationRole.MERCENARY_ID);
         this.state.markChanged();
      });
   }

   // --- mantenimiento ----------------------------------------------------------------------------

   /** Cada pocos segundos: que la gente de cada permanencia siga cuadrando con su compañía. */
   public void tickFast() {
      for (Contract contract : this.book().activePermanents()) {
         this.syncMercenaries(contract);
      }
   }

   /** Cada minuto: cobros, contratos huérfanos, guerras terminadas y limpieza. */
   public void sweep(MinecraftServer server) {
      long now = System.currentTimeMillis();
      for (Contract contract : this.book().closeOrphans(id -> this.state.zone(id).isPresent(), id -> this.state.companies().byId(id).isPresent(), now)) {
         this.removeMercenaries(contract);
      }

      // Mercenarios que se quedaran en una nación sin permanencia vigente, por ejemplo tras un fallo al guardar.
      for (Zone zone : this.state.zones()) {
         boolean hasPermanent = this.book().activePermanents().stream().anyMatch(c -> c.nationId.equals(zone.id));
         if (!hasPermanent && (zone.roles.containsKey(NationRole.MERCENARY_ID) || zone.memberRoles.containsValue(NationRole.MERCENARY_ID))) {
            Contract ghost = new Contract();
            ghost.nationId = zone.id;
            this.removeMercenaries(ghost);
         }
      }

      this.book().closeWarless(id -> this.state.war(id).isPresent(), now);
      long grace = (long)(Math.max(0.0, WarMod.config.contractGraceDays) * DAY);
      for (Contract contract : List.copyOf(this.book().activePermanents())) {
         ContractBook.Charge charge = this.book().charge(contract, now, grace);
         switch (charge) {
            case PAID -> this.announce(server, contract, Contract.Side.NATION, Msg.raw("warmod.contract.system"),
               Msg.raw("warmod.contract.mail.charged", contract.id, describe(contract.terms().price, server.registryAccess())));
            case GRACE_STARTED -> this.announce(server, contract, Contract.Side.COMPANY, Msg.raw("warmod.contract.system"),
               Msg.raw("warmod.contract.mail.grace", contract.id, formatDays(WarMod.config.contractGraceDays)));
            case ENDED_UNPAID -> {
               this.removeMercenaries(contract);
               this.announce(server, contract, Contract.Side.COMPANY, Msg.raw("warmod.contract.system"),
                  Msg.raw("warmod.contract.mail.unpaid", contract.id));
            }
            default -> {
            }
         }
      }

      this.book().purgeClosed(now, (long)(Math.max(1.0, WarMod.config.contractHistoryDays) * DAY));
   }
}
