package com.warmod.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.warmod.domain.Contract;
import com.warmod.domain.ItemAmount;
import com.warmod.domain.Ledger;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContractBookTest {
   private static final long NOW = 5_000_000L;
   private static final long DAY = 24L * 60 * 60 * 1000;
   private static final String DIAMOND = "{id:\"minecraft:diamond\"}";
   private static final String IRON = "{id:\"minecraft:iron_ingot\"}";

   private final WarState state = new WarState();
   private final ContractBook book = this.state.contracts();

   private static List<ItemAmount> of(Object... pairs) {
      List<ItemAmount> out = new java.util.ArrayList<>();
      for (int i = 0; i < pairs.length; i += 2) {
         out.add(new ItemAmount((String)pairs[i], (Integer)pairs[i + 1]));
      }

      return out;
   }

   private static Contract.Offer offer(Contract.Side by, Contract.Type type, Contract.Payment payment, List<ItemAmount> price) {
      Contract.Offer offer = new Contract.Offer();
      offer.by = by;
      offer.type = type;
      offer.payment = payment;
      offer.price = price;
      offer.warId = type == Contract.Type.BATTLE ? "w1" : null;
      offer.periodDays = 7;
      return offer;
   }

   private Contract open(Contract.Side by, Contract.Type type, Contract.Payment payment, List<ItemAmount> price, List<ItemAmount> deposit) {
      return this.book.open("castilla", "lobos", offer(by, type, payment, price), deposit, NOW).contract();
   }

   private int trayCount(String key, String item) {
      return Ledger.count(this.book.tray(key), item);
   }

   @Test
   void ledgerArithmetic() {
      List<ItemAmount> pool = new java.util.ArrayList<>(of(DIAMOND, 10, IRON, 5));
      assertTrue(Ledger.covers(pool, of(DIAMOND, 10)));
      assertEquals(of(DIAMOND, 2).get(0).count, Ledger.missing(pool, of(DIAMOND, 12)).get(0).count);
      assertNull(Ledger.take(pool, of(DIAMOND, 11)), "si no alcanza no se toca nada");
      assertEquals(15, Ledger.total(pool));
      Ledger.take(pool, of(DIAMOND, 4, IRON, 5));
      assertEquals(6, Ledger.count(pool, DIAMOND));
      assertEquals(0, Ledger.count(pool, IRON));
      assertEquals(1, pool.size());
   }

   @Test
   void turnsAndCounterOffersChangePaymentAndPrice() {
      Contract c = this.open(Contract.Side.NATION, Contract.Type.BATTLE, Contract.Payment.HELD, of(DIAMOND, 10), of(DIAMOND, 10));
      assertEquals(Contract.Side.COMPANY, c.turn());
      assertEquals(ContractBook.Outcome.NOT_YOUR_TURN, this.book.counter(c, offer(Contract.Side.NATION, Contract.Type.BATTLE, Contract.Payment.HELD, of(DIAMOND, 1)), NOW));

      assertEquals(ContractBook.Outcome.OK,
         this.book.counter(c, offer(Contract.Side.COMPANY, Contract.Type.BATTLE, Contract.Payment.UPFRONT, of(DIAMOND, 16)), NOW + 1));
      assertEquals(Contract.Payment.UPFRONT, c.terms().payment);
      assertEquals(6, ContractBook.missingToAccept(c).get(0).count);

      // La nación contesta aceptando: tiene que poner lo que falta antes.
      assertEquals(ContractBook.Outcome.UNFUNDED, this.book.accept(c, Contract.Side.NATION, NOW + 2, x -> true, (a, b) -> false));
      this.book.deposit(c, of(DIAMOND, 6));
      assertEquals(ContractBook.Outcome.OK, this.book.accept(c, Contract.Side.NATION, NOW + 2, x -> true, (a, b) -> false));
      assertEquals(16, this.trayCount(ContractBook.companyKey("lobos"), DIAMOND), "por adelantado: cobra al aceptar");
      assertTrue(c.escrow.isEmpty());
      assertTrue(c.bindsBattle());
   }

   @Test
   void heldPaymentSurplusAndRelease() {
      Contract c = this.open(Contract.Side.NATION, Contract.Type.BATTLE, Contract.Payment.HELD, of(DIAMOND, 10), of(DIAMOND, 10));
      this.book.counter(c, offer(Contract.Side.COMPANY, Contract.Type.BATTLE, Contract.Payment.HELD, of(DIAMOND, 4)), NOW);
      assertEquals(ContractBook.Outcome.OK, this.book.accept(c, Contract.Side.NATION, NOW, x -> true, (a, b) -> false));
      assertEquals(6, this.trayCount(ContractBook.nationKey("castilla"), DIAMOND), "lo que sobra vuelve a la nación");
      assertEquals(4, Ledger.count(c.escrow, DIAMOND));

      assertEquals(ContractBook.Outcome.ONLY_EMPLOYER, this.book.release(c, Contract.Side.COMPANY, NOW));
      this.book.battleEnded("w1", x -> true, NOW + 10);
      assertTrue(c.battleServed);
      assertEquals(Contract.Status.ACTIVE, c.status, "retenido: espera a que la nación decida");
      assertEquals(ContractBook.Outcome.OK, this.book.release(c, Contract.Side.NATION, NOW + 20));
      assertEquals(4, this.trayCount(ContractBook.companyKey("lobos"), DIAMOND));
      assertEquals(Contract.Status.COMPLETED, c.status);
   }

   @Test
   void cancelHeldRefundsTheNation() {
      Contract c = this.open(Contract.Side.COMPANY, Contract.Type.ERRAND, Contract.Payment.HELD, of(IRON, 30), null);
      assertEquals(ContractBook.Outcome.UNFUNDED, this.book.accept(c, Contract.Side.NATION, NOW, x -> true, (a, b) -> false));
      this.book.deposit(c, of(IRON, 30));
      this.book.accept(c, Contract.Side.NATION, NOW, x -> true, (a, b) -> false);
      assertEquals(ContractBook.Outcome.OK, this.book.cancelHeld(c, Contract.Side.NATION, NOW));
      assertEquals(30, this.trayCount(ContractBook.nationKey("castilla"), IRON));
      assertEquals(0, this.trayCount(ContractBook.companyKey("lobos"), IRON));
   }

   @Test
   void rejectAndWithdrawRefund() {
      Contract c = this.open(Contract.Side.NATION, Contract.Type.BATTLE, Contract.Payment.HELD, of(DIAMOND, 3), of(DIAMOND, 3));
      assertEquals(ContractBook.Outcome.NOT_YOUR_TURN, this.book.withdraw(c, Contract.Side.COMPANY, NOW));
      assertEquals(ContractBook.Outcome.OK, this.book.reject(c, Contract.Side.COMPANY, NOW));
      assertEquals(3, this.trayCount(ContractBook.nationKey("castilla"), DIAMOND));
      assertEquals(ContractBook.Outcome.NOT_NEGOTIATING, this.book.accept(c, Contract.Side.COMPANY, NOW, x -> true, (a, b) -> false));
   }

   @Test
   void permanentChargesGraceAndEnd() {
      Contract c = this.open(Contract.Side.NATION, Contract.Type.PERMANENT, Contract.Payment.UPFRONT, of(IRON, 10), of(IRON, 25));
      assertEquals(ContractBook.Outcome.OK, this.book.accept(c, Contract.Side.COMPANY, NOW, x -> true, (a, b) -> false));
      assertEquals(10, this.trayCount(ContractBook.companyKey("lobos"), IRON), "primer periodo al firmar");
      assertEquals(15, Ledger.count(c.escrow, IRON), "el resto queda de fondo");

      assertEquals(ContractBook.Charge.NOT_DUE, this.book.charge(c, NOW + DAY, 3 * DAY));
      assertEquals(ContractBook.Charge.PAID, this.book.charge(c, NOW + 7 * DAY, 3 * DAY));
      assertEquals(ContractBook.Charge.GRACE_STARTED, this.book.charge(c, NOW + 14 * DAY, 3 * DAY));
      assertEquals(ContractBook.Charge.IN_GRACE, this.book.charge(c, NOW + 15 * DAY, 3 * DAY));
      assertEquals(ContractBook.Charge.ENDED_UNPAID, this.book.charge(c, NOW + 18 * DAY, 3 * DAY));
      assertEquals(Contract.Status.ENDED, c.status);
      assertEquals(5, this.trayCount(ContractBook.nationKey("castilla"), IRON), "lo que quedaba vuelve");
   }

   @Test
   void permanentBlocksOtherNations() {
      Contract permanent = this.open(Contract.Side.NATION, Contract.Type.PERMANENT, Contract.Payment.UPFRONT, of(), null);
      this.book.accept(permanent, Contract.Side.COMPANY, NOW, x -> true, (a, b) -> false);

      Contract other = this.book.open("aragon", "lobos", offer(Contract.Side.NATION, Contract.Type.BATTLE, Contract.Payment.UPFRONT, of()), null, NOW).contract();
      assertEquals(ContractBook.Outcome.BUSY_PERMANENT, this.book.accept(other, Contract.Side.COMPANY, NOW, x -> true, (a, b) -> false));
      Contract errand = this.book.open("aragon", "lobos", offer(Contract.Side.NATION, Contract.Type.ERRAND, Contract.Payment.UPFRONT, of()), null, NOW).contract();
      assertEquals(ContractBook.Outcome.OK, this.book.accept(errand, Contract.Side.COMPANY, NOW, x -> true, (a, b) -> false));
      Contract again = this.open(Contract.Side.NATION, Contract.Type.PERMANENT, Contract.Payment.UPFRONT, of(), null);
      assertEquals(ContractBook.Outcome.ALREADY_PERMANENT, this.book.accept(again, Contract.Side.COMPANY, NOW, x -> true, (a, b) -> false));
   }

   @Test
   void opposedBattlesAndWarGone() {
      Contract first = this.open(Contract.Side.NATION, Contract.Type.BATTLE, Contract.Payment.UPFRONT, of(), null);
      this.book.accept(first, Contract.Side.COMPANY, NOW, x -> true, (a, b) -> false);
      Contract enemy = this.book.open("aragon", "lobos", offer(Contract.Side.NATION, Contract.Type.BATTLE, Contract.Payment.UPFRONT, of()), null, NOW).contract();
      assertEquals(ContractBook.Outcome.OPPOSED, this.book.accept(enemy, Contract.Side.COMPANY, NOW, x -> true, (a, b) -> true));
      assertEquals(ContractBook.Outcome.WAR_GONE, this.book.accept(enemy, Contract.Side.COMPANY, NOW, x -> false, (a, b) -> false));

      this.book.closeWarless(w -> false, NOW);
      assertEquals(Contract.Status.COMPLETED, first.status);
      assertFalse(first.bindsBattle());
   }

   @Test
   void orphansAndTrays() {
      Contract c = this.open(Contract.Side.NATION, Contract.Type.BATTLE, Contract.Payment.HELD, of(DIAMOND, 5), of(DIAMOND, 5));
      this.book.closeOrphans(n -> true, co -> false, NOW);
      assertEquals(Contract.Status.ENDED, c.status);
      String key = ContractBook.nationKey("castilla");
      assertEquals(5, this.trayCount(key, DIAMOND));
      assertEquals(3, this.book.takeFromTray(key, DIAMOND, 3));
      assertEquals(2, this.book.takeFromTray(key, DIAMOND, 10));
      assertTrue(this.book.tray(key).isEmpty());
      assertEquals(1, this.book.purgeClosed(NOW + 31 * DAY, 30 * DAY));
   }
}
