package com.warmod.state;

import com.warmod.i18n.Msg;
import com.warmod.domain.Contract;
import com.warmod.domain.ItemAmount;
import com.warmod.domain.Ledger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Los contratos entre naciones y compañías, y las bandejas donde cada una recoge lo que le toca.
 *
 * <p>Aquí están todas las reglas y todas las cuentas; quien llama solo pone los objetos que salen del
 * inventario de un jugador y reparte los que salen de una bandeja. Nada cambia de sitio sin pasar por
 * {@link Ledger}, así que lo que entra en un contrato es exactamente lo que termina saliendo.
 *
 * <p>Las bandejas van por clave de buzón ({@code nacion:castilla}, {@code compania:lobos}): los cobros
 * no pueden ir directos al almacén del nexo porque podría estar lleno, ni al inventario de nadie porque
 * no hay por qué haber nadie conectado.
 */
public final class ContractBook {
   private final WarState state;
   private final Map<String, Contract> contracts = new LinkedHashMap<>();
   private final Map<String, List<ItemAmount>> trays = new LinkedHashMap<>();
   private long nextId = 1;

   ContractBook(WarState state) {
      this.state = state;
   }

   public static String nationKey(String nationId) {
      return "nacion:" + nationId;
   }

   public static String companyKey(String companyId) {
      return "compania:" + companyId;
   }

   public Collection<Contract> all() {
      return this.contracts.values();
   }

   public Optional<Contract> byId(String id) {
      return Optional.ofNullable(this.contracts.get(id));
   }

   public List<Contract> ofNation(String nationId) {
      return this.contracts.values().stream().filter(c -> c.nationId.equals(nationId)).toList();
   }

   public List<Contract> ofCompany(String companyId) {
      return this.contracts.values().stream().filter(c -> c.companyId.equals(companyId)).toList();
   }

   /** Los contratos de batalla que ahora mismo atan a esa compañía en esa guerra. */
   public List<Contract> battleBindings(String companyId, String warId) {
      return this.contracts.values().stream()
         .filter(c -> c.companyId.equals(companyId) && c.bindsBattle() && warId.equals(c.terms().warId))
         .toList();
   }

   public List<Contract> activePermanents() {
      return this.contracts.values().stream().filter(Contract::isPermanentActive).toList();
   }

   public Optional<Contract> permanentOf(String companyId) {
      return this.contracts.values().stream().filter(c -> c.companyId.equals(companyId) && c.isPermanentActive()).findFirst();
   }

   // --- negociación ------------------------------------------------------------------------------

   public static boolean validTerms(Contract.Offer offer) {
      if (offer == null || offer.by == null || offer.type == null || offer.payment == null) {
         return false;
      }

      if (offer.type == Contract.Type.BATTLE && (offer.warId == null || offer.warId.isBlank())) {
         return false;
      }

      return offer.type != Contract.Type.PERMANENT || offer.periodDays > 0.0;
   }

   /**
    * Primera oferta. Si la hace la nación con pago retenido, trae ya el depósito: es lo que la
    * compañía ve respaldado antes de contestar.
    */
   public Result open(String nationId, String companyId, Contract.Offer offer, List<ItemAmount> deposit, long now) {
      if (!validTerms(offer)) {
         return new Result(Outcome.INVALID_TERMS, null);
      }

      Contract contract = new Contract();
      contract.id = "c" + this.nextId++;
      contract.nationId = nationId;
      contract.companyId = companyId;
      contract.createdAt = now;
      Contract.Offer first = offer.copy();
      first.at = now;
      contract.offers.add(first);
      if (deposit != null) {
         Ledger.add(contract.escrow, deposit);
      }

      this.contracts.put(contract.id, contract);
      this.state.markChanged();
      return new Result(Outcome.OK, contract);
   }

   /** Contraoferta: cambia las condiciones y pasa el turno. No deposita nada. */
   public Outcome counter(Contract contract, Contract.Offer offer, long now) {
      Outcome check = this.checkTurn(contract, offer == null ? null : offer.by);
      if (check != Outcome.OK) {
         return check;
      }

      if (!validTerms(offer)) {
         return Outcome.INVALID_TERMS;
      }

      Contract.Offer next = offer.copy();
      next.at = now;
      contract.offers.add(next);
      this.state.markChanged();
      return Outcome.OK;
   }

   public Outcome reject(Contract contract, Contract.Side by, long now) {
      Outcome check = this.checkTurn(contract, by);
      if (check != Outcome.OK) {
         return check;
      }

      this.close(contract, Contract.Status.REJECTED, now, "rechazado");
      this.refundNation(contract);
      this.state.markChanged();
      return Outcome.OK;
   }

