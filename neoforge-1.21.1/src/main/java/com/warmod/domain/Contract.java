package com.warmod.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Un contrato entre una nación y una compañía, desde la primera oferta hasta que se cierra.
 *
 * <p>Las condiciones son siempre las de la última oferta: cada contraoferta puede cambiarlo todo —tipo,
 * precio y forma de pago— y la historia se guarda entera para que se vea cómo se llegó al acuerdo.
 *
 * <p>Paga siempre la nación. Lo que ha puesto y aún no ha cobrado nadie está en {@link #escrow}.
 */
public class Contract {
   public enum Type {
      /** Liga a la compañía a la siguiente batalla de esa nación en la guerra indicada. */
      BATTLE,
      /** Liga a la compañía a todas las batallas de la nación mientras dure, con pago periódico. */
      PERMANENT,
      /** Un encargo sin efecto mecánico: lo que se pacte, se cumple a la palabra. */
      ERRAND
   }

   public enum Payment {
      /** Se paga al aceptar. */
      UPFRONT,
      /** Queda en depósito y la nación lo libera o lo cancela cuando quiera. */
      HELD
   }

   public enum Side {
      NATION,
      COMPANY;

      public Side other() {
         return this == NATION ? COMPANY : NATION;
      }
   }

   public enum Status {
      NEGOTIATING,
      ACTIVE,
      COMPLETED,
      REJECTED,
      CANCELLED,
      ENDED;

      public boolean closed() {
         return this != NEGOTIATING && this != ACTIVE;
      }
   }

   public static class Offer {
      public Side by;
      public Type type = Type.BATTLE;
      public Payment payment = Payment.UPFRONT;
      /** El precio; en una permanencia, lo de cada periodo. */
      public List<ItemAmount> price = new ArrayList<>();
      /** La guerra de un contrato de batalla. */
      public String warId;
      /** Días entre pagos de una permanencia. */
      public double periodDays = 7.0;
      public String note = "";
      public long at;

      public Offer() {
      }

      public Offer copy() {
         Offer copy = new Offer();
         copy.by = this.by;
         copy.type = this.type;
         copy.payment = this.payment;
         copy.price = Ledger.merge(this.price);
         copy.warId = this.warId;
         copy.periodDays = this.periodDays;
         copy.note = this.note;
         copy.at = this.at;
         return copy;
      }

      void normalize() {
         if (this.price == null) {
            this.price = new ArrayList<>();
         }

         if (this.note == null) {
            this.note = "";
         }
      }
   }

   public String id;
   public String nationId;
   public String companyId;
   public Status status = Status.NEGOTIATING;
   public List<Offer> offers = new ArrayList<>();
   /** Lo que la nación tiene puesto en el contrato y aún no se ha repartido. */
   public List<ItemAmount> escrow = new ArrayList<>();
   public long createdAt;
   public long acceptedAt;
   public long endedAt;
   public String endReason;
   /** En uno de batalla, si ya se libró la batalla a la que ataba. */
   public boolean battleServed;
   /** En una permanencia, cuándo toca el siguiente pago. */
   public long nextChargeAt;
   /** En una permanencia sin fondos, hasta cuándo se espera antes de darla por terminada. 0 si no hay espera. */
   public long graceUntil;

   /** Las condiciones vigentes: las de la última oferta. */
   public Offer terms() {
      return this.offers.get(this.offers.size() - 1);
   }

   /** A quién le toca contestar. */
   public Side turn() {
      return this.terms().by.other();
   }

   /** ¿Ata ahora mismo a la compañía a una batalla? */
   public boolean bindsBattle() {
      return this.status == Status.ACTIVE && this.terms().type == Type.BATTLE && !this.battleServed;
   }

   public boolean isPermanentActive() {
      return this.status == Status.ACTIVE && this.terms().type == Type.PERMANENT;
   }

   /** ¿Queda pago retenido esperando a que la nación lo libere o lo cancele? */
   public boolean awaitsRelease() {
      return this.status == Status.ACTIVE && this.terms().type != Type.PERMANENT && this.terms().payment == Payment.HELD;
   }

   public void normalize() {
      if (this.offers == null) {
         this.offers = new ArrayList<>();
      }

      if (this.escrow == null) {
         this.escrow = new ArrayList<>();
      }

      this.offers.forEach(Offer::normalize);
   }
}