   /** Quien hizo la última oferta la retira antes de que le contesten. */
   public Outcome withdraw(Contract contract, Contract.Side by, long now) {
      if (contract.status != Contract.Status.NEGOTIATING) {
         return Outcome.NOT_NEGOTIATING;
      }

      if (contract.terms().by != by) {
         return Outcome.NOT_YOUR_TURN;
      }

      this.close(contract, Contract.Status.CANCELLED, now, "retirado");
      this.refundNation(contract);
      this.state.markChanged();
      return Outcome.OK;
   }

   /** La nación añade material al contrato: para cubrir un precio o para alimentar una permanencia. */
   public Outcome deposit(Contract contract, List<ItemAmount> amounts) {
      if (contract.status != Contract.Status.NEGOTIATING && !contract.isPermanentActive()) {
         return Outcome.NOT_ACTIVE;
      }

      Ledger.add(contract.escrow, amounts);
      this.state.markChanged();
      return Outcome.OK;
   }

   /** Lo que le falta al depósito para poder aceptar las condiciones actuales. */
   public static List<ItemAmount> missingToAccept(Contract contract) {
      return Ledger.missing(contract.escrow, contract.terms().price);
   }

   /**
    * Acepta las condiciones vigentes y reparte el depósito según ellas.
    *
    * @param warValid  si la guerra de un contrato de batalla sigue en pie con la nación dentro
    * @param opposed   si dos contratos pondrían a la compañía en bandos contrarios
    */
   public Outcome accept(Contract contract, Contract.Side by, long now, Predicate<Contract> warValid, BiPredicate<Contract, Contract> opposed) {
      Outcome check = this.checkTurn(contract, by);
      if (check != Outcome.OK) {
         return check;
      }

      Contract.Offer terms = contract.terms();
      if (terms.type != Contract.Type.ERRAND) {
         for (Contract other : this.ofCompany(contract.companyId)) {
            if (other == contract || other.status != Contract.Status.ACTIVE) {
               continue;
            }

            if (other.isPermanentActive()) {
               // Una permanencia ata a la compañía a su nación: con esa, como mucho algún encargo o
               // batalla de más; con otra, nada que la pueda meter en una guerra.
               if (!other.nationId.equals(contract.nationId)) {
                  return Outcome.BUSY_PERMANENT;
               }

               if (terms.type == Contract.Type.PERMANENT) {
                  return Outcome.ALREADY_PERMANENT;
               }
            } else if (other.bindsBattle() && opposed.test(contract, other)) {
               return Outcome.OPPOSED;
            }
         }
      }

      if (terms.type == Contract.Type.BATTLE && !warValid.test(contract)) {
         return Outcome.WAR_GONE;
      }

      if (!missingToAccept(contract).isEmpty()) {
         return Outcome.UNFUNDED;
      }

      this.settle(contract);
      contract.status = Contract.Status.ACTIVE;
      contract.acceptedAt = now;
      if (terms.type == Contract.Type.PERMANENT) {
         contract.nextChargeAt = now + periodMillis(terms);
      } else if (terms.type == Contract.Type.ERRAND && terms.payment == Contract.Payment.UPFRONT) {
         this.close(contract, Contract.Status.COMPLETED, now, "pagado");
      }

      this.state.markChanged();
      return Outcome.OK;
   }

   /** Reparte el depósito al aceptar. Da por hecho que cubre el precio. */
   private void settle(Contract contract) {
      Contract.Offer terms = contract.terms();
      String company = companyKey(contract.companyId);
      if (terms.type == Contract.Type.PERMANENT) {
         // El primer periodo se cobra al firmar; lo demás queda como fondo para los siguientes.
         this.addToTray(company, Ledger.take(contract.escrow, terms.price));
         return;
      }

      List<ItemAmount> surplus = Ledger.surplus(contract.escrow, terms.price);
      Ledger.take(contract.escrow, surplus);
      this.addToTray(nationKey(contract.nationId), surplus);
      if (terms.payment == Contract.Payment.UPFRONT) {
         this.addToTray(company, Ledger.drain(contract.escrow));
      }
   }

   private Outcome checkTurn(Contract contract, Contract.Side by) {
      if (contract.status != Contract.Status.NEGOTIATING) {
         return Outcome.NOT_NEGOTIATING;
      }

      return by == contract.turn() ? Outcome.OK : Outcome.NOT_YOUR_TURN;
   }

   // --- contratos en marcha ----------------------------------------------------------------------

   /** La nación da por bueno el servicio: lo retenido pasa a la compañía. */
   public Outcome release(Contract contract, Contract.Side by, long now) {
      if (by != Contract.Side.NATION) {
         return Outcome.ONLY_EMPLOYER;
      }

      if (!contract.awaitsRelease()) {
         return Outcome.NOT_HELD;
      }

      this.addToTray(companyKey(contract.companyId), Ledger.drain(contract.escrow));
      this.close(contract, Contract.Status.COMPLETED, now, "liberado");
      this.state.markChanged();
      return Outcome.OK;
   }

   /** La nación cancela el pago retenido y recupera lo depositado. */
   public Outcome cancelHeld(Contract contract, Contract.Side by, long now) {
      if (by != Contract.Side.NATION) {
         return Outcome.ONLY_EMPLOYER;
      }

      if (!contract.awaitsRelease()) {
         return Outcome.NOT_HELD;
      }

      this.close(contract, Contract.Status.CANCELLED, now, Msg.raw("warmod.ui.contract_book.1"));
      this.refundNation(contract);
      this.state.markChanged();
      return Outcome.OK;
   }

   /** Cualquiera de las dos partes termina una permanencia. Los fondos que queden vuelven a la nación. */
   public Outcome terminate(Contract contract, long now, String reason) {
      if (!contract.isPermanentActive()) {
         return Outcome.NOT_ACTIVE;
      }

      this.close(contract, Contract.Status.ENDED, now, reason);
      this.refundNation(contract);
      this.state.markChanged();
      return Outcome.OK;
   }

   /**
    * Cobra lo que toque de una permanencia. Sin fondos empieza una espera; si al acabarla sigue sin
    * haberlos, el contrato termina.
    */
   public Charge charge(Contract contract, long now, long graceMillis) {
      if (!contract.isPermanentActive() || now < contract.nextChargeAt) {
         return Charge.NOT_DUE;
      }

      Contract.Offer terms = contract.terms();
      List<ItemAmount> paid = Ledger.take(contract.escrow, terms.price);
      if (paid != null) {
         this.addToTray(companyKey(contract.companyId), paid);
         contract.nextChargeAt += periodMillis(terms);
         contract.graceUntil = 0L;
         this.state.markChanged();
         return Charge.PAID;
      }

      if (contract.graceUntil == 0L) {
         contract.graceUntil = now + graceMillis;
         this.state.markChanged();
         return Charge.GRACE_STARTED;
      }

      if (now < contract.graceUntil) {
         return Charge.IN_GRACE;
      }

      this.terminate(contract, now, Msg.raw("warmod.ui.contract_book.2"));
      return Charge.ENDED_UNPAID;
   }

   /**
    * Se ha librado una batalla de esa guerra. Los contratos cuya nación peleaba en ella quedan
    * servidos; los pagados por adelantado, cerrados.
    */
   public List<Contract> battleEnded(String warId, Predicate<Contract> nationFought, long now) {
      List<Contract> served = new ArrayList<>();
      for (Contract contract : this.contracts.values()) {
         if (contract.bindsBattle() && warId.equals(contract.terms().warId) && nationFought.test(contract)) {
            contract.battleServed = true;
            if (contract.terms().payment == Contract.Payment.UPFRONT) {
               this.close(contract, Contract.Status.COMPLETED, now, Msg.raw("warmod.ui.contract_book.3"));
            }

            served.add(contract);
         }
      }

      if (!served.isEmpty()) {
         this.state.markChanged();
      }

      return served;
   }

   /** Un contrato de batalla por adelantado cuya guerra ya no existe no tiene nada más que esperar. */
   public List<Contract> closeWarless(Predicate<String> warExists, long now) {
      List<Contract> closed = new ArrayList<>();
      for (Contract contract : this.contracts.values()) {
         if (contract.bindsBattle() && !warExists.test(contract.terms().warId)) {
            contract.battleServed = true;
            if (contract.terms().payment == Contract.Payment.UPFRONT) {
               this.close(contract, Contract.Status.COMPLETED, now, Msg.raw("warmod.ui.contract_book.4"));
            }

            closed.add(contract);
         }
      }

      if (!closed.isEmpty()) {
         this.state.markChanged();
      }

      return closed;
   }

   /**
    * Cierra los contratos de naciones o compañías que ya no existen. Lo depositado va a quien quede; si
    * no queda nadie, se pierde.
    */
   public List<Contract> closeOrphans(Predicate<String> nationExists, Predicate<String> companyExists, long now) {
      List<Contract> closed = new ArrayList<>();
      for (Contract contract : this.contracts.values()) {
         if (contract.status.closed()) {
            continue;
         }

         boolean nation = nationExists.test(contract.nationId);
         boolean company = companyExists.test(contract.companyId);
         if (nation && company) {
            continue;
         }

         List<ItemAmount> left = Ledger.drain(contract.escrow);
         if (nation) {
            this.addToTray(nationKey(contract.nationId), left);
         } else if (company) {
            this.addToTray(companyKey(contract.companyId), left);
         }

         this.close(contract, Contract.Status.ENDED, now, nation ? Msg.raw("warmod.ui.contract_book.5") : Msg.raw("warmod.ui.contract_book.6"));
         closed.add(contract);
      }

      this.trays.keySet().removeIf(key -> key.startsWith("nacion:") ? !nationExists.test(key.substring(7)) : !companyExists.test(key.substring(9)));
      if (!closed.isEmpty()) {
         this.state.markChanged();
      }

      return closed;
   }

   /** Olvida los contratos cerrados hace más de {@code keepMillis}. */
   public int purgeClosed(long now, long keepMillis) {
      int before = this.contracts.size();
      this.contracts.values().removeIf(c -> c.status.closed() && now - c.endedAt > keepMillis);
      int removed = before - this.contracts.size();
      if (removed > 0) {
         this.state.markChanged();
      }

      return removed;
   }

   private void close(Contract contract, Contract.Status status, long now, String reason) {
      contract.status = status;
      contract.endedAt = now;
      contract.endReason = reason;
   }

   private void refundNation(Contract contract) {
      this.addToTray(nationKey(contract.nationId), Ledger.drain(contract.escrow));
   }

   public static long periodMillis(Contract.Offer terms) {
      return Math.max(60_000L, (long)(terms.periodDays * 24.0 * 60.0 * 60.0 * 1000.0));
   }

   // --- bandejas ---------------------------------------------------------------------------------

   public List<ItemAmount> tray(String key) {
      return this.trays.getOrDefault(key, List.of());
   }

   public void addToTray(String key, Collection<ItemAmount> amounts) {
      if (amounts == null || amounts.isEmpty()) {
         return;
      }

      Ledger.add(this.trays.computeIfAbsent(key, k -> new ArrayList<>()), amounts);
      this.state.markChanged();
   }

   /** Saca hasta {@code count} unidades de un objeto de la bandeja. @return cuántas se sacaron */
   public int takeFromTray(String key, String item, int count) {
      List<ItemAmount> tray = this.trays.get(key);
      if (tray == null || count <= 0) {
         return 0;
      }

      int taken = Math.min(count, Ledger.count(tray, item));
      if (taken > 0) {
         Ledger.take(tray, List.of(new ItemAmount(item, taken)));
         if (tray.isEmpty()) {
            this.trays.remove(key);
         }

         this.state.markChanged();
      }

      return taken;
   }

   /** Devuelve a la bandeja lo que no cupo en el inventario. No avisa: va justo después de sacarlo. */
   public void putBack(String key, String item, int count) {
      if (count > 0) {
         this.addToTray(key, List.of(new ItemAmount(item, count)));
      }
   }

   // --- disco ------------------------------------------------------------------------------------

   public Map<String, List<ItemAmount>> trays() {
      return this.trays;
   }

   public long nextId() {
      return this.nextId;
   }

   void loadFrom(Collection<Contract> loaded, Map<String, List<ItemAmount>> loadedTrays, long loadedNextId) {
      this.contracts.clear();
      this.trays.clear();
      long highest = 0;
      for (Contract contract : loaded) {
         contract.normalize();
         if (contract.offers.isEmpty()) {
            continue;
         }

         this.contracts.put(contract.id, contract);
         try {
            highest = Math.max(highest, Long.parseLong(contract.id.substring(1)));
         } catch (RuntimeException ignored) {
            // Un id raro solo no cuenta para el siguiente.
         }
      }

      loadedTrays.forEach((key, amounts) -> this.trays.put(key, Ledger.merge(amounts)));
      this.nextId = Math.max(loadedNextId, highest + 1);
   }

   public enum Outcome {
      OK,
      INVALID_TERMS,
      NOT_NEGOTIATING,
      NOT_YOUR_TURN,
      NOT_ACTIVE,
      ONLY_EMPLOYER,
      NOT_HELD,
      BUSY_PERMANENT,
      ALREADY_PERMANENT,
      OPPOSED,
      WAR_GONE,
      UNFUNDED
   }

   public enum Charge {
      NOT_DUE,
      PAID,
      GRACE_STARTED,
      IN_GRACE,
      ENDED_UNPAID
   }

   public record Result(Outcome outcome, Contract contract) {
   }
}
